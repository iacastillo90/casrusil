import { expect, test } from '@playwright/test';
import { login, users } from './helpers';

test('ADMIN ve todos los grupos del Sidebar', async ({ page }) => {
  const { admin } = users();
  await login(page, admin.email, admin.password);

  await expect(page.getByRole('button', { name: /Contabilidad/i })).toBeVisible();
  await expect(page.getByRole('button', { name: /Tesorería y bancos/i })).toBeVisible();
  await expect(page.getByRole('button', { name: /Configuración/i })).toBeVisible();
});

/**
 * Regresión de #41: SessionGuard validaba con GET /company/profile (solo ADMIN)
 * y trataba el 403 como sesión vencida, así que SALES volvía a
 * /login?expired=1. Ahora valida con GET /auth/me y solo un 401 expira.
 * Bug: https://github.com/iacastillo90/casrusil/issues/41
 */
test('SALES solo ve Inicio, Ventas y Módulos', async ({ page }) => {
  const { sales } = users();
  // El rebote a /login llegaría después de que el SessionGuard valida la
  // sesión. Si se mira el sidebar antes, el test pasaría por carrera aunque el
  // bug volviera. Se espera la respuesta que decide la validación
  // (GET /auth/me) y a que la red quede quieta; recién ahí se exige seguir en
  // /dashboard.
  const validacion = page.waitForResponse((r) => r.url().endsWith('/api/v1/auth/me'));
  await login(page, sales.email, sales.password);
  await validacion;
  await page.waitForLoadState('networkidle');
  await expect(page).toHaveURL(/\/dashboard/);

  await expect(page.getByRole('button', { name: /Ventas/i })).toBeVisible();
  await expect(page.getByRole('button', { name: /Módulos/i })).toBeVisible();
  await expect(page.getByRole('button', { name: /Contabilidad/i })).toHaveCount(0);
  await expect(page.getByRole('button', { name: /Configuración/i })).toHaveCount(0);
});

/**
 * D11: el módulo de energía está simulado (OCPP, alertas en memoria) y quedó
 * fuera del menú y de la demo. ADMIN sigue viendo el resto de Módulos.
 */
test('Energía no aparece en el menú', async ({ page }) => {
  const { admin } = users();
  await login(page, admin.email, admin.password);

  const menu = page.getByRole('navigation', { name: 'Menú principal' });
  await expect(menu.getByRole('link', { name: 'Sostenibilidad' })).toBeVisible();
  await expect(menu.getByRole('link', { name: 'Energía' })).toHaveCount(0);
});
