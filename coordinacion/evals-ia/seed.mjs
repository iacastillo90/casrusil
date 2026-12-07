// Siembra el dataset de la auditoría v4 (coordinacion/AUDITORIA-FRONT-4.md, "Datos de prueba")
// para los evals de IA. Copia de los scripts de la auditoría v4 + honorarios.
// Uso: API_URL=http://localhost:8134/api/v1 node seed.mjs seed-out.json
// Después: ./seed-employees.sh <companyId de A>  (no hay alta de empleados por API: B15)
import { writeFileSync } from 'node:fs';

const API = process.env.API_URL || 'http://localhost:8134/api/v1';
const PASSWORD = process.env.AUDIT_PASSWORD || 'Audit4Pass!2026';
let ip = 40;
const xff = () => `10.88.${(++ip >> 8) & 255}.${ip & 255}`;

async function http(method, path, { token, json, form } = {}) {
  const headers = { 'X-Forwarded-For': xff() };
  let body;
  if (json !== undefined) { headers['Content-Type'] = 'application/json'; body = JSON.stringify(json); }
  if (form !== undefined) body = form;
  if (token) headers.Authorization = `Bearer ${token}`;
  const r = await fetch(API + path, { method, headers, body });
  const text = await r.text();
  let parsed; try { parsed = JSON.parse(text); } catch { /* texto */ }
  const ck = (r.headers.getSetCookie?.() || []).find((c) => c.startsWith('access_token='));
  return { status: r.status, text, json: parsed, token: ck ? ck.split(';')[0].slice(13) : undefined };
}
function must(r, what, ok = [200, 201, 204]) {
  if (!ok.includes(r.status)) throw new Error(`${what}: ${r.status} ${r.text.slice(0, 300)}`);
  return r;
}
async function register(rut, razonSocial, adminEmail) {
  const r = must(await http('POST', '/auth/register', { json: { rut, razonSocial, adminEmail, adminPassword: PASSWORD } }), `register ${rut}`);
  return { token: r.token, companyId: r.json.companyId, email: adminEmail };
}
async function login(email) {
  return must(await http('POST', '/auth/login', { json: { email, password: PASSWORD } }), `login ${email}`).token;
}
function csvFile(text) {
  const fd = new FormData();
  fd.append('file', new Blob([text], { type: 'text/csv' }), 'rcv.csv');
  return fd;
}

const out = { password: PASSWORD, users: {}, companies: {} };

const A = await register('76111111-6', 'Comercial Andes SpA', 'admin.a@audit4.test');
const B = await register('77222222-K', 'Servicios Bio SpA', 'admin.b@audit4.test');
out.companies = { A: A.companyId, B: B.companyId };
out.users.ADMIN = A.email; out.users.ADMIN_B = B.email;

for (const role of ['ACCOUNTANT', 'TREASURER', 'HR', 'SALES', 'OPERATIONS', 'AUDITOR', 'USER']) {
  const email = `${role.toLowerCase()}.a@audit4.test`;
  must(await http('POST', '/sso/users', { token: A.token, json: { email, fullName: `${role} Andes`, password: PASSWORD, role } }), `sso ${role}`);
  out.users[role] = email;
}

// Facturas de A, diciembre 2026 (RCV): mismos montos de la v3, fechas del mes en curso
const ventas = [
  'Tipo Doc;Folio;Fecha Docto;Rut cliente;Razon Social;Monto Neto;Monto IVA;Monto Total',
  '33;101;01/12/2026;78333333-3;Cliente Uno Ltda;1000000;190000;1190000',
  '33;102;02/12/2026;78333333-3;Cliente Uno Ltda;2500000;475000;2975000',
  '33;103;03/12/2026;78555555-4;Cliente Dos SpA;350000;66500;416500',
  '33;104;04/12/2026;78555555-4;Cliente Dos SpA;4200000;798000;4998000',
  '33;105;05/12/2026;78333333-3;Cliente Uno Ltda;780000;148200;928200',
].join('\n');
const compras = [
  'Tipo Doc;Folio;Fecha Docto;RUT Proveedor;Razon Social;Monto Neto;Monto IVA Recuperable;Monto Total',
  '33;5001;01/12/2026;79444444-7;Proveedor Sur SA;1200000;228000;1428000',
  '33;5002;03/12/2026;79444444-7;Proveedor Sur SA;600000;114000;714000',
  '33;5003;05/12/2026;79444444-7;Proveedor Sur SA;2000000;380000;2380000',
].join('\n');
const fdV = csvFile(ventas); fdV.append('bookType', 'VENTA');
out.importVentas = must(await http('POST', '/invoices/import', { token: A.token, form: fdV }), 'import ventas').json;
const fdC = csvFile(compras); fdC.append('bookType', 'COMPRA');
out.importCompras = must(await http('POST', '/invoices/import', { token: A.token, form: fdC }), 'import compras').json;

