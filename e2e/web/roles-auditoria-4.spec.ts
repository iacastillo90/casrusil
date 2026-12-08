import { expect, test, type Page, type Response } from '@playwright/test';
import { login, users } from './helpers';

/**
 * Auditoría front v4 (B1): guardia de ruta por rol (F24), botones según rol
 * (F19), react-pdf (F16), advertencias del cierre y del F22 (F23), documentos
 * importados (F18), folios para ventas (F20) y perfil tributario (B10).
 *
 * Requiere la empresa y los usuarios de `npm run api` (.generated/users.json).
 * Los datos que necesita (una venta y una compra importadas) los crea el propio
 * spec por la API, con folios únicos por corrida.
 */

type Role = 'ADMIN' | 'ACCOUNTANT' | 'SALES';

/** Páginas del menú de cada rol (config/routes.ts). */
const OWN_PAGES: Record<Role, string[]> = {
  ADMIN: [
    '/dashboard', '/invoices', '/invoices/new', '/accounting/ledger', '/accounting/f29',
    '/accounting/close', '/accounting/annual-close', '/accounting/tax-profile', '/banking',
    '/banking/reconciliation', '/crm/leads', '/inventory', '/mrp', '/wms', '/payroll',
    '/settings', '/settings/company', '/sii', '/sii/caf', '/reports', '/treasury',
  ],
  ACCOUNTANT: [
    '/dashboard', '/invoices', '/invoices/new', '/fees', '/accounting/f29', '/sii/caf',
    '/accounting/ledger', '/accounting/balance', '/accounting/income', '/accounting/partners',
    '/accounting/assets', '/accounting/close', '/accounting/annual-close',
    '/accounting/tax-profile', '/treasury', '/documents', '/reports', '/sii',
  ],
  SALES: ['/dashboard', '/invoices', '/invoices/new', '/crm/leads', '/crm/quotes', '/pos'],
};

/** Páginas fuera del rol que la auditoría abrió por URL. */
const FOREIGN_PAGES: Record<Role, string[]> = {
  ADMIN: [],
  ACCOUNTANT: [
    '/banking', '/banking/reconciliation', '/mrp', '/wms', '/settings', '/settings/company',
    '/crm/leads', '/crm/quotes', '/inventory', '/payroll', '/pos', '/procurement', '/energy',
    '/fleet', '/projects', '/portal', '/employee',
  ],
  SALES: [
    '/banking', '/banking/reconciliation', '/mrp', '/wms', '/settings', '/settings/company',
    '/accounting/ledger', '/accounting/f29', '/accounting/close', '/accounting/annual-close',
    '/accounting/tax-profile', '/sii', '/sii/caf', '/reports', '/treasury', '/inventory',
    '/payroll', '/fees', '/compliance', '/employee', '/portal',
  ],
};

function credentials(role: Role) {
  const all = users();
  return role === 'ADMIN' ? all.admin : role === 'ACCOUNTANT' ? all.accountant : all.sales;
}

/** Registra las respuestas 403 de la API mientras la página está abierta. */
function track403(page: Page): string[] {
  const forbidden: string[] = [];
  page.on('response', (response: Response) => {
    const url = new URL(response.url());
    if (url.pathname.startsWith('/api/v1/') && response.status() === 403) {
      forbidden.push(`${response.request().method()} ${url.pathname}`);
    }
  });
  return forbidden;
}

async function open(page: Page, route: string) {
  await page.goto(route, { waitUntil: 'domcontentloaded', timeout: 120_000 });
  await page.waitForLoadState('networkidle', { timeout: 30_000 }).catch(() => undefined);
}

const RAW_403 = /You don't have permission|Forbidden|Access Denied/i;

for (const role of ['ADMIN', 'ACCOUNTANT', 'SALES'] as Role[]) {
  test.describe(`${role}: acceso por rol`, () => {
    test(`páginas propias sin 403 (${role})`, async ({ page }) => {
      const { email, password } = credentials(role);
      await login(page, email, password);
      const forbidden = track403(page);
      for (const route of OWN_PAGES[role]) {
        await open(page, route);
        await expect(page.getByTestId('access-denied'), route).toHaveCount(0);
        await expect(page.locator('main'), route).not.toContainText(RAW_403);
      }
      expect(forbidden, 'respuestas 403 en páginas del propio rol').toEqual([]);
    });

    if (FOREIGN_PAGES[role].length > 0) {
      test(`páginas fuera del rol muestran el aviso en español (${role})`, async ({ page }) => {
        const { email, password } = credentials(role);
        await login(page, email, password);
        const forbidden = track403(page);
        for (const route of FOREIGN_PAGES[role]) {
          await open(page, route);
          await expect(page.getByTestId('access-denied'), route).toBeVisible();
          await expect(page.getByRole('heading', { name: 'No tienes acceso a esta sección' }), route).toBeVisible();
          await expect(page.locator('main'), route).not.toContainText(RAW_403);
          await expect(page.getByRole('button', { name: /Reintentar/i }), route).toHaveCount(0);
        }
        // La guardia no monta la página: no hay consultas que respondan 403.
        expect(forbidden, 'respuestas 403 en páginas fuera del rol').toEqual([]);
      });
    }
  });
}

