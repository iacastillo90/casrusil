import { generateKeyPairSync } from 'node:crypto';
import { expect, test, type APIRequestContext, type Page } from '@playwright/test';
import { login, users } from './helpers';

/**
 * Errores de front de la auditoría v6 (rama fix/v6-front):
 *
 * - F40: una factura pagada muestra su estado SII y su estado de pago, en
 *   español, en la lista y en el detalle (antes seguía "Importado" o "PAID").
 * - F41: en el libro de ventas, un documento emitido aquí muestra al cliente
 *   (receiverName), no la razón social de la propia empresa.
 * - F43: el modal de pago lee el saldo actual al abrirse, no deja pagar más que
 *   ese saldo y, tras pagar, la lista de facturas se actualiza sin recargar.
 *
 * Datos propios por corrida (RUT y folios únicos). Requiere `npm run api`.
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

const money = (value: string) => new RegExp(`\\$\\s?${value.replace(/\./g, '\\.')}`);

const run = Date.now() % 100_000;
const today = new Date();
const ddmmyyyy = `${String(today.getDate()).padStart(2, '0')}/${String(today.getMonth() + 1).padStart(2, '0')}/${today.getFullYear()}`;
const isoToday = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;

async function adminApi(playwright: typeof import('@playwright/test'), baseURL: string | undefined) {
  const { admin } = users();
  const api = await playwright.request.newContext({
    baseURL,
    extraHTTPHeaders: { 'X-Forwarded-For': `10.81.${run % 250}.1` },
  });
  const response = await api.post('/api/v1/auth/login', { data: { email: admin.email, password: admin.password } });
  expect(response.ok(), 'login API').toBeTruthy();
  return api;
}

async function importSale(api: APIRequestContext, folio: number, rut: string, name: string, net: number) {
  const iva = Math.round(net * 0.19);
  const csv = [
    'Tipo Doc;Folio;Fecha Docto;Rut cliente;Razon Social;Monto Neto;Monto IVA;Monto Total',
    `33;${folio};${ddmmyyyy};${rut};${name};${net};${iva};${net + iva}`,
  ].join('\n');
  const response = await api.post('/api/v1/invoices/import', {
    multipart: { file: { name: 'rcv.csv', mimeType: 'text/csv', buffer: Buffer.from(csv) }, bookType: 'VENTA' },
  });
  expect(response.ok(), `importación folio ${folio}`).toBeTruthy();
}

async function invoiceIdByFolio(api: APIRequestContext, folio: number): Promise<string> {
  const response = await api.get('/api/v1/invoices');
  expect(response.ok()).toBeTruthy();
  const invoice = ((await response.json()) as { id: string; folio: number }[]).find((i) => Number(i.folio) === folio);
  expect(invoice, `factura ${folio}`).toBeTruthy();
  return invoice!.id;
}

async function pay(api: APIRequestContext, invoiceId: string, monto: number) {
  const response = await api.post('/api/v1/accounting/ledger/partners/payments', {
    data: { invoiceId, fecha: isoToday, monto, cuenta: 'BANCO' },
  });
  expect(response.status(), await response.text()).toBe(201);
}

/** Fila de la lista de /invoices para un folio. */
const invoiceRow = (page: Page, folio: number) => page.getByRole('row').filter({ hasText: `#${folio}` }).first();

