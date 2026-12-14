// Uso: node api.mjs <seed.json> <ROL> <METODO> <ruta> [json]
import { readFileSync } from 'node:fs';
const [seedFile, role, method, path, body] = process.argv.slice(2);
const seed = JSON.parse(readFileSync(seedFile, 'utf8'));
const API = 'http://localhost:8190/api/v1';
const xff = `10.97.${Math.floor(Math.random()*250)}.${Math.floor(Math.random()*250)}`;
const l = await fetch(API + '/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': xff }, body: JSON.stringify({ email: seed.users[role], password: seed.password }) });
const tok = (l.headers.getSetCookie().find((c) => c.startsWith('access_token=')) || '').split(';')[0].slice(13);
const r = await fetch(API + path, { method, headers: { Authorization: `Bearer ${tok}`, 'Content-Type': 'application/json', 'X-Forwarded-For': xff }, body });
console.log(r.status, (await r.text()).slice(0, +(process.env.MAX || 4000)));
