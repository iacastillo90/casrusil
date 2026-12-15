// A5 — prueba de carga de las pantallas principales contra la pila local propia.
// Uso: node 04-carga.mjs <base> <empresas.json> <idx empresas: 0,1,2> <repeticiones> <concurrencia> <timeout_s> [pid_backend]
//  - Inicia sesión con el ADMIN de cada empresa (login real).
//  - Cada "usuario virtual" recorre las pantallas en orden; <concurrencia> usuarios a la vez, repartidos
//    entre las empresas indicadas. Mide la latencia de cada request (hasta el último byte).
//  - Si se da el pid del backend, muestrea RSS cada segundo (ps) y heap usado (actuator, ADMIN).
// Imprime una tabla por pantalla: n, ok, p50, p95, máx (ms) y la memoria máxima observada.
import { readFileSync } from 'node:fs';
import { execSync } from 'node:child_process';
import { login } from './lib-sesion.mjs';

const [base, empFile, idxs, repsS, concS, toS, pid] = process.argv.slice(2);
const emp = JSON.parse(readFileSync(empFile, 'utf8'));
const reps = Number(repsS), conc = Number(concS), timeoutMs = Number(toS) * 1000;
export const PANTALLAS = [
  ['Panel: métricas', '/dashboard/finance/metrics'],
  ['Panel: actividad', '/dashboard/recent-activity'],
  ['Facturas: lista', '/invoices'],
  ['F29 del mes', '/accounting/f29?period=2026-11'],
  ['Balance general', '/accounting/balance-sheet?date=2026-11-30'],
  ['Balance 8 columnas', '/accounting/balance-8-columns?from=2026-01-01&to=2026-11-30'],
  ['Libro diario', '/accounting/entries'],
  ['Libro mayor 110501', '/accounting/ledger/110501?from=2026-01-01&to=2026-11-30'],
  ['Cuentas corrientes', '/accounting/ledger/partners'],
  ['Estado de resultados', '/reports/income-statement'],
  ['Tesorería (proyección)', '/treasury/ai-forecast?days=30'],
  ['Cumplimiento', '/compliance/dashboard'],
  ['Alertas F29', '/compliance/f29/alerts'],
  ['Escudo financiero', '/financial-shield/health'],
];
const filtro = process.env.PANTALLAS ? new RegExp(process.env.PANTALLAS) : null;
const pantallas = PANTALLAS.filter(([n]) => !filtro || filtro.test(n));

const sesiones = [];
for (const [k, i] of idxs.split(',').map(Number).entries()) sesiones.push({ e: emp[i], ck: await login(base, emp[i].email, emp[i].password, `10.55.2.${k + 1}`) });

const res = new Map(pantallas.map(([n]) => [n, []]));
let rssMax = 0, heapMax = 0, muestreando = true;
const muestreo = (async () => {
  while (muestreando) {
    if (pid) { try { rssMax = Math.max(rssMax, Number(execSync(`ps -o rss= -p ${pid}`).toString().trim()) * 1024); } catch {} }
    try {
      const r = await fetch(`${base}/actuator/metrics/jvm.memory.used?tag=area:heap`, { headers: { cookie: sesiones[0].ck } });
      if (r.ok) heapMax = Math.max(heapMax, (await r.json()).measurements[0].value);
    } catch {}
    await new Promise(r => setTimeout(r, 1000));
  }
})();

async function usuario(u) {
  const s = sesiones[u % sesiones.length];
  for (let r = 0; r < reps; r++) for (const [n, p] of pantallas) {
    const t = performance.now(); let ok = false, st = 0;
    try {
      const resp = await fetch(base + '/api/v1' + p, { headers: { cookie: s.ck }, signal: AbortSignal.timeout(timeoutMs) });
      await resp.arrayBuffer(); st = resp.status; ok = resp.ok;
    } catch (e) { st = e.name === 'TimeoutError' ? 'timeout' : 'error'; }
    res.get(n).push({ ms: performance.now() - t, ok, st });
  }
}
const t0 = performance.now();
await Promise.all(Array.from({ length: conc }, (_, u) => usuario(u)));
muestreando = false; await muestreo;
const pct = (a, q) => a.length ? a[Math.min(a.length - 1, Math.ceil(q * a.length) - 1)] : NaN;
console.log(`empresas=${idxs} repeticiones=${reps} concurrencia=${conc} timeout=${toS}s duración=${((performance.now() - t0) / 1000).toFixed(0)}s`);
console.log('| Pantalla | n | ok | p50 ms | p95 ms | máx ms | estados no 2xx |');
console.log('|---|---|---|---|---|---|---|');
for (const [n, arr] of res) {
  const ms = arr.map(x => x.ms).sort((a, b) => a - b);
  const malos = [...new Set(arr.filter(x => !x.ok).map(x => x.st))].join(',');
  console.log(`| ${n} | ${arr.length} | ${arr.filter(x => x.ok).length} | ${pct(ms, .5).toFixed(0)} | ${pct(ms, .95).toFixed(0)} | ${ms.at(-1).toFixed(0)} | ${malos} |`);
}
console.log(`RSS máx backend: ${(rssMax / 2 ** 20).toFixed(0)} MiB · heap usado máx: ${(heapMax / 2 ** 20).toFixed(0)} MiB`);