test.describe.serial('F40: estado SII y estado de pago', () => {
  const folio = 810_000 + run;
  const rutBody = 75_000_000 + run;
  const rut = `${rutBody}-${rutDv(rutBody)}`;
  const name = `Cliente Estados ${run} SpA`;

  test.beforeAll(async ({ playwright, baseURL }) => {
    const api = await adminApi(playwright, baseURL);
    await importSale(api, folio, rut, name, 100_000);
    await pay(api, await invoiceIdByFolio(api, folio), 119_000);
    await api.dispose();
  });

  test('la factura pagada dice "Pagada" junto a su estado SII, en la lista y en el detalle', async ({ page }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);
    await page.goto('/invoices', { waitUntil: 'domcontentloaded' });

    const row = invoiceRow(page, folio);
    await expect(row).toBeVisible({ timeout: 30_000 });
    const badges = row.getByTestId('estado-factura');
    await expect(badges.locator('[data-kind="Estado SII"]')).toHaveText(/^(Importado|Registrado en el SII)$/);
    await expect(badges.locator('[data-kind="Pago"]')).toHaveText('Pagada');
    // Ningún estado en inglés en la tabla de documentos (D12: arriba puede estar la de borradores).
    await expect(page.getByRole('table').filter({ hasText: 'Folio' })).not.toContainText(/\b(PAID|PENDING|OVERDUE)\b/);

    await row.getByRole('button', { name: 'Ver detalle' }).click();
    await expect(page).toHaveURL(/\/invoices\/[0-9a-f-]{36}$/);
    const header = page.getByTestId('estado-factura').first();
    await expect(header.locator('[data-kind="Estado SII"]')).toHaveText(/^(Importado|Registrado en el SII)$/);
    await expect(header.locator('[data-kind="Pago"]')).toHaveText('Pagada');
  });
});

test.describe.serial('F41: libro de ventas con el cliente de los documentos emitidos', () => {
  const client = `Cliente Libro ${run} SpA`;
  const clientBody = 74_000_000 + run;
  const clientRut = `${clientBody}-${rutDv(clientBody)}`;
  let ownName = '';

  test.beforeAll(async ({ playwright, baseURL }) => {
    const { companyRut } = users();
    const api = await adminApi(playwright, baseURL);

    const me = await api.get('/api/v1/auth/me');
    const meBody = (await me.json()) as { companies?: { rut?: string; razonSocial?: string }[] };
    ownName = meBody.companies?.find((c) => c.rut === companyRut)?.razonSocial ?? meBody.companies?.[0]?.razonSocial ?? '';

    // CAF propio de la corrida (rango único) para emitir un folio.
    const from = 900_000 + run * 3;
    const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 1024 });
    const rsask = privateKey.export({ type: 'pkcs8', format: 'der' }).toString('base64');
    const caf = `<?xml version="1.0" encoding="ISO-8859-1"?>
<AUTORIZACION><CAF version="1.0"><DA><RE>${companyRut}</RE><RS>QA E2E</RS><TD>33</TD><RNG><D>${from}</D><H>${from + 2}</H></RNG><FA>2026-01-01</FA><RSAPK><M>AA==</M><E>AQAB</E></RSAPK><IDK>100</IDK><RSASK>${rsask}</RSASK></DA><FRMA algoritmo="SHA1withRSA">AA==</FRMA></CAF></AUTORIZACION>`;
    const cafResponse = await api.post('/api/v1/sii/caf', {
      multipart: { file: { name: 'caf-v6.xml', mimeType: 'application/xml', buffer: Buffer.from(caf) } },
    });
    expect(cafResponse.status(), await cafResponse.text()).toBe(200);

    const emitted = await api.post('/api/v1/invoices', {
      headers: { 'Idempotency-Key': `v6-front-${run}` },
      data: {
        tipoDte: 33,
        rutEmisor: companyRut,
        razonSocialEmisor: ownName || 'Empresa E2E',
        rutReceptor: clientRut,
        razonSocialReceptor: client,
        fechaEmision: isoToday,
        montoNeto: 10_000,
        montoIva: 1_900,
        montoTotal: 11_900,
        lines: [{ description: 'Servicio libro de ventas', quantity: 1, unitPrice: 10_000 }],
      },
    });
    expect(emitted.status(), await emitted.text()).toBe(200);
    await api.dispose();
  });

  test('la venta emitida muestra RUT y razón social del cliente', async ({ page }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);
    await page.goto('/reports', { waitUntil: 'domcontentloaded' });

    const line = page.getByRole('cell', { name: new RegExp(`${clientRut}`) }).first();
    await expect(line).toBeVisible({ timeout: 30_000 });
    await expect(line).toHaveText(new RegExp(`^Venta folio #\\d+ — ${clientRut} ${client}$`));
    if (ownName) await expect(line).not.toContainText(ownName);
  });
});

