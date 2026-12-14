import { expect, test, type APIRequestContext } from '@playwright/test';
import { login, users } from './helpers';

/**
 * H3 (pantallas que faltaban para operar sin la API):
 *
 * - F39: alta y edición de empleados en /payroll (ADMIN; HR tiene el mismo permiso).
 * - F36: /payroll muestra la nómina calculada al volver, leída de GET /payroll/payslips.
 * - Alta de activos fijos en /accounting/assets (ACCOUNTANT).
 * - Reclasificación de 4299 Ingresos por clasificar en /accounting/reclassification
 *   (ACCOUNTANT): el movimiento sale de pendientes y el asiento queda en el libro.
 *
 * Datos propios por corrida (RUT, nombres y montos únicos). Requiere `npm run api`.
 */

const run = Date.now() % 100_000;
const today = new Date();
const isoToday = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;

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

const clp = (value: number) => `$${value.toLocaleString('es-CL')}`;

async function apiAs(
  playwright: typeof import('@playwright/test'),
  baseURL: string | undefined,
  who: 'admin' | 'accountant',
) {
  const user = users()[who];
  const api = await playwright.request.newContext({
    baseURL,
    extraHTTPHeaders: { 'X-Forwarded-For': `10.83.${run % 250}.${who === 'admin' ? 1 : 2}` },
  });
  const response = await api.post('/api/v1/auth/login', { data: { email: user.email, password: user.password } });
  expect(response.ok(), `login API ${who}`).toBeTruthy();
  return api;
}

test.describe.serial('F39 y F36: empleados y nómina en /payroll', () => {
  const rutBody = 15_000_000 + run;
  const rut = `${rutBody}-${rutDv(rutBody)}`;
  const name = `Empleada E2E ${run}`;

  test('ADMIN da de alta y edita un empleado', async ({ page }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);
    await page.goto('/payroll');
    await page.getByRole('button', { name: /Nuevo empleado|Registrar el primer empleado/ }).first().click();

    const dialog = page.getByRole('dialog');
    await dialog.getByLabel('RUT').fill(rut);
    await dialog.getByLabel('Nombre completo').fill(name);
    await dialog.getByLabel('Sueldo base mensual (CLP)').fill('750000');
    await dialog.getByLabel('AFP').selectOption('Habitat');
    await dialog.getByLabel('Fecha de ingreso').fill(isoToday);
    await dialog.getByRole('button', { name: 'Registrar empleado' }).click();
    await expect(dialog).toBeHidden();

    const row = page.getByRole('row').filter({ hasText: name });
    await expect(row).toContainText(clp(750_000));

    await row.getByRole('button', { name: `Editar a ${name}` }).click();
    await expect(dialog.getByLabel('Nombre completo')).toHaveValue(name);
    await dialog.getByLabel('Sueldo base mensual (CLP)').fill('820000');
    await dialog.getByRole('button', { name: 'Guardar cambios' }).click();
    await expect(dialog).toBeHidden();
    await expect(row).toContainText(clp(820_000));
  });

  test('un RUT inválido se rechaza en el formulario sin llamar a la API', async ({ page }) => {
    const { admin } = users();
    await login(page, admin.email, admin.password);
    await page.goto('/payroll');
    await page.getByRole('button', { name: /Nuevo empleado|Registrar el primer empleado/ }).first().click();
    const dialog = page.getByRole('dialog');
    await dialog.getByLabel('RUT').fill(`${rutBody}-${rutDv(rutBody) === '1' ? '2' : '1'}`);
    await dialog.getByRole('button', { name: 'Registrar empleado' }).click();
    await expect(dialog.getByText('El RUT no es válido (revisa el dígito verificador).')).toBeVisible();
  });

  test('F36: la nómina calculada se ve al volver a /payroll', async ({ page, playwright, baseURL }) => {
    const api = await apiAs(playwright, baseURL, 'admin');
    // Período con UF y UTM cargadas en los parámetros legales (V9 cubre ene a nov de 2026).
    const period = { year: 2026, month: 11 };
    const opened = await api.post('/api/v1/payroll/periods', { data: period });
    expect(opened.ok(), await opened.text()).toBeTruthy();
    const calculated = await api.post('/api/v1/payroll/calculate', { data: period });
    expect(calculated.ok(), await calculated.text()).toBeTruthy();
    const payslip = ((await calculated.json()) as { employeeName: string; netSalary: number }[]).find(
      (p) => p.employeeName === name,
    );
    expect(payslip, 'liquidación del empleado E2E').toBeTruthy();

    const { admin } = users();
    await login(page, admin.email, admin.password);
    await page.goto('/payroll');
    await page.getByLabel('Período').fill('2026-11');
    // Recargar: la nómina sale del backend, no del estado de la página.
    await page.reload();
    await expect(page.getByLabel('Período')).toHaveValue('2026-11');
    const card = page.getByTestId('liquidaciones-calculadas');
    await expect(card.getByRole('row').filter({ hasText: name })).toContainText(clp(Number(payslip!.netSalary)));
  });
});

