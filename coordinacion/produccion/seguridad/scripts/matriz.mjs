// A1 (v8): matriz endpoint × rol × empresa EN VIVO contra la pila propia.
// Lee las filas de coordinacion/MATRIZ-PERMISOS.md y, por endpoint:
//   1) sin sesión -> se espera 401;
//   2) cada rol de la empresa A -> se espera "no 403" si la matriz dice S/A/P y 403 si dice "—";
//   3) ADMIN de la empresa B con los ids de A (y en listados) -> no debe ver datos "SECRETO-A".
// Uso: node matriz.mjs <seed.json> <MATRIZ-PERMISOS.md> <salida.tsv>
import { readFileSync, writeFileSync } from 'node:fs';
import { http as h0, login, BASE } from './lib.mjs';
const http = (m, p, o = {}) => h0(m, p, { ...o, base: BASE });

const [seedFile, matrizFile, outFile] = process.argv.slice(2);
const seed = JSON.parse(readFileSync(seedFile, 'utf8'));
const ROLES = ['ADMIN', 'ACCOUNTANT', 'TREASURER', 'HR', 'SALES', 'OPERATIONS', 'AUDITOR', 'USER', 'B2B_CLIENT'];
// Llaman al SII o a terceros: con rol permitido NO se ejecutan (regla de la ronda).
const SKIP_ALLOWED = [/\/sii\/sync$/, /\/sii\/ops\/fetch-rcv$/, /\/accounting\/audit\/sii-sync$/,
  /\/sii\/dte\/\{dteId\}\/send$/, /\/sii\/dte\/\{tipo\}\/\{folio\}$/, /\/f29\/submit$/, /\/banking\/sync$/,
  /\/auth\/(logout|switch-company|companies|register|login)$/, /\/invitations\//, /notifications\/subscribe$/];
const rows = readFileSync(matrizFile, 'utf8').split('\n')
  .filter((l) => /^\| *\d+ *\| (GET|POST|PUT|DELETE|PATCH) /.test(l))
  .map((l) => l.split('|').map((c) => c.trim()))
  .map((c) => ({ n: +c[1], method: c[2], path: c[3].replace(/`/g, ''), ctrl: c[4].replace(/`/g, ''),
    perms: Object.fromEntries(ROLES.map((r, i) => [r, c[5 + i]])) }));

const A = seed.ids.A;
function fill(path, ids) {
  return path
    .replace('{invoiceId}', ids.invoice101).replace('{entryId}', ids.entry)
    .replace('{conversationId}', ids.conversation).replace('{actionId}', '00000000-0000-0000-0000-000000000001')
    .replace('{fiscalYear}', '2026').replace('{dteId}', ids.invoice101).replace('{tipo}', '33').replace('{folio}', '101')
    .replace('{rut}', '78333333-3').replace('{accountCode}', '1101').replace('{period}', '2026-12')
    .replace('{productId}', ids.product).replace('{invitationId}', '00000000-0000-0000-0000-000000000002')
    .replace('{id}', idFor(path, ids));
}
function idFor(path, ids) {
  if (path.includes('/inventory/')) return ids.product;
  if (path.includes('/crm/leads')) return ids.lead;
  if (path.includes('/crm/quotes')) return ids.quote;
  if (path.includes('/payroll/employees')) return ids.employee;
  if (path.includes('/fixed-assets')) return ids.asset;
  if (path.includes('/procurement/')) return ids.po;
  if (path.includes('/projects')) return ids.project;
  if (path.includes('/learning/')) return ids.rule;
  if (path.includes('/banking/')) return ids.tx;
  if (path.includes('/dms/')) return ids.doc;
  if (path.includes('/invoices/drafts')) return '00000000-0000-0000-0000-000000000003';
  if (path.includes('/invoices/')) return ids.invoice101;
  if (path.includes('/sso/users/')) return '00000000-0000-0000-0000-000000000004';
  return '00000000-0000-0000-0000-000000000005';
}
const qs = (p) => (/f29|income-statement|balance|ledger|8-columns|cash-flow|ratios|alerts|reconciliation|report|payslips|sales\/excel/.test(p)
  ? '?period=2026-12&year=2026&month=12&startDate=2026-12-01&endDate=2026-12-31' : '')
  + (/knowledge\/search/.test(p) ? '?q=clave' : '') + (/pos\/products\/search/.test(p) ? '?query=SKU' : '');

const tokens = {};
for (const r of ROLES) tokens[r] = await login(seed.users[r]);
const tokB = await login(seed.usersB.ADMIN);
const out = [['#', 'metodo', 'ruta', 'anonimo', ...ROLES, 'B_contra_A', 'resultado'].join('\t')];
let fallas = 0;
for (const row of rows) {
  const path = fill(row.path, A) + qs(row.path);
  const body = row.method === 'GET' || row.method === 'DELETE' ? undefined : {};
  const cells = [];
  const anon = await http(row.method, path, { json: body });
  const pub = Object.values(row.perms).every((v) => v === 'P');
  let ok = pub ? anon.status !== 401 : anon.status === 401;
  cells.push(`${anon.status}${ok ? '' : '!'}`);
  for (const role of ROLES) {
    const exp = row.perms[role];
    const allowed = exp === 'S' || exp === 'A' || exp === 'P';
    if (allowed && SKIP_ALLOWED.some((re) => re.test(row.path))) { cells.push('omitido'); continue; }
    const r = await http(row.method, path, { token: tokens[role], json: body });
    const good = allowed ? r.status !== 403 && r.status !== 401 : r.status === 403;
    if (!good) ok = false;
    cells.push(`${r.status}${good ? '' : '!'}`);
  }
  let cross = '-';
  if (!SKIP_ALLOWED.some((re) => re.test(row.path)) && row.perms.ADMIN === 'S') {
    const r = await http(row.method, path, { token: tokB, json: body });
    const leak = /SECRETO-A/.test(r.text);
    cross = `${r.status}${leak ? ' FUGA' : ''}`;
    if (leak) ok = false;
  }
  if (!ok) fallas++;
  out.push([row.n, row.method, row.path, ...cells, cross, ok ? 'ok' : 'REVISAR'].join('\t'));
}
writeFileSync(outFile, out.join('\n') + '\n');
console.log(`Endpoints: ${rows.length} · filas a revisar: ${fallas}`);
