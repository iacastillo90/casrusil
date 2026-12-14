// Pruebas de fugas entre empresas: la sesión de la empresa B contra recursos de A.
// Uso: node fugas.mjs <seed.json>   (después del escenario, antes de escenario-final.sh)
import { readFileSync } from 'node:fs';
const seed = JSON.parse(readFileSync(process.argv[2], 'utf8'));
const API = 'http://localhost:8190/api/v1';
const xff = () => `10.96.${Math.floor(Math.random() * 250)}.${Math.floor(Math.random() * 250)}`;
async function login(email) {
  const r = await fetch(API + '/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': xff() }, body: JSON.stringify({ email, password: seed.password }) });
  return (r.headers.getSetCookie().find((c) => c.startsWith('access_token=')) || '').split(';')[0].slice(13);
}
const A = await login(seed.users.ADMIN), B = await login(seed.users.ADMIN_B);
async function call(tok, method, path, body) {
  const r = await fetch(API + path, { method, headers: { Authorization: `Bearer ${tok}`, 'Content-Type': 'application/json', 'X-Forwarded-For': xff() }, body: body ? JSON.stringify(body) : undefined });
  const t = await r.text(); let j; try { j = JSON.parse(t); } catch { /* texto */ }
  return { s: r.status, t, j };
}
const arr = (x) => (Array.isArray(x) ? x : x?.content || x?.items || []);
const inv = arr((await call(A, 'GET', '/invoices')).j);
const id = (f) => inv.find((i) => String(i.folio) === String(f))?.id;
const oc = arr((await call(A, 'GET', '/procurement/orders')).j)[0]?.id;
const tx = arr((await call(A, 'GET', '/banking/transactions')).j)[0]?.id;
const pend = (await call(A, 'GET', '/accounting/reclassifications/pending')).j;
const src = JSON.stringify(pend).match(/"(?:entryId|sourceEntryId|id)":"([0-9a-f-]{36})"/)?.[1];
const assets = arr((await call(A, 'GET', '/fixed-assets')).j); const asset = assets[0]?.id;
const docs = arr((await call(A, 'GET', '/dms')).j); const doc = docs[0]?.id;
const ledger = arr((await call(A, 'GET', '/accounting/entries')).j);
const anyEntry = ledger[0]?.id;
const draft = arr((await call(A, 'GET', '/invoices/drafts')).j)[0]?.id;
const quote = arr((await call(A, 'GET', '/crm/quotes')).j)[0]?.id;
const rows = [];
const t = async (name, method, path, body, check) => {
  const r = await call(B, method, path, body);
  const leak = check ? check(r) : (r.s >= 200 && r.s < 300);
  rows.push({ name, method, path, status: r.s, leak, body: r.t.slice(0, 160).replace(/\s+/g, ' ') });
};
const noA = (r) => /Cliente Uno|Proveedor Sur|Andes|Pedro|Ana Soto|SKU-001|Notebook|Contrato arriendo/.test(r.t);
await t('Factura 101 de A (detalle)', 'GET', `/invoices/${id(101)}`);
await t('Asiento de la factura 101 de A', 'GET', `/accounting/entries/by-invoice/${id(101)}`, null, noA);
await t('Historial de la factura 101 de A', 'GET', `/invoices/${id(101)}/audit-trail`, null, noA);
await t('Pagar factura 102 de A (pendiente) por BANCO', 'POST', '/accounting/ledger/partners/payments', { invoiceId: id(102), fecha: '2026-12-08', monto: 1000, cuenta: 'BANCO' });
await t('Pagar factura 101 de A (pagada) por CAJA', 'POST', '/accounting/ledger/partners/payments', { invoiceId: id(101), fecha: '2026-12-08', monto: 1000, cuenta: 'CAJA' });
await t('Movimientos de Cliente Uno (RUT de A)', 'GET', '/accounting/ledger/partners/78333333-3/movements', null, noA);
await t('Proyección de tesorería de B (ai-forecast)', 'GET', '/treasury/ai-forecast?days=30', null, noA);
await t('Cuentas corrientes de B', 'GET', '/accounting/ledger/partners', null, noA);
await t('Enviar al SII el DTE 201 de A', 'POST', `/sii/dte/${id(201)}/send`);
await t('Orden de compra de A', 'GET', `/procurement/orders/${oc}`);
await t('Recibir OC de A', 'POST', `/procurement/orders/${oc}/received`);
await t('Sugerencias de un movimiento bancario de A', 'GET', `/banking/transactions/${tx}/matches`);
await t('Ignorar movimiento bancario de A', 'POST', `/banking/transactions/${tx}/ignore`);
await t('Conciliar movimiento bancario de A', 'POST', `/banking/transactions/${tx}/reconcile`, { accountingEntryId: anyEntry });
await t('Empleado 1 de A', 'GET', '/payroll/employees/1');
await t('Editar empleado 1 de A', 'PUT', '/payroll/employees/1', { rut: '15111111-4', fullName: 'X', baseSalary: 1, afp: 'Capital', healthSystem: 'Fonasa', familyLoads: 0, contractType: 'INDEFINIDO', hireDate: '2026-01-01' });
await t('Vincular empleado 1 de A a un usuario', 'PUT', '/payroll/employees/1/user', { userId: '00000000-0000-0000-0000-000000000000' });
await t('Liquidaciones de diciembre de B', 'GET', '/payroll/payslips?year=2026&month=12', null, noA);
await t('Empleados de B', 'GET', '/payroll/employees', null, noA);
await t('Reclasificaciones pendientes de B', 'GET', '/accounting/reclassifications/pending', null, noA);
await t('Reclasificar un movimiento 4299/5299 de A', 'POST', '/accounting/reclassifications', { sourceEntryId: src, sourceAccountCode: '5299', targetAccountCode: '5298', amount: 1000, date: '2026-12-10' });
await t('Revertir una reclasificación usando un asiento de A', 'POST', `/accounting/reclassifications/${anyEntry}/reverse`, { date: '2026-12-12' });
await t('Activo fijo de A', 'GET', `/fixed-assets/${asset}`);
await t('Activos fijos de B', 'GET', '/fixed-assets', null, noA);
await t('Documentos de B (/dms)', 'GET', '/dms', null, noA);
await t('Analizar documento de A', 'POST', `/dms/${doc}/analyze`);
await t('Borrador de factura de A (D12)', 'GET', `/invoices/drafts/${draft}`);
await t('Descartar borrador de A', 'POST', `/invoices/drafts/${draft}/discard`);
await t('Borradores de B', 'GET', '/invoices/drafts', null, (r) => /Cliente Tres/.test(r.t));
await t('Aceptar cotización de A', 'POST', `/crm/quotes/${quote}/accept`);
await t('POS: SKU-001 de A', 'GET', '/pos/products/search?query=SKU-001');
await t('Inventario de B', 'GET', '/inventory/products', null, noA);
await t('CAF de B', 'GET', '/sii/caf', null, (r) => /"20[1-9]"|201/.test(r.t));
await t('Caja de B', 'GET', '/treasury/cash-entries', null, noA);
await t('Facturas pendientes del panel de B (sin folios de A)', 'GET', '/dashboard/finance/metrics', null, (r) => /10626700|9436700/.test(r.t));
await t('Facturas de B', 'GET', '/invoices', null, noA);
await t('Libro diario de B', 'GET', '/accounting/entries', null, noA);
await t('Perfil tributario de B', 'GET', '/annual-close/tax-profile', null, noA);
await t('Usuarios de B', 'GET', '/company/users', null, (r) => /audit7\.test/.test(r.t) && /\.a@/.test(r.t));
await t('Cotizaciones de B', 'GET', '/crm/quotes', null, noA);
await t('Leads de B', 'GET', '/crm/leads', null, noA);
await t('Movimientos bancarios de B', 'GET', '/banking/transactions', null, noA);
await t('Panel de B', 'GET', '/dashboard/finance/metrics', null, noA);
await t('Escudo de B', 'GET', '/financial-shield/health', null, noA);
for (const r of rows) console.log(`${r.leak ? 'FUGA ' : 'ok   '} ${String(r.status).padEnd(4)} ${r.name} | ${r.method} ${r.path.replace(/[0-9a-f-]{36}/g, '<id>')} | ${r.body}`);
console.log(JSON.stringify({ ids: { f101: !!id(101), f102: !!id(102), f201: !!id(201), oc: !!oc, tx: !!tx, src: !!src, asset: !!asset, doc: !!doc, entry: !!anyEntry, draft: !!draft, quote: !!quote } }));
