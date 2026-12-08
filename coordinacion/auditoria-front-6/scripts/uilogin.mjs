// Login real por el formulario (llena el store del front como un usuario).
export async function uiLogin(page, base, email, password) {
  await page.goto(base + '/login', { waitUntil: 'domcontentloaded', timeout: 120000 });
  const btn = page.getByRole('button', { name: /Iniciar Sesión/i });
  await btn.waitFor({ state: 'visible', timeout: 60000 });
  await page.waitForLoadState('networkidle', { timeout: 30000 }).catch(() => {});
  await page.getByLabel('Correo Electrónico').fill(email);
  await page.getByLabel('Contraseña').fill(password);
  for (let i = 0; i < 60 && !(await btn.isEnabled()); i++) await page.waitForTimeout(500);
  await btn.click();
  await page.waitForURL(/\/dashboard/, { timeout: 90000 });
  await page.waitForLoadState('networkidle', { timeout: 20000 }).catch(() => {});
}
