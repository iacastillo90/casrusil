import { generateKeyPairSync } from 'node:crypto';
import { expect, test } from '@playwright/test';
import { login, users } from './helpers';

/**
 * D12 (decisión del dueño, 2026-12-14):
 *
 * - Aceptar una cotización crea un BORRADOR de factura: no emite (sin folio ni SII).
 * - Precios NETOS heredados de la cotización, sin reconvertir.
 * - DTE deducido de los ítems: 33 por omisión, 34 si todo es exento.
 * - La emisión pasa por "Revisar y emitir" (/invoices/new?draft=…): un solo POST, folio del CAF,
 *   y el borrador queda emitido (no se puede emitir dos veces).
 * - CORFO: /sustainability lo muestra "No disponible", sin niveles ni porcentajes.
 *
 * Datos propios por corrida. Requiere `npm run api` (usuarios por rol).
 */

const run = Date.now() % 100_000;
const clp = (value: number) => `$${value.toLocaleString('es-CL')}`;

interface DraftDto {
  quoteId: string;
  tipoDte: number;
  taxAmount: number;
  totalAmount: number;
}

test.describe.serial('D12: factura borrador desde cotización', () => {
  const client = `Cliente D12 ${run}`;
  const netPrice = 120_000 + run; // neto único por corrida
  const iva = Math.round(netPrice * 0.19);

  test('SALES aprueba una cotización y se crea un borrador 33 con el precio neto, sin emitir', async ({ page }) => {
    const { sales } = users();
    await login(page, sales.email, sales.password);
    await page.goto('/crm/quotes');
    await page.getByRole('button', { name: 'Nueva cotización' }).first().click();

    const dialog = page.getByRole('dialog');
    await dialog.getByLabel('Cliente', { exact: true }).fill(client);
    await dialog.getByLabel('RUT cliente').fill('76987654-3');
    await dialog.getByLabel('Descripción de la línea').fill('Instalación eléctrica');
    await dialog.getByLabel('Cantidad', { exact: true }).fill('1');
    await dialog.getByLabel('Precio unitario neto').fill(String(netPrice));
    await dialog.getByRole('button', { name: 'Crear cotización' }).click();
    await expect(dialog).toBeHidden();

    const row = page.getByRole('row').filter({ hasText: client });
    await row.getByRole('button', { name: 'Aprobar' }).click();
    await expect(row).toContainText('Aceptada');

    // El borrador no emitió nada: no hay documento de este cliente en facturación.
    const invoices = await page.request.get('/api/v1/invoices');
    expect(invoices.ok()).toBeTruthy();
    const list = (await invoices.json()) as { receiverName?: string; businessName?: string }[];
    expect(list.some((inv) => inv.receiverName === client || inv.businessName === client)).toBeFalsy();

    // "Revisar y emitir" abre el formulario de emisión en el último paso, con el borrador cargado.
    await row.getByRole('link', { name: 'Revisar y emitir' }).click();
    await expect(page).toHaveURL(/\/invoices\/new\?draft=/);
    await expect(page.getByTestId('draft-alert')).toBeVisible();
    await expect(page.getByTestId('tipo-dte')).toHaveText('Factura electrónica (33)');
    // Precio NETO heredado sin reconvertir: neto = precio de la cotización; IVA encima.
    await expect(page.getByTestId('total-neto')).toHaveText(clp(netPrice));
    await expect(page.getByText(clp(netPrice + iva)).first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Emitir documento' })).toBeVisible();
  });

  test('el borrador queda pendiente en Facturación con "Revisar y emitir"', async ({ page }) => {
    const { sales } = users();
    await login(page, sales.email, sales.password);
    await page.goto('/invoices');
    const row = page.getByTestId('invoice-drafts').getByRole('row').filter({ hasText: client });
    await expect(row).toContainText('Factura (33)');
    await expect(row).toContainText(clp(netPrice + iva));
    await expect(row.getByRole('link', { name: 'Revisar y emitir' })).toBeVisible();
  });

  test('"Revisar y emitir" emite el borrador una sola vez (folio del CAF)', async ({ page }) => {
    const { admin, sales, companyRut } = users();

    // ADMIN carga un CAF 33 propio de este archivo (rango 501–510, distinto del de pending.spec).
    await login(page, admin.email, admin.password);
    await page.goto('/sii/caf');
    const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 1024 });
    const rsask = privateKey.export({ type: 'pkcs8', format: 'der' }).toString('base64');
    const caf = `<?xml version="1.0" encoding="ISO-8859-1"?>
<AUTORIZACION><CAF version="1.0"><DA><RE>${companyRut}</RE><RS>QA E2E D12</RS><TD>33</TD><RNG><D>501</D><H>510</H></RNG><FA>2026-01-01</FA><RSAPK><M>AA==</M><E>AQAB</E></RSAPK><IDK>100</IDK><RSASK>${rsask}</RSASK></DA><FRMA algoritmo="SHA1withRSA">AA==</FRMA></CAF></AUTORIZACION>`;
    await page.getByLabel(/Archivo XML/i).setInputFiles({
      name: 'caf-d12.xml',
      mimeType: 'application/xml',
      buffer: Buffer.from(caf),
    });
    const upload = page.waitForResponse((r) => r.url().endsWith('/api/v1/sii/caf') && r.request().method() === 'POST');
    await page.getByRole('button', { name: /Cargar CAF/i }).click();
    expect((await upload).status()).toBe(200);

    // SALES emite desde el borrador.
    await page.context().clearCookies();
    await login(page, sales.email, sales.password);
    await page.goto('/invoices');
    const row = page.getByTestId('invoice-drafts').getByRole('row').filter({ hasText: client });
    await row.getByRole('link', { name: 'Revisar y emitir' }).click();
    await expect(page.getByTestId('draft-alert')).toBeVisible();
    const draftUrl = page.url();

    const posts: string[] = [];
    page.on('request', (r) => {
      if (r.method() === 'POST' && r.url().endsWith('/api/v1/invoices')) posts.push(r.postData() ?? '');
    });
    const emitted = page.waitForResponse((r) => r.url().endsWith('/api/v1/invoices') && r.request().method() === 'POST');
    await page.getByRole('button', { name: 'Emitir documento' }).click();
    const response = await emitted;
    expect(response.status(), await response.text()).toBe(200);
    const invoice = (await response.json()) as { folio: number; netAmount: number; totalAmount: number };
    expect(invoice.folio).toBeGreaterThanOrEqual(501);
    expect(Number(invoice.netAmount)).toBe(netPrice);
    expect(Number(invoice.totalAmount)).toBe(netPrice + iva);
    expect(posts).toHaveLength(1);
    expect(JSON.parse(posts[0]).draftId).toBeTruthy();
    await expect(page).toHaveURL(/\/invoices\/[0-9a-f-]{36}$/);

    // El borrador ya no está pendiente y no se puede volver a emitir.
    await page.goto('/invoices');
    await expect(page.getByRole('row').filter({ hasText: `#${invoice.folio}` }).first()).toBeVisible();
    await expect(page.getByTestId('invoice-drafts').getByRole('row').filter({ hasText: client })).toHaveCount(0);
    await page.goto(draftUrl);
    await expect(page.getByText('Este borrador ya se emitió.')).toBeVisible();
  });

  test('una cotización con todas las líneas exentas genera un borrador 34 sin IVA', async ({ page }) => {
    const { sales } = users();
    await login(page, sales.email, sales.password);
    const exemptClient = `Cliente exento D12 ${run}`;
    const created = await page.request.post('/api/v1/crm/quotes', {
      data: {
        clientRut: '76987654-3',
        clientName: exemptClient,
        expirationDate: new Date(Date.now() + 30 * 86_400_000).toISOString().slice(0, 10),
        lines: [
          { description: 'Curso de capacitación', quantity: 2, unitPrice: 50_000, exempt: true },
          { description: 'Material del curso', quantity: 1, unitPrice: 10_000, exempt: true },
        ],
      },
    });
    expect(created.ok(), await created.text()).toBeTruthy();
    const quote = (await created.json()) as { id: string };
    const accepted = await page.request.post(`/api/v1/crm/quotes/${quote.id}/accept`);
    expect(accepted.ok()).toBeTruthy();

    const drafts = await page.request.get('/api/v1/invoices/drafts?status=PENDIENTE');
    expect(drafts.ok()).toBeTruthy();
    const draft = ((await drafts.json()) as DraftDto[]).find((d) => d.quoteId === quote.id);
    expect(draft).toBeTruthy();
    expect(draft?.tipoDte).toBe(34);
    expect(Number(draft?.taxAmount)).toBe(0);
    expect(Number(draft?.totalAmount)).toBe(110_000);

    await page.goto('/invoices');
    const row = page.getByTestId('invoice-drafts').getByRole('row').filter({ hasText: exemptClient });
    await expect(row).toContainText('Factura exenta (34)');
    await row.getByRole('link', { name: 'Revisar y emitir' }).click();
    await expect(page.getByTestId('tipo-dte')).toHaveText('Factura exenta electrónica (34)');
    await expect(page.getByTestId('total-exento')).toHaveText(clp(110_000));
  });
});

test('CORFO en /sustainability: "No disponible", sin niveles ni porcentajes', async ({ page }) => {
  const { admin } = users();
  await login(page, admin.email, admin.password);
  await page.goto('/sustainability');
  const card = page.getByTestId('corfo-no-disponible');
  await expect(card).toBeVisible();
  await expect(card).toContainText('No disponible');
  await expect(card).not.toContainText('%');
  await expect(card).not.toContainText(/Gold|Silver|Rebaja Fiscal|Tasa Crédito/i);
});
