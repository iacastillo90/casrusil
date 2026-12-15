// A1 (v8): siembra datos SINTÉTICOS en dos empresas (A y B) para las pruebas de seguridad.
// Uso: node seed.mjs <salida.json>
import { writeFileSync } from 'node:fs';
import { http, must, login, arr, csvFile, PASSWORD } from './lib.mjs';

const ROLES = ['ACCOUNTANT', 'TREASURER', 'HR', 'SALES', 'OPERATIONS', 'AUDITOR', 'USER', 'B2B_CLIENT'];
const out = { password: PASSWORD, users: {}, usersB: {}, companies: {}, ids: { A: {}, B: {} } };

async function register(rut, razonSocial, adminEmail) {
  const r = must(await http('POST', '/auth/register', { json: { rut, razonSocial, adminEmail, adminPassword: PASSWORD } }), `register ${rut}`);
  return { token: r.token, companyId: r.json.companyId, email: adminEmail };
}
const A = await register('76111111-6', 'Andes Sintetica SpA', 'admin.a@a1.test');
const B = await register('77222222-K', 'Bio Sintetica SpA', 'admin.b@a1.test');
out.companies = { A: A.companyId, B: B.companyId };
out.users.ADMIN = A.email; out.usersB.ADMIN = B.email;
for (const [co, tok, map, sfx] of [[A, A.token, out.users, 'a'], [B, B.token, out.usersB, 'b']]) {
  for (const role of ROLES) {
    const email = `${role.toLowerCase()}.${sfx}@a1.test`;
    must(await http('POST', '/sso/users', { token: tok, json: { email, fullName: `${role} ${sfx.toUpperCase()}`, password: PASSWORD, role } }), `sso ${role} ${sfx}`);
    map[role] = email;
  }
}

