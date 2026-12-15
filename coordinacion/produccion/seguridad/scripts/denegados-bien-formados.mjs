// A1 (v8): repite con peticiones BIEN FORMADAS las filas donde la matriz vio 400/415/500 en vez de 403
// (la validación del cuerpo ocurre antes que @PreAuthorize). Si el rol sin permiso recibe 403 aquí,
// la autorización sí se aplica; si recibe 2xx, es una falla de autorización.
// Uso: node denegados-bien-formados.mjs <seed.json>
import { readFileSync } from 'node:fs';
import { http, login, BASE } from './lib.mjs';
const seed = JSON.parse(readFileSync(process.argv[2], 'utf8'));
const form = (extra = {}) => { const f = new FormData();
  f.append('file', new Blob(['a;b\n1;2\n'], { type: 'text/csv' }), 'x.csv');
  for (const [k, v] of Object.entries(extra)) f.append(k, v); return f; };
const casos = [
  ['USER', 'POST', '/api/v1/accounting/opening-balance/upload', { form: form() }],
  ['USER', 'POST', '/api/v1/company/onboarding/certificate', { form: form({ password: 'x' }) }],
  ['USER', 'POST', '/api/v1/dms/ai-invoicing/process', { form: form() }],
  ['USER', 'POST', '/api/v1/fees/import', { form: form() }],
  ['ACCOUNTANT', 'POST', '/api/v1/ai/knowledge', { form: form({ category: 'X' }) }],
  ['USER', 'POST', '/api/v1/banking/transactions/import', { form: form({ bankName: 'b', accountNumber: '1' }) }],
  ['USER', 'POST', '/api/v1/invoices/import', { form: form({ bookType: 'VENTA' }) }],
  ['USER', 'POST', '/api/v1/invoices/import/sii-csv', { form: form({ bookType: 'VENTA' }) }],
  ['USER', 'POST', '/api/v1/sii/caf', { form: form() }],
  ['TREASURER', 'POST', '/api/v1/inventory/products', { json: { sku: 'Z1', name: 'Z', salePrice: 1, category: 'X', minStock: 1 } }],
  ['TREASURER', 'POST', '/api/v1/payroll/employees', { json: { rut: '11111111-1', fullName: 'Z', baseSalary: 1, afp: 'Capital', healthSystem: 'FONASA' } }],
  ['USER', 'GET', '/api/v1/accounting/balance-sheet?date=2026-12-31&endDate=2026-12-31&asOf=2026-12-31&year=2026&month=12', {}],
  ['USER', 'POST', '/api/v1/accounting/periods/close?period=2026-12&year=2026&month=12', { json: { year: 2026, month: 12, period: '2026-12' } }],
];
for (const [role, m, p, o] of casos) {
  const t = await login(seed.users[role]);
  const r = await http(m, p, { ...o, token: t, base: BASE });
  console.log(`${r.status === 403 ? 'ok   ' : 'REVISAR'} ${role.padEnd(10)} ${m} ${p.split('?')[0]} -> ${r.status} ${(r.json?.message || '').slice(0, 80)}`);
}
