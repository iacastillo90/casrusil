// A1 (v8): utilidades HTTP para las pruebas contra la pila PROPIA (back en 8210).
// Solo datos sintéticos. El X-Forwarded-For varía para no gastar el límite de login del
// propio script (la conexión llega desde 127.0.0.1, que es proxy de confianza en local).
export const API = process.env.API_URL || 'http://localhost:8210/api/v1';
export const BASE = API.replace(/\/api\/v1$/, '');
export const PASSWORD = process.env.AUDIT_PASSWORD || 'A1Audit!2026-sintetico';
let ip = 10;
export const xff = () => `10.81.${(++ip >> 8) & 255}.${ip & 255}`;

export async function http(method, path, { token, json, form, raw, headers: extra, cookie, noXff, base } = {}) {
  const headers = { ...(noXff ? {} : { 'X-Forwarded-For': xff() }), ...(extra || {}) };
  let body;
  if (json !== undefined) { headers['Content-Type'] = 'application/json'; body = JSON.stringify(json); }
  if (form !== undefined) body = form;
  if (raw !== undefined) { body = raw; }
  if (token) headers.Authorization = `Bearer ${token}`;
  if (cookie) headers.Cookie = cookie;
  const url = (base ?? API) + path;
  const t0 = Date.now();
  const r = await fetch(url, { method, headers, body, redirect: 'manual' });
  const buf = Buffer.from(await r.arrayBuffer());
  const text = buf.toString('utf8');
  let parsed; try { parsed = JSON.parse(text); } catch { /* no es JSON */ }
  const ck = (r.headers.getSetCookie?.() || []).find((c) => c.startsWith('access_token='));
  return { status: r.status, text, json: parsed, buf, ms: Date.now() - t0, headers: r.headers,
    setCookie: ck, token: ck ? ck.split(';')[0].slice(13) : undefined };
}
export function must(r, what, ok = [200, 201, 204]) {
  if (!ok.includes(r.status)) throw new Error(`${what}: ${r.status} ${r.text.slice(0, 300)}`);
  return r;
}
export async function login(email, password = PASSWORD) {
  return must(await http('POST', '/auth/login', { json: { email, password } }), `login ${email}`).token;
}
export const arr = (x) => (Array.isArray(x) ? x : x?.content || x?.items || []);
export function csvFile(text, name = 'archivo.csv', type = 'text/csv') {
  const fd = new FormData();
  fd.append('file', new Blob([text], { type }), name);
  return fd;
}
