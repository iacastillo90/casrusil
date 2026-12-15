// A5 — registra N empresas sintéticas (una por ADMIN) por la API real.
// Uso: node 02-registrar-empresas.mjs <base http://127.0.0.1:8250> <n=50> > empresas.json
// Solo datos SINTÉTICOS: RUT 77.0xx.xxx con DV calculado, correos @example.invalid.
const base = process.argv[2] ?? 'http://127.0.0.1:8250';
const n = Number(process.argv[3] ?? 50);
// Una clave aleatoria por corrida, compartida por los ADMIN sintéticos; queda en la salida (empresas.json).
const clave = 'A5-' + (await import('node:crypto')).randomBytes(9).toString('base64url') + '!';
const dv = (num) => { let s = 0, m = 2; for (const d of String(num).split('').reverse()) { s += Number(d) * m; m = m === 7 ? 2 : m + 1; } const r = 11 - (s % 11); return r === 11 ? '0' : r === 10 ? 'K' : String(r); };
const out = [];
for (let i = 1; i <= n; i++) {
  const num = 77000000 + i * 101;
  const rut = `${num}-${dv(num)}`;
  const email = `a5.admin${String(i).padStart(2, '0')}@example.invalid`;
  const password = clave;
  const res = await fetch(`${base}/api/v1/auth/register`, {
    method: 'POST', headers: { 'content-type': 'application/json', 'x-forwarded-for': `10.55.0.${i}` },
    body: JSON.stringify({ rut, razonSocial: `Empresa Sintética A5 ${i}`, adminEmail: email, adminPassword: password }),
  });
  const body = await res.text();
  if (!res.ok) { console.error(`registro ${i}: ${res.status} ${body.slice(0, 200)}`); continue; }
  out.push({ i, rut, email, password });
}
console.log(JSON.stringify(out, null, 1));
console.error(`registradas ${out.length}/${n}`);