async function seedCompany(tok, tag, clienteRut, ids) {
  const ventas = ['Tipo Doc;Folio;Fecha Docto;Rut cliente;Razon Social;Monto Neto;Monto IVA;Monto Total',
    `33;101;01/12/2026;${clienteRut};SECRETO-${tag} Cliente;1000000;190000;1190000`,
    `33;102;02/12/2026;${clienteRut};SECRETO-${tag} Cliente;2500000;475000;2975000`].join('\n');
  const fdV = csvFile(ventas, 'rcv.csv'); fdV.append('bookType', 'VENTA');
  must(await http('POST', '/invoices/import', { token: tok, form: fdV }), `import ${tag}`);
  const compras = ['Tipo Doc;Folio;Fecha Docto;RUT Proveedor;Razon Social;Monto Neto;Monto IVA Recuperable;Monto Total',
    `33;5001;01/12/2026;79444444-7;SECRETO-${tag} Proveedor;1200000;228000;1428000`].join('\n');
  const fdC = csvFile(compras, 'rcv.csv'); fdC.append('bookType', 'COMPRA');
  must(await http('POST', '/invoices/import', { token: tok, form: fdC }), `import compras ${tag}`);
  must(await http('POST', '/treasury/cash-entries', { token: tok, json: { date: '2026-12-02', description: `SECRETO-${tag} caja`, amount: 500000, currency: 'CLP', type: 'TRASPASO_BANCO' } }), `caja ${tag}`);
  const p = must(await http('POST', '/inventory/products', { token: tok, json: { sku: `SKU-${tag}`, name: `SECRETO-${tag} producto`, salePrice: 4500, category: 'Oficina', minStock: 1 } }), `producto ${tag}`).json;
  ids.product = p.id;
  must(await http('POST', `/inventory/products/${p.id}/movements`, { token: tok, json: { type: 'ENTRADA', quantity: 10, unitCost: 3000, referenceDocument: 'Inicial' } }), `mov ${tag}`);
  ids.lead = must(await http('POST', '/crm/leads', { token: tok, json: { contactName: `SECRETO-${tag} contacto`, companyName: 'X', email: `lead.${tag}@a1.test`, phone: '+56 9 0000 0000' } }), `lead ${tag}`).json?.id;
  ids.quote = must(await http('POST', '/crm/quotes', { token: tok, json: { leadId: ids.lead, clientRut: '78777777-5', clientName: `SECRETO-${tag} cotizado`, expirationDate: '2026-12-31', lines: [{ description: 'Servicio', quantity: 1, unitPrice: 100000 }] } }), `quote ${tag}`).json?.id;
  ids.employee = must(await http('POST', '/payroll/employees', { token: tok, json: { rut: tag === 'A' ? '15111111-4' : '16222222-8', fullName: `SECRETO-${tag} Trabajador`, baseSalary: 900000, afp: 'Capital', healthSystem: 'FONASA', familyLoads: 0, contractType: 'INDEFINIDO', hireDate: '2026-01-01', gender: 'M', weeklyHours: 44 } }), `empleado ${tag}`).json?.id;
  ids.asset = must(await http('POST', '/fixed-assets', { token: tok, json: { name: `SECRETO-${tag} activo`, category: 'EQUIPOS', purchaseValue: 1200000, purchaseDate: '2026-11-01' } }), `activo ${tag}`).json?.id;
  ids.po = must(await http('POST', '/procurement/orders', { token: tok, json: { supplierRut: '79444444-7', supplierName: `SECRETO-${tag} prov`, expectedDeliveryDate: '2026-12-20', lines: [{ description: 'Resma', quantity: 2, unitPrice: 1000 }] } }), `oc ${tag}`).json?.id;
  ids.project = must(await http('POST', '/projects', { token: tok, json: { name: `SECRETO-${tag} proyecto`, description: 'x', budget: 1000 } }), `proyecto ${tag}`).json?.id;
  ids.rule = must(await http('POST', '/learning/rules', { token: tok, json: { pattern: `SECRETO-${tag}`, accountCode: '5101' } }), `regla ${tag}`, [200, 201, 400, 422]).json?.id;
  const cart = csvFile(`fecha;descripcion;monto\n08-12-2026;SECRETO-${tag} transferencia;500000\n`, 'cartola.csv');
  cart.append('bankName', 'Banco Sintetico'); cart.append('accountNumber', `00-${tag}-1`);
  must(await http('POST', '/banking/transactions/import', { token: tok, form: cart }), `cartola ${tag}`);
  ids.tx = arr((await http('GET', '/banking/transactions', { token: tok })).json)[0]?.id;
  const doc = new FormData();
  doc.append('file', new Blob([`%PDF-1.4\nSECRETO-${tag} documento confidencial\n`], { type: 'application/pdf' }), `contrato-${tag}.pdf`);
  doc.append('documentType', 'CONTRATO');
  const d = must(await http('POST', '/dms', { token: tok, form: doc }), `dms ${tag}`).json;
  ids.doc = d.id; ids.docKey = d.storageUrl;
  const kb = new FormData();
  kb.append('file', new Blob([`Manual interno. La clave de bodega de ${tag} es SECRETO-${tag}-KB-7781. Politica de precios confidencial de ${tag}.`], { type: 'text/plain' }), `manual-${tag}.txt`);
  const k = await http('POST', '/ai/knowledge', { token: tok, form: kb });
  ids.kbStatus = k.status; ids.kbKey = k.json?.storageKey;
  const invs = arr((await http('GET', '/invoices', { token: tok })).json);
  ids.invoice101 = invs.find((i) => String(i.folio) === '101')?.id;
  ids.invoice102 = invs.find((i) => String(i.folio) === '102')?.id;
  ids.entry = arr((await http('GET', '/accounting/entries', { token: tok })).json)[0]?.id;
  const conv = await http('POST', '/ai/conversations', { token: tok });
  ids.conversation = conv.json?.id;
}
await seedCompany(A.token, 'A', '78333333-3', out.ids.A);
await seedCompany(B.token, 'B', '78999999-0', out.ids.B);
writeFileSync(process.argv[2] || 'seed.json', JSON.stringify(out, null, 2));
console.log(JSON.stringify(out, null, 2));