test('Activos fijos: ACCOUNTANT registra un activo', async ({ page }) => {
  const { accountant } = users();
  const assetName = `Notebook E2E ${run}`;
  await login(page, accountant.email, accountant.password);
  await page.goto('/accounting/assets');
  await page.getByRole('button', { name: /Nuevo activo|Registrar el primer activo/ }).first().click();

  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Nombre').fill(assetName);
  await dialog.getByLabel('Categoría').selectOption('IT');
  await dialog.getByLabel('Valor de compra (CLP, neto)').fill('1200000');
  await expect(dialog.getByText(`Depreciación mensual: ${clp(10_000)}`)).toBeVisible();
  await dialog.getByRole('button', { name: 'Registrar activo' }).click();
  await expect(dialog).toBeHidden();

  const card = page.getByTestId('activo-fijo').filter({ hasText: assetName });
  await expect(card).toContainText('Equipos computacionales');
  await expect(card).toContainText(clp(1_200_000));
  await expect(card).toContainText('120 meses');
});

test('Reclasificación: ACCOUNTANT reclasifica un ingreso de 4299 a 4201', async ({ page, playwright, baseURL }) => {
  const api = await apiAs(playwright, baseURL, 'accountant');
  const amount = 300_000 + run;
  const glosa = `Depósito sin identificar E2E ${run}`;
  // Ingreso de caja sin categoría: D Caja / H 4299 Ingresos por clasificar.
  const cash = await api.post('/api/v1/treasury/cash-entries', {
    data: { date: isoToday, description: glosa, amount, type: 'INGRESO' },
  });
  expect(cash.ok(), await cash.text()).toBeTruthy();

  const { accountant } = users();
  await login(page, accountant.email, accountant.password);
  await page.goto('/accounting/reclassification');
  const row = page.getByTestId('movimiento-por-clasificar').filter({ hasText: glosa });
  await expect(row).toContainText(clp(amount));
  await row.getByRole('button', { name: 'Reclasificar' }).click();

  const dialog = page.getByRole('dialog');
  await expect(dialog.getByLabel('Monto')).toHaveValue(String(amount));
  // No deja reclasificar más que lo pendiente.
  await dialog.getByLabel('Monto').fill(String(amount + 1));
  await expect(dialog.getByText(`Supera lo pendiente (${clp(amount)}).`)).toBeVisible();
  await dialog.getByLabel('Monto').fill(String(amount));
  await dialog.getByLabel('Cuenta destino').selectOption('4201');
  await expect(dialog.getByTestId('reclas-asiento')).toContainText('4201');
  await dialog.getByRole('button', { name: 'Generar asiento' }).click();
  await expect(dialog).toBeHidden();
  await expect(page.getByText(`Reclasificado ${clp(amount)} a 4201`)).toBeVisible();
  await expect(row).toHaveCount(0);

  // El asiento quedó en la empresa de la sesión, con partida doble.
  const entries = await api.get('/api/v1/accounting/entries');
  expect(entries.ok()).toBeTruthy();
  const reclass = ((await entries.json()) as {
    referenceType?: string;
    description?: string;
    lines: { accountCode: string; debit: number; credit: number }[];
  }[]).find((e) => e.referenceType === 'RECLASSIFICATION' && (e.description ?? '').includes(glosa));
  expect(reclass, 'asiento de reclasificación en el libro').toBeTruthy();
  const line = (code: string) => reclass!.lines.find((l) => l.accountCode === code)!;
  expect(Number(line('4299').debit)).toBe(amount);
  expect(Number(line('4201').credit)).toBe(amount);
});

test('SALES no ve la reclasificación', async ({ page }) => {
  const { sales } = users();
  await login(page, sales.email, sales.password);
  await page.goto('/accounting/reclassification');
  await expect(page.getByRole('heading', { name: 'Reclasificación de cuentas por clasificar' })).toHaveCount(0);
});
