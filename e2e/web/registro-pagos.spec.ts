import { expect, test, type Page } from '@playwright/test';
import { login, users } from './helpers';

/**
 * Registro de pagos en /accounting/partners (POST /accounting/ledger/partners/payments).
 *
 * Una venta importada de 119.000 a un cliente único por corrida:
 * - ADMIN intenta pagar de más (el diálogo lo impide con el saldo actual) y registra un pago parcial de 19.000.
 * - ACCOUNTANT registra el pago total del saldo (100.000) desde Caja: la factura queda Pagada.
 * Una compra importada de 59.500 a un proveedor único: ADMIN registra un pago parcial
 * desde la tabla de proveedores.
 * - SALES no ve la página ni la acción.
 *
 * Requiere la empresa y los usuarios de `npm run api` (.generated/users.json).
 */

/** Dígito verificador de un RUT chileno (módulo 11). */
function rutDv(body: number): string {
  let sum = 0;
  let factor = 2;
  for (const digit of String(body).split('').reverse()) {
    sum += Number(digit) * factor;
    factor = factor === 7 ? 2 : factor + 1;
  }
  const dv = 11 - (sum % 11);
  return dv === 11 ? '0' : dv === 10 ? 'K' : String(dv);
}

const money = (value: string) => new RegExp(`\\$\\s?${value.replace('.', '\\.')}`);

