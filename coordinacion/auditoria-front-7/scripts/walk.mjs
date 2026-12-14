// Recorrido pasivo de las 43 páginas con un rol.
// Uso: node walk.mjs <seed.json> <ROL> <dir salida> [ruta1,ruta2,...]
import { chromium } from 'playwright';
import { uiLogin } from './uilogin.mjs';
import { readFileSync, mkdirSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const [seedFile, role, outDir, only] = process.argv.slice(2);
const seed = JSON.parse(readFileSync(seedFile, 'utf8'));
const BASE = process.env.WEB || 'http://localhost:3190';
const email = seed.users[role];
mkdirSync(outDir, { recursive: true });

const PAGES = [
  '/', '/login', '/register', '/onboarding', '/dashboard',
  '/invoices', `/invoices/${seed.invoiceA101}`, '/invoices/new',
  '/accounting/ledger', '/accounting/f29', '/accounting/balance', '/accounting/income',
  '/accounting/partners', '/accounting/reclassification', '/accounting/audit', '/accounting/close', '/accounting/annual-close', '/accounting/assets', '/accounting/tax-profile',
  '/banking', '/banking/reconciliation', '/compliance', '/crm/leads', '/crm/quotes', '/documents',
  '/employee', '/energy', '/fees', '/fleet', '/inventory', '/mrp', '/payroll', '/pos', '/procurement',
  '/projects', '/reports', '/settings', '/settings/company', '/sii', '/sii/audit', '/sii/caf',
  '/sustainability', '/treasury', '/wms', '/portal',
  `/invoices/${seed.invoiceB101}`, // extra: factura de B abierta desde A
];
const list = only ? only.split(',') : PAGES;

const browser = await chromium.launch({ headless: true });
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, locale: 'es-CL', extraHTTPHeaders: { 'X-Forwarded-For': `10.99.${Math.floor(Math.random() * 250)}.${Math.floor(Math.random() * 250)}` } });
const page = await context.newPage();
await uiLogin(page, BASE, email, seed.password);

let current;
page.on('console', (m) => { if (m.type() === 'error' && current) current.console.push(m.text().slice(0, 300)); });
page.on('pageerror', (e) => { if (current) current.console.push(`pageerror: ${e.message.slice(0, 300)}`); });
page.on('response', async (r) => {
  const u = new URL(r.url());
  if (!current || !u.pathname.startsWith('/api/v1')) return;
  let body = '';
  try { if (r.status() >= 400 || /json/.test(r.headers()['content-type'] || '')) body = (await r.text()).slice(0, 600); } catch { /* sin cuerpo */ }
  current.api.push({ m: r.request().method(), p: u.pathname + u.search, s: r.status(), body });
});

const results = [];
for (const [i, route] of list.entries()) {
  current = { route, api: [], console: [] };
  try {
    await page.goto(BASE + route, { waitUntil: 'domcontentloaded', timeout: 120000 });
    await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
    await page.waitForTimeout(2500);
  } catch (e) { current.navError = e.message.slice(0, 200); }
  current.finalUrl = page.url().replace(BASE, '');
  current.title = await page.title().catch(() => null);
  current.h1 = await page.locator('main h1').first().innerText({ timeout: 2000 }).catch(() => null);
  current.text = (await page.locator('main').first().innerText({ timeout: 2000 }).catch(() => null))
    ?? (await page.locator('body').innerText().catch(() => ''));
  current.text = current.text.slice(0, 6000);
  current.sidebar = route === '/dashboard' ? await page.locator('aside').first().innerText().catch(() => '') : undefined;
  const name = `${String(i + 1).padStart(2, '0')}-${route.replace(/\//g, '_').replace(/^_/, '') || 'root'}`.slice(0, 60);
  await page.screenshot({ path: path.join(outDir, `${name}.png`), fullPage: true }).catch(() => {});
  current.shot = `${name}.png`;
  results.push(current);
  console.log(`${role} ${route} -> ${current.finalUrl} | title=${current.title} | h1=${current.h1} | api=${current.api.map((a) => a.s).join(',')} | cons=${current.console.length}`);
  await page.waitForTimeout(700);
}
writeFileSync(path.join(outDir, `walk-${role}.json`), JSON.stringify(results, null, 2));
await browser.close();
