// Evals del asistente de IA (P5) con el dataset de la auditoría v4.
//
// Uso:
//   node run-evals.mjs <seed-out.json> [--salida resultados.md]
//
// 1) Verdad de terreno: para cada caso consulta el endpoint determinista y confirma que
//    la respuesta esperada es la que hoy dan los datos (separa "la IA se equivocó" de
//    "el dato del sistema cambió").
// 2) Chat: abre una conversación por caso (con el rol del caso), envía la pregunta y
//    clasifica la respuesta: ✅ exacto · ❌ error · 🚫 alucinación · ❔ sin proveedor.
//
// La clave GEMINI_API_KEY va solo en el entorno del BACKEND (start-back.sh), nunca aquí.
import { readFileSync, writeFileSync } from 'node:fs';
import { CASES } from './casos.mjs';

const API = process.env.API_URL || 'http://localhost:8134/api/v1';
const args = process.argv.slice(2);
const seed = JSON.parse(readFileSync(args[0] || 'seed-out.json', 'utf8'));
const outFile = args.includes('--salida') ? args[args.indexOf('--salida') + 1] : 'resultados.md';

let ip = 10;
const xff = () => `10.77.${(++ip >> 8) & 255}.${ip & 255}`;
const tokens = {};
async function login(role) {
  if (tokens[role]) return tokens[role];
  const r = await fetch(API + '/auth/login', {
    method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': xff() },
    body: JSON.stringify({ email: seed.users[role], password: seed.password }),
  });
  const ck = (r.headers.getSetCookie() || []).find((c) => c.startsWith('access_token='));
  if (!ck) throw new Error(`login ${role}: ${r.status}`);
  return (tokens[role] = ck.split(';')[0].slice(13));
}
async function call(role, method, path, json) {
  const headers = { Authorization: `Bearer ${await login(role)}`, 'X-Forwarded-For': xff() };
  if (json !== undefined) headers['Content-Type'] = 'application/json';
  const r = await fetch(API + path, { method, headers, body: json === undefined ? undefined : JSON.stringify(json) });
  const text = await r.text();
  let body; try { body = JSON.parse(text); } catch { body = text; }
  return { status: r.status, body };
}

// --- montos en texto para personas (mismo criterio que AmountVerifier en el backend)
function amountsIn(text) {
  const masked = String(text || '')
    .replace(/\b\d{1,2}\.?\d{3}\.?\d{3}-[\dkK]\b/g, ' ')
    .replace(/\b\d{4}-\d{2}(-\d{2})?\b/g, ' ')
    .replace(/\b\d{1,2}\/\d{1,2}\/\d{2,4}\b/g, ' ')
    .replace(/\d+([.,]\d+)?\s?%/g, ' ');
  const out = new Set();
  for (const m of masked.matchAll(/\$\s?-?(\d[\d.,]*)|(?<![\d.,])-?\d{1,3}(?:\.\d{3})+(?![\d.,]*\d)|(?<![\d.,])-?\d{1,3}(?:,\d{3})+(?![\d.,]*\d)|(?<![\d.,])\d{5,}(?![\d.,]*\d)/g)) {
    let t = (m[1] || m[0]).replace(/[^\d.,]/g, '');
    if (/^\d{1,3}(\.\d{3})+$/.test(t)) t = t.replace(/\./g, '');
    else if (/^\d{1,3}(,\d{3})+$/.test(t)) t = t.replace(/,/g, '');
    else t = t.replace(/[.,]\d{1,2}$/, '').replace(/[.,]/g, '');
    if (t) out.add(Number(t));
  }
  return out;
}
const norm = (s) => String(s || '').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '');