test.describe.serial('registro de pagos en cuentas corrientes', () => {
  const run = Date.now() % 100_000;
  const folio = 700_000 + run;
  const rutBody = 76_000_000 + run;
  const rut = `${rutBody}-${rutDv(rutBody)}`;
  const clientName = `Cliente Pagos UI ${run} SpA`;
  const purchaseFolio = 750_000 + run;
  const supplierBody = 77_000_000 + run;
  const supplierRut = `${supplierBody}-${rutDv(supplierBody)}`;
  const supplierName = `Proveedor Pagos UI ${run} Ltda`;

  test.beforeAll(async ({ playwright, baseURL }) => {
    const { admin } = users();
    const api = await playwright.request.newContext({
      baseURL,
      extraHTTPHeaders: { 'X-Forwarded-For': `10.79.${run % 250}.1` },
    });
    const loginResponse = await api.post('/api/v1/auth/login', {
      data: { email: admin.email, password: admin.password },
    });
    expect(loginResponse.ok()).toBeTruthy();

    const day = new Date();
    const date = `${String(day.getDate()).padStart(2, '0')}/${String(day.getMonth() + 1).padStart(2, '0')}/${day.getFullYear()}`;
    const ventas = [
      'Tipo Doc;Folio;Fecha Docto;Rut cliente;Razon Social;Monto Neto;Monto IVA;Monto Total',
      `33;${folio};${date};${rut};${clientName};100000;19000;119000`,
    ].join('\n');
    const compras = [
      'Tipo Doc;Folio;Fecha Docto;RUT Proveedor;Razon Social;Monto Neto;Monto IVA Recuperable;Monto Total',
      `33;${purchaseFolio};${date};${supplierRut};${supplierName};50000;9500;59500`,
    ].join('\n');
    for (const [csv, bookType] of [[ventas, 'VENTA'], [compras, 'COMPRA']]) {
      const response = await api.post('/api/v1/invoices/import', {
        multipart: {
          file: { name: 'rcv.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) },
          bookType,
        },
      });
      expect(response.ok(), `importación ${bookType}`).toBeTruthy();
    }
    await api.dispose();
  });

  async function openInvoice(page: Page, name = clientName, invoiceFolio = folio) {
    await page.goto('/accounting/partners', { waitUntil: 'domcontentloaded' });
    await page.getByRole('button', { name: `Ver facturas de ${name}` }).click();
    const row = page.getByTestId(`factura-${invoiceFolio}`);
    await expect(row).toBeVisible({ timeout: 30_000 });
    return row;
  }

  test('ADMIN: sobrepago bloqueado en el diálogo y pago parcial', async ({ page }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);
    const row = await openInvoice(page);
    await expect(row.getByTestId('saldo-pendiente')).toHaveText(money('119.000'));
    await expect(row).toContainText('Pago pendiente');

    await row.getByRole('button', { name: `Registrar cobro de la factura ${folio}` }).click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toContainText(`factura ${folio}`);

    // Sobrepago (F43): el front lo impide antes de llamar al backend, con el
    // saldo leído al abrir el diálogo. El 422 del backend sigue como respaldo.
    await expect(dialog.getByTestId('saldo-dialogo')).toHaveText(money('119.000'));
    await dialog.getByLabel('Monto').fill('200000');
    await expect(dialog.getByTestId('pago-monto-excede')).toContainText('supera el saldo pendiente de la factura');
    await expect(dialog.getByRole('button', { name: 'Registrar pago' })).toBeDisabled();

    // Pago parcial de 19.000 desde Banco.
    await dialog.getByLabel('Monto').fill('19000');
    const accepted = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/accounting/ledger/partners/payments') && r.request().method() === 'POST'
    );
    await dialog.getByRole('button', { name: 'Registrar pago' }).click();
    const response = await accepted;
    expect(response.status()).toBe(201);
    expect(response.request().postDataJSON()).toMatchObject({ monto: 19000, cuenta: 'BANCO' });
    await expect(dialog.getByTestId('resultado-saldo')).toHaveText(money('100.000'));
    await expect(dialog.getByTestId('resultado-estado')).toHaveText('Pago pendiente');
    await dialog.getByRole('button', { name: 'Cerrar' }).first().click();

    await expect(row.getByTestId('saldo-pendiente')).toHaveText(money('100.000'));
  });

  test('ACCOUNTANT: pago total desde Caja deja la factura Pagada', async ({ page }) => {
    const { accountant } = users();
    await login(page, accountant.email, accountant.password);
    const row = await openInvoice(page);
    await expect(row.getByTestId('saldo-pendiente')).toHaveText(money('100.000'));

    await row.getByRole('button', { name: `Registrar cobro de la factura ${folio}` }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByLabel(/Pago total/).check();
    await expect(dialog.getByLabel('Monto')).toHaveValue('100000');
    await dialog.getByLabel('Cuenta').selectOption('CAJA');
    const accepted = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/accounting/ledger/partners/payments') && r.request().method() === 'POST'
    );
    await dialog.getByRole('button', { name: 'Registrar pago' }).click();
    const response = await accepted;
    expect(response.status()).toBe(201);
    expect(response.request().postDataJSON()).toMatchObject({ monto: 100000, cuenta: 'CAJA' });
    await expect(dialog.getByTestId('resultado-saldo')).toHaveText(money('0'));
    await expect(dialog.getByTestId('resultado-estado')).toHaveText('Pagada');
    await dialog.getByRole('button', { name: 'Cerrar' }).first().click();

    // Saldo 0: la contraparte sale de las cuentas corrientes.
    await expect(page.getByTestId(`contraparte-CUSTOMER-${rut}`)).toHaveCount(0, { timeout: 30_000 });
  });

  test('ADMIN: pago parcial a un proveedor desde su tabla', async ({ page }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);
    const row = await openInvoice(page, supplierName, purchaseFolio);
    await expect(page.getByTestId(`contraparte-SUPPLIER-${supplierRut}`)).toBeVisible();
    await expect(row.getByTestId('saldo-pendiente')).toHaveText(money('59.500'));

    await row.getByRole('button', { name: `Registrar pago de la factura ${purchaseFolio}` }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByLabel('Monto').fill('9500');
    const accepted = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/accounting/ledger/partners/payments') && r.request().method() === 'POST'
    );
    await dialog.getByRole('button', { name: 'Registrar pago' }).click();
    const response = await accepted;
    expect(response.status()).toBe(201);
    expect(response.request().postDataJSON()).toMatchObject({ monto: 9500, cuenta: 'BANCO' });
    await expect(dialog.getByTestId('resultado-saldo')).toHaveText(money('50.000'));
    await expect(dialog.getByTestId('resultado-estado')).toHaveText('Pago pendiente');
    await dialog.getByRole('button', { name: 'Cerrar' }).first().click();
    await expect(row.getByTestId('saldo-pendiente')).toHaveText(money('50.000'));
  });

  test('SALES: no ve cuentas corrientes ni la acción', async ({ page }) => {
    const { sales } = users();
    await login(page, sales.email, sales.password);
    await page.goto('/accounting/partners', { waitUntil: 'domcontentloaded' });
    await expect(page.getByTestId('access-denied')).toBeVisible({ timeout: 30_000 });
    await expect(page.getByRole('button', { name: 'Registrar pago' })).toHaveCount(0);
  });
});
