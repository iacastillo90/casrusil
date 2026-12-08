import { chromium } from 'playwright';
const b = await chromium.launch({ channel: 'chrome' }); const p = await b.newPage();
p.on('response', async r => { if (r.url().includes('/auth/register')) console.log('API', r.status(), (await r.text()).slice(0,200)); });
await p.goto('http://localhost:3150/register'); await p.waitForLoadState('networkidle');
await p.getByLabel('RUT Empresa').fill('76.555.444-6'); await p.getByLabel('Razón Social').fill('Empresa Registro SpA');
await p.getByLabel('Email Admin').fill('admin.reg@audit6.test'); await p.getByLabel('Contraseña', { exact: true }).fill('Audit6Pass!2026');
await p.getByLabel('Confirmar Contraseña').fill('Audit6Pass!2026'); await p.getByRole('button', { name: 'Registrarse' }).click();
await p.waitForTimeout(5000); console.log('URL', p.url()); console.log((await p.locator('body').innerText()).replace(/\n+/g,' | ').slice(0,500));
await b.close();