test.describe.serial('flujos de la auditoría v4', () => {
  const run = Date.now() % 100_000;
  const saleFolio = 900_000 + run;
  const purchaseFolio = 950_000 + run;
  let saleId = '';

  test.beforeAll(async ({ playwright, baseURL }) => {
    const { admin } = users();
    const api = await playwright.request.newContext({
      baseURL,
      extraHTTPHeaders: { 'X-Forwarded-For': `10.78.${run % 250}.1` },
    });
    const loginResponse = await api.post('/api/v1/auth/login', {
      data: { email: admin.email, password: admin.password },
    });
    expect(loginResponse.ok()).toBeTruthy();

    const day = new Date();
    const date = `${String(day.getDate()).padStart(2, '0')}/${String(day.getMonth() + 1).padStart(2, '0')}/${day.getFullYear()}`;
    const ventas = [
      'Tipo Doc;Folio;Fecha Docto;Rut cliente;Razon Social;Monto Neto;Monto IVA;Monto Total',
      `33;${saleFolio};${date};78333333-3;Cliente E2E Ltda;100000;19000;119000`,
    ].join('\n');
    const compras = [
      'Tipo Doc;Folio;Fecha Docto;RUT Proveedor;Razon Social;Monto Neto;Monto IVA Recuperable;Monto Total',
      `33;${purchaseFolio};${date};79444444-7;Proveedor E2E SA;50000;9500;59500`,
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
    const list = (await (await api.get('/api/v1/invoices')).json()) as Array<{ id: string; folio: number }>;
    saleId = list.find((invoice) => Number(invoice.folio) === saleFolio)?.id ?? '';
    expect(saleId).not.toBe('');
    await api.dispose();
  });

  test('F18/F16: documento importado sin "Enviar al SII" y PDF descargable (ADMIN)', async ({ page }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);
    await open(page, `/invoices/${saleId}`);
    await expect(page.getByRole('heading', { name: new RegExp(`Factura #${saleFolio}`) })).toBeVisible();
    // La importación por archivo (RCV en CSV) queda como MANUAL_IMPORT → "Importado".
    await expect(page.getByText(/^(Importado|Registrado en el SII)$/).first()).toBeVisible();
    await expect(page.getByText('Pendiente de envío')).toHaveCount(0);
    await expect(page.getByRole('button', { name: /Enviar al SII/i })).toHaveCount(0);

    const download = page.waitForEvent('download', { timeout: 60_000 });
    await page.getByRole('button', { name: /Descargar PDF/i }).click();
    const file = await download;
    expect(file.suggestedFilename()).toBe(`factura-${saleFolio}.pdf`);
  });

  test('F19: SALES no ve "Enviar al SII" y ve el aviso de folios (F20)', async ({ page }) => {
    const { sales } = users();
    await login(page, sales.email, sales.password);
    const forbidden = track403(page);
    await open(page, `/invoices/${saleId}`);
    await expect(page.getByRole('heading', { name: new RegExp(`Factura #${saleFolio}`) })).toBeVisible();
    await expect(page.getByRole('button', { name: /Enviar al SII/i })).toHaveCount(0);
    await expect(page.getByRole('button', { name: /^Sincronizar$/ })).toHaveCount(0);

    await open(page, '/invoices/new');
    await expect(page.getByTestId('caf-info-sales')).toBeVisible();
    expect(forbidden).toEqual([]);
  });

  test('F16: /reports cambia a libro de compras sin caerse y descarga el PDF', async ({ page }) => {
    const { accountant } = users();
    const pageErrors: string[] = [];
    page.on('pageerror', (error) => pageErrors.push(error.message));
    await login(page, accountant.email, accountant.password);
    await open(page, '/reports');
    await page.locator('#report-type').click();
    await page.getByRole('option', { name: 'Libro de compras' }).click();
    await expect(page.getByRole('heading', { name: 'Libro de compras' })).toBeVisible();
    await expect(page.getByText(String(purchaseFolio)).first()).toBeVisible({ timeout: 30_000 });

    const download = page.waitForEvent('download', { timeout: 60_000 });
    await page.getByRole('button', { name: /Descargar PDF/i }).click();
    expect((await download).suggestedFilename()).toBe('purchases_report.pdf');

    await page.locator('#report-type').click();
    await page.getByRole('option', { name: 'Balance general' }).click();
    await expect(page.getByRole('heading', { name: 'Balance general' })).toBeVisible();
    expect(pageErrors).toEqual([]);
  });

  test('B10/F23: perfil tributario, advertencias del F22 y del cierre (ACCOUNTANT)', async ({ page }) => {
    const { accountant } = users();
    await login(page, accountant.email, accountant.password);

    await open(page, '/accounting/tax-profile');
    await expect(page.getByRole('heading', { name: 'Perfil tributario', exact: true })).toBeVisible();
    await page.getByLabel('Régimen tributario').selectOption('REGIME_14D3_PROPYME_GENERAL');
    await page.getByLabel('Tasa de PPM (%)').fill('0,25');
    const saved = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/annual-close/tax-profile') && r.request().method() === 'PUT',
    );
    await page.getByRole('button', { name: /Crear perfil|Guardar cambios/ }).click();
    const response = await saved;
    expect(response.status()).toBe(200);
    expect(response.request().postDataJSON()).toEqual({ regime: 'REGIME_14D3_PROPYME_GENERAL', ppmRate: 0.0025 });
    await expect(page.getByRole('button', { name: 'Guardar cambios' })).toBeVisible();

    await open(page, '/accounting/annual-close');
    await expect(page.getByTestId('annual-close-profile')).toContainText('Pro Pyme general');
    await expect(page.getByTestId('annual-close-profile')).toContainText('PPM 0,25%');
    await page.getByRole('button', { name: /Calcular F22/i }).click();
    await expect(page.getByTestId('f22-warnings')).toContainText('Régimen Pro Pyme');

    await open(page, '/accounting/close');
    await page.getByRole('button', { name: /Auditar período|Re-auditar/ }).click();
    const warnings = page.getByTestId('close-warnings');
    await expect(warnings).toBeVisible({ timeout: 60_000 });
    // El texto exacto de cada advertencia lo define el backend (B2 puede cambiarlo):
    // aquí se exige que las advertencias del backend se muestren, no su redacción.
    await expect(warnings.locator('li').first()).toBeVisible();
    await expect(page.getByText(/observaciónes/)).toHaveCount(0);
  });
});

