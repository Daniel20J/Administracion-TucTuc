import { test, expect } from '@playwright/test';

test('consulta real mediante proxy y protección de flota sin sesión', async ({ page, request }) => {
  const errors: string[] = [];
  page.on('pageerror', error => errors.push(error.message));
  await page.goto('/estado');
  await expect(page.getByRole('heading', { name: 'Bienvenido a TucTuc Manager' })).toBeVisible();
  await expect(page.getByText('Consulta pendiente')).toBeVisible();
  await page.getByRole('button', { name: 'Comprobar conexión' }).click();
  await expect(page.getByText('Servicio disponible')).toBeVisible();
  const protectedRoute = await request.get('/api/v1/lineas');
  expect(protectedRoute.status()).toBe(401);
  expect((await protectedRoute.json()).codigo).toBe('AUTHENTICATION_REQUIRED');
  const processHealth = await request.get('/api/v1/health');
  expect(await processHealth.json()).toEqual({ status: 'UP' });
  expect(errors).toEqual([]);
});

for (const [width, height] of [[320, 800], [360, 800], [390, 844], [768, 1024], [1024, 768], [1366, 768], [1440, 900], [1920, 1080]]) {
  test(`fundamentos legibles a ${width}×${height}`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width: width!, height: height! });
    await page.goto('/estado');
    await expect(page.getByRole('button', { name: 'Comprobar conexión' })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    const headerColor = await page.locator('header').evaluate(element => getComputedStyle(element).backgroundColor);
    if (width! >= 900) expect(headerColor).toBe('rgb(75, 76, 78)');
    await page.screenshot({ path: testInfo.outputPath(`fundamentos-${width}.png`), fullPage: true });
  });
}
