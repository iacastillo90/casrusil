// Login real por /api/v1/auth/login; devuelve el header Cookie (access_token httpOnly).
export async function login(base, email, password, ip = '10.55.1.1') {
  const r = await fetch(`${base}/api/v1/auth/login`, { method: 'POST',
    headers: { 'content-type': 'application/json', 'x-forwarded-for': ip },
    body: JSON.stringify({ email, password }) });
  if (!r.ok) throw new Error(`login ${email}: ${r.status} ${await r.text()}`);
  const sc = r.headers.getSetCookie().find(c => c.startsWith('access_token='));
  return sc.split(';')[0];
}
