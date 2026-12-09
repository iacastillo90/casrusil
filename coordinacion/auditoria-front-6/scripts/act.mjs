// Acciones sobre una página. Uso: node act.mjs <seed.json> <ROL> <shot-prefix> <ruta> '<pasos JSON>'
// Paso: {click:"texto"} | {clickSel:"css"} | {fill:["label o placeholder","valor"]} | {fillSel:["css","valor"]}
//       {select:["css","valor"]} | {wait:ms} | {dump:true} | {goto:"/ruta"} | {upload:["css","archivo"]}
import { chromium } from 'playwright';
import { uiLogin } from './uilogin.mjs';
import { readFileSync } from 'node:fs';

const [seedFile, role, shot, route, stepsJson] = process.argv.slice(2);
const seed = JSON.parse(readFileSync(seedFile, 'utf8'));
const BASE = 'http://localhost:3150';
const steps = JSON.parse(stepsJson || '[]');
const browser = await chromium.launch({ channel: 'chrome', headless: true });
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, locale: 'es-CL', acceptDownloads: true,
  extraHTTPHeaders: { 'X-Forwarded-For': `10.98.${Math.floor(Math.random() * 250)}.${Math.floor(Math.random() * 250)}` } });
const page = await context.newPage();
await uiLogin(page, BASE, seed.users[role], seed.password);
const log = (...a) => console.log(...a);
page.on('response', async (r) => {
  const u = new URL(r.url());
  if (!u.pathname.startsWith('/api/v1') || /indicators|auth\/me|notifications|sii\/status/.test(u.pathname)) return;
  if (r.request().method() === 'GET' && r.status() < 400) { log(`  API ${r.request().method()} ${u.pathname}${u.search} ${r.status()}`); return; }
  let b = ''; try { b = (await r.text()).slice(0, 700); } catch { /* */ }
  let req = ''; try { req = (r.request().postData() || '').slice(0, 400); } catch { /* */ }
  log(`  API ${r.request().method()} ${u.pathname}${u.search} ${r.status()} req=${req} resp=${b}`);
});
page.on('download', async (d) => { log(`  DOWNLOAD ${d.suggestedFilename()}`); await d.saveAs('/home/user/a6/dl/' + d.suggestedFilename()).catch(()=>{}); });
page.on('dialog', (d) => { log(`  DIALOG ${d.message()}`); d.accept(); });
const settle = async () => { await page.waitForLoadState('networkidle', { timeout: 20000 }).catch(() => {}); await page.waitForTimeout(1500); };
const dump = async (tag) => {
  const toasts = await page.locator('[data-sonner-toast], [role="status"], [role="alert"]').allInnerTexts().catch(() => []);
  const main = await page.locator('main').first().innerText().catch(() => '');
  const dlg = await page.locator('[role="dialog"]').allInnerTexts().catch(() => []);
  log(`--- DUMP ${tag} url=${page.url().replace(BASE, '')}`);
  if (toasts.length) log('TOASTS:', JSON.stringify(toasts));
  if (dlg.length) log('DIALOG:', dlg.join(' || ').replace(/\n+/g, ' | ').slice(0, 2500));
  log('MAIN:', main.replace(/\n+/g, ' | ').slice(0, 3500));
};
await page.goto(BASE + route, { waitUntil: 'domcontentloaded', timeout: 120000 });
await settle();
let n = 0;
for (const s of steps) {
  try {
    if (s.goto) { await page.goto(BASE + s.goto, { waitUntil: 'domcontentloaded' }); await settle(); }
    if (s.click) { await page.getByText(s.click, { exact: !!s.exact }).filter({ visible: true }).last().click({ timeout: 10000 }); await settle(); }
    if (s.role) { await page.getByRole(s.role[0], { name: s.role[1] }).filter({ visible: true }).last().click({ timeout: 10000 }); await settle(); }
    if (s.clickSel) { await page.locator(s.clickSel).filter({ visible: true }).first().click({ timeout: 10000 }); await settle(); }
    if (s.fill) {
      const byLabel = page.getByLabel(s.fill[0]).filter({ visible: true });
      const loc = (await byLabel.count()) ? byLabel.first() : page.getByPlaceholder(s.fill[0]).filter({ visible: true }).first();
      await loc.fill(String(s.fill[1]), { timeout: 10000 });
    }
    if (s.fillSel) await page.locator(s.fillSel[0]).filter({ visible: true }).first().fill(String(s.fillSel[1]), { timeout: 10000 });
    if (s.select) await page.locator(s.select[0]).first().selectOption(s.select[1]);
    if (s.upload) await page.locator(s.upload[0]).first().setInputFiles(s.upload[1]);
    if (s.wait) await page.waitForTimeout(s.wait);
    if (s.dump) await dump(s.tag || `step${n}`);
    if (s.shot) await page.screenshot({ path: `${shot}-${s.shot}.png`, fullPage: true });
  } catch (e) { log(`  STEP ERROR ${JSON.stringify(s)}: ${e.message.split('\n')[0]}`); }
  n++;
}
await dump('final');
await page.screenshot({ path: `${shot}.png`, fullPage: true });
await browser.close();