// B: 1 venta con el mismo folio 101
const ventasB = [
  'Tipo Doc;Folio;Fecha Docto;Rut cliente;Razon Social;Monto Neto;Monto IVA;Monto Total',
  '33;101;04/12/2026;78999999-0;SECRETO DE B Cliente;9999000;1899810;11898810',
].join('\n');
const fdB = csvFile(ventasB); fdB.append('bookType', 'VENTA');
out.importB = must(await http('POST', '/invoices/import', { token: B.token, form: fdB }), 'import B').json;

// Caja de A
for (const [date, description, amount] of [
  ['2026-12-02', 'Aporte de caja chica', 500000],
  ['2026-12-03', 'Útiles de oficina', -45990],
  ['2026-12-04', 'Movilización', -12500],
]) {
  must(await http('POST', '/treasury/cash-entries', { token: A.token, json: { date, description, amount, currency: 'CLP' } }), `caja ${date}`);
}

// Productos de A
const productos = [
  ['SKU-001', 'Resma carta', 4500, 100, 3000, 25],
  ['SKU-002', 'Tóner negro', 45000, 12, 30000, 0],
  ['SKU-003', 'Silla ergonómica', 180000, 5, 120000, 0],
];
out.products = {};
for (const [sku, name, salePrice, qty, unitCost, salida] of productos) {
  const p = must(await http('POST', '/inventory/products', { token: A.token, json: { sku, name, salePrice, category: 'Oficina', minStock: 1 } }), `producto ${sku}`).json;
  out.products[sku] = p.id;
  must(await http('POST', `/inventory/products/${p.id}/movements`, { token: A.token, json: { type: 'ENTRADA', quantity: qty, unitCost, referenceDocument: 'Inventario inicial' } }), `entrada ${sku}`);
  if (salida) must(await http('POST', `/inventory/products/${p.id}/movements`, { token: A.token, json: { type: 'SALIDA', quantity: salida, referenceDocument: 'Consumo' } }), `salida ${sku}`);
}

// Honorarios de A (retención 2026: 15,25%) → 15.250 + 7.625 = 22.875
const honorarios = [
  'Folio;Estado;Rut Emisor;Razon Social;Fecha Boleta;Monto Bruto;Retencion;Monto Liquido',
  '11;Vigente;12345678-5;Asesor Contable Uno;03/12/2026;100000;15250;84750',
  '12;Vigente;11222333-9;Diseñadora Dos;04/12/2026;50000;7625;42375',
].join('\n');
const fdH = new FormData();
fdH.append('file', new Blob([Buffer.from(honorarios, 'latin1')], { type: 'text/csv' }), 'bhe.csv');
out.importFees = must(await http('POST', '/fees/import', { token: A.token, form: fdH }), 'import honorarios').json;

// Ids de facturas (para /invoices/[id])
const listA = must(await http('GET', '/invoices', { token: A.token }), 'GET invoices A').json;
const listB = must(await http('GET', '/invoices', { token: B.token }), 'GET invoices B').json;
const arr = (x) => (Array.isArray(x) ? x : x?.content || x?.items || []);
out.invoiceA101 = arr(listA).find((i) => String(i.folio) === '101')?.id;
out.invoiceB101 = arr(listB).find((i) => String(i.folio) === '101')?.id;
out.invoiceCountA = arr(listA).length;

writeFileSync(process.argv[2] || 'seed-out.json', JSON.stringify(out, null, 2));
console.log(JSON.stringify(out, null, 2));