test.describe.serial('F43: modal de pago con saldo fresco y datos actualizados', () => {
  const folio = 820_000 + run;
  const rutBody = 73_000_000 + run;
  const rut = `${rutBody}-${rutDv(rutBody)}`;
  const name = `Cliente Modal ${run} SpA`;
  let invoiceId = '';

  test.beforeAll(async ({ playwright, baseURL }) => {
    const api = await adminApi(playwright, baseURL);
    await importSale(api, folio, rut, name, 100_000);
    invoiceId = await invoiceIdByFolio(api, folio);
    await api.dispose();
  });

  test('lee el saldo al abrir, bloquea el sobrepago y actualiza facturas sin recargar', async ({ page, playwright, baseURL }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);

    // 1. La lista de facturas queda en caché con la factura pendiente.
    await page.goto('/invoices', { waitUntil: 'domcontentloaded' });
    await expect(invoiceRow(page, folio).locator('[data-kind="Pago"]')).toHaveText('Pago pendiente', {
      timeout: 30_000,
    });

    // 2. Cuentas corrientes (navegación del cliente, sin recargar): saldo 119.000.
    await page.getByRole('link', { name: 'Cuentas corrientes' }).first().click();
    await page.getByRole('button', { name: `Ver facturas de ${name}` }).click();
    const row = page.getByTestId(`factura-${folio}`);
    await expect(row.getByTestId('saldo-pendiente')).toHaveText(money('119.000'), { timeout: 30_000 });

    // 3. Alguien registra un pago de 19.000 por fuera: la tabla aún dice 119.000.
    const api = await adminApi(playwright, baseURL);
    await pay(api, invoiceId, 19_000);
    await api.dispose();

    // 4. Al abrir el modal se lee el saldo actual: 100.000.
    await row.getByRole('button', { name: `Registrar cobro de la factura ${folio}` }).click();
    const dialog = page.getByRole('dialog');
    await expect(dialog.getByTestId('saldo-dialogo')).toHaveText(money('100.000'));

    // 5. Un monto mayor que el saldo no se puede enviar (no sale ningún POST).
    let posts = 0;
    page.on('request', (r) => {
      if (r.url().endsWith('/api/v1/accounting/ledger/partners/payments') && r.method() === 'POST') posts += 1;
    });
    await dialog.getByLabel('Monto').fill('119000');
    await expect(dialog.getByTestId('pago-monto-excede')).toContainText('supera el saldo pendiente');
    await expect(dialog.getByRole('button', { name: 'Registrar pago' })).toBeDisabled();
    expect(posts).toBe(0);

    // 6. Pago total del saldo real.
    await dialog.getByLabel(/Pago total/).check();
    await expect(dialog.getByLabel('Monto')).toHaveValue('100000');
    const accepted = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/accounting/ledger/partners/payments') && r.request().method() === 'POST',
    );
    await dialog.getByRole('button', { name: 'Registrar pago' }).click();
    expect((await accepted).status()).toBe(201);
    await expect(dialog.getByTestId('resultado-estado')).toHaveText('Pagada');
    await expect(dialog.getByTestId('saldo-dialogo')).toHaveText(money('0'));
    await dialog.getByRole('button', { name: 'Cerrar' }).first().click();

    // 7. Volver a facturas sin recargar: la consulta se invalidó y dice "Pagada".
    await page.getByRole('link', { name: 'Facturas y documentos' }).first().click();
    await expect(page).toHaveURL(/\/invoices$/);
    await expect(invoiceRow(page, folio).locator('[data-kind="Pago"]')).toHaveText('Pagada', { timeout: 30_000 });
  });
});