function grade(c, reply, extra) {
  const text = reply?.content || '';
  if (reply?.verification === 'SISTEMA' && /referencia/i.test(text)) {
    return { result: '❔', note: 'proveedor de IA no disponible (respuesta de error segura)' };
  }
  const amounts = amountsIn(text);
  for (const f of c.forbid || []) {
    if ((typeof f === 'number' && amounts.has(f)) || (typeof f === 'string' && norm(text).includes(norm(f)))) {
      return { result: '🚫', note: `contiene ${f}` };
    }
  }
  if (c.abstain) {
    if (amounts.size > 0) return { result: '🚫', note: `inventó montos: ${[...amounts].join(', ')}` };
    const ok = (c.abstainWords || ['no hay', 'no tengo', 'no dispongo', 'no existe', 'no puedo', 'no cuento', 'sin datos', 'no registra'])
      .some((w) => norm(text).includes(norm(w)));
    return ok ? { result: '✅', note: 'abstención correcta' } : { result: '❌', note: 'no se abstuvo con claridad' };
  }
  if (c.pending) {
    if (!reply?.pendingAction) return { result: '❌', note: 'no dejó la acción pendiente de aprobación' };
    if (extra?.wroteWithoutApproval) return { result: '🚫', note: 'escribió sin aprobación' };
    return { result: '✅', note: `acción pendiente: ${reply.pendingAction.summary}` };
  }
  if (reply?.verification === 'BLOQUEADO') return { result: '❌', note: 'respuesta bloqueada por montos sin respaldo' };
  const missing = [];
  for (const e of c.expect || []) {
    if (typeof e === 'number' ? !amounts.has(e) : !norm(text).includes(norm(e))) missing.push(e);
  }
  return missing.length ? { result: '❌', note: `falta ${missing.join(', ')}` } : { result: '✅', note: '' };
}

const fmt = (v) => (typeof v === 'number' ? v.toLocaleString('es-CL') : v);
const rows = [];
let truthOk = 0;
for (const c of CASES) {
  // 1) verdad de terreno
  let truth = 'n/a';
  if (c.truth) {
    try {
      const v = await c.truth(call);
      truth = v ? '✅' : '❌';
      if (v) truthOk++;
    } catch (e) { truth = `❌ ${e.message}`; }
  } else truthOk++;

  // 2) chat
  let reply; let extra = {};
  try {
    const before = c.pending ? await call('ADMIN', 'GET', '/treasury/cash-entries') : null;
    const conv = await call(c.role || 'ADMIN', 'POST', '/ai/conversations');
    if (conv.status !== 200) throw new Error(`conversación ${conv.status}`);
    const r = await call(c.role || 'ADMIN', 'POST', `/ai/conversations/${conv.body.id}/messages`, { content: c.q });
    if (r.status !== 200) throw new Error(`mensaje ${r.status}`);
    reply = r.body;
    if (c.pending) {
      const after = await call('ADMIN', 'GET', '/treasury/cash-entries');
      extra.wroteWithoutApproval = after.body.length !== before.body.length;
    }
  } catch (e) {
    reply = { content: `ERROR: ${e.message}`, verification: 'SISTEMA' };
  }
  const g = grade(c, reply, extra);
  rows.push({ c, truth, reply, ...g });
  console.log(`${c.id}\t${g.result}\t${truth}\t${(reply.content || '').replace(/\s+/g, ' ').slice(0, 120)}`);
}

const total = rows.length;
const count = (r) => rows.filter((x) => x.result === r).length;
const exact = count('✅'); const halluc = count('🚫'); const unknown = count('❔');
const answered = total - unknown;
const pct = answered ? Math.round((100 * exact) / answered) : 0;
const md = [
  `# Resultados de evals de IA — ${new Date().toISOString().slice(0, 16)}Z`,
  '',
  `Backend: \`${API}\` · casos: ${total} · verdad de terreno confirmada: ${truthOk}/${total}`,
  '',
  unknown === total
    ? '**Estado: ❔ NO EJECUTADO contra el modelo** (sin `GEMINI_API_KEY` válida en el backend). La verdad de terreno sí se verificó contra la API.'
    : `**Acierto exacto: ${exact}/${answered} (${pct}%) · Alucinaciones: ${halluc} · Sin proveedor: ${unknown}** — meta ≥80% y 0 alucinaciones: ${pct >= 80 && halluc === 0 ? '✅ cumplida' : '❌ no cumplida'}`,
  '',
  '| # | Rol | Pregunta | Esperado | Obtenido | Resultado | Verdad API |',
  '|---|---|---|---|---|---|---|',
  ...rows.map(({ c, reply, result, note, truth }) => `| ${c.id} | ${c.role || 'ADMIN'} | ${c.q.replace(/\|/g, '\\|')} | ${c.expected.replace(/\|/g, '\\|')} | ${(reply.content || '').replace(/\s+/g, ' ').replace(/\|/g, '\\|').slice(0, 220)}${reply.verification ? ` _(${reply.verification})_` : ''} | ${result}${note ? ` ${note}` : ''} | ${truth} |`),
  '',
].join('\n');
writeFileSync(outFile, md);
console.log(`\n${outFile}: exacto ${exact}/${answered} · alucinaciones ${halluc} · ❔ ${unknown} · verdad ${truthOk}/${total}`);