test.describe('pantallas de operación conectadas a #56 (B3)', () => {
  test('tesorería sin "simulada" y conciliación con cartola importada y sugerencias (ADMIN)', async ({ page }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);

    await open(page, '/treasury');
    await expect(page.locator('main')).not.toContainText(/simulad/i);

    await open(page, '/banking/reconciliation');
    const run = Date.now() % 100_000;
    const description = `Transferencia E2E ${run}`;
    const today = new Date().toISOString().slice(0, 10);
    await page.getByLabel('Archivo CSV').setInputFiles({
      name: 'cartola.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(`fecha;descripcion;monto;id\n${today};${description};-12345;E2E-${run}\n`),
    });
    await page.getByLabel('Banco', { exact: true }).fill('Banco E2E');
    await page.getByLabel('Número de cuenta').fill('000123');
    const imported = page.waitForResponse((r) => r.url().endsWith('/api/v1/banking/transactions/import'));
    await page.getByRole('button', { name: 'Importar cartola' }).click();
    expect((await imported).status()).toBe(200);

    const row = page.getByTestId('bank-tx').filter({ hasText: description });
    await expect(row).toBeVisible({ timeout: 30_000 });
    await expect(row.getByText('Cartola')).toBeVisible();
    await row.getByRole('button', { name: 'Sugerencias' }).click();
    await expect(row.getByTestId('matches-empty').or(row.getByTestId('matches-list'))).toBeVisible();
  });

  test('órdenes de compra ofrecen el producto del inventario (ADMIN)', async ({ page }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);
    await open(page, '/procurement');
    await page.getByRole('button', { name: 'Nueva orden' }).first().click();
    await expect(page.getByLabel('Producto del inventario')).toBeVisible();
  });
});
