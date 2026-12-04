import { randomBytes } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { test, expect, request as apiRequest } from '@playwright/test';
import type { APIRequestContext, APIResponse, Page, Request } from '@playwright/test';
import { v7 as uuidv7 } from 'uuid';
import type { Line, LineHistory, Owner, Pilot, User, Vehicle } from '../src/types/domain';

// This test creates real records. Refuse to run against the user's local database.
const QA_ORIGIN = 'http://127.0.0.1:8099';
interface Credentials { username: string; email: string; password: string }
interface Actor { context: APIRequestContext; token: string }
interface Items<T> { items: T[]; totalElements: number }

function observePosts(page: Page, path: string) {
  let count = 0;
  const observe = (request: Request) => {
    if (request.method() === 'POST' && new URL(request.url()).pathname === `/api/v1${path}`) count++;
  };
  page.on('request', observe);
  return { count: () => count, stop: () => page.off('request', observe) };
}

function credentials(): Credentials {
  let value: unknown;
  try {
    value = JSON.parse(readFileSync(resolve(process.cwd(), '../.tools/phase1-qa-credentials.json'), 'utf8'));
  } catch {
    throw new Error('Falta el archivo válido de credenciales exclusivas del entorno QA aislado. No se ejecutará con una cuenta real.');
  }
  if (!value || typeof value !== 'object' || !['username', 'email', 'password'].every(key =>
    key in value && typeof (value as Record<string, unknown>)[key] === 'string' && Boolean((value as Record<string, unknown>)[key]))) {
    throw new Error('Las credenciales QA requieren username, email y password no vacíos.');
  }
  return value as Credentials;
}

async function csrf(context: APIRequestContext): Promise<Record<string, string>> {
  const response = await context.get('/api/v1/auth/csrf');
  expect(response.status(), 'Obtener CSRF real').toBe(200);
  const body = await response.json() as { token: string; headerName: string };
  expect(body.headerName).toBe('X-XSRF-TOKEN');
  expect(typeof body.token === 'string' && body.token.length > 0).toBe(true);
  return { [body.headerName]: body.token };
}

async function authenticate(context: APIRequestContext, account: Pick<Credentials, 'username' | 'password'>): Promise<Actor> {
  const response = await context.post('/api/v1/auth/login', {
    headers: await csrf(context), data: { identificador: account.username, password: account.password },
  });
  expect(response.status(), 'Autenticación de una cuenta exclusiva QA').toBe(200);
  const body = await response.json() as { accessToken: string };
  expect(typeof body.accessToken === 'string' && body.accessToken.length > 0).toBe(true);
  return { context, token: body.accessToken };
}

async function get<T>(actor: Actor, path: string): Promise<T> {
  const response = await actor.context.get(`/api/v1${path}`, { headers: { Authorization: `Bearer ${actor.token}` } });
  expect(response.status(), `GET ${path}`).toBe(200);
  return await response.json() as T;
}

async function status(actor: Actor, path: string, expected: number): Promise<void> {
  const response = await actor.context.get(`/api/v1${path}`, { headers: { Authorization: `Bearer ${actor.token}` } });
  expect(response.status(), `Permiso GET ${path}`).toBe(expected);
}

async function command(actor: Actor, method: 'POST' | 'PUT' | 'PATCH', path: string,
  data: Record<string, unknown>, expected = 200, operation = uuidv7()): Promise<APIResponse> {
  const response = await actor.context.fetch(`/api/v1${path}`, {
    method, data,
    headers: { ...await csrf(actor.context), Authorization: `Bearer ${actor.token}`, 'Idempotency-Key': operation },
  });
  expect(response.status(), `${method} ${path}`).toBe(expected);
  return response;
}

async function create<T>(actor: Actor, path: string, data: Record<string, unknown>): Promise<T> {
  return await (await command(actor, 'POST', path, data, 201)).json() as T;
}

async function browserLogin(page: Page, account: Pick<Credentials, 'username' | 'password'>): Promise<string> {
  await page.goto('/login');
  await expect(page.getByRole('heading', { name: 'Iniciar sesión', exact: true })).toBeVisible();
  await page.getByLabel('Usuario o correo', { exact: false }).fill(account.username);
  await page.getByLabel('Contraseña (obligatorio)', { exact: true }).fill(account.password);
  const pending = page.waitForResponse(response => response.url().endsWith('/api/v1/auth/login') && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Iniciar sesión', exact: true }).click();
  const response = await pending;
  expect(response.status(), 'Inicio de sesión desde navegador').toBe(200);
  await expect(page.getByRole('heading', { name: /^(Panel de flota|Mi unidad)$/ })).toBeVisible();
  const body = await response.json() as { accessToken: string };
  return body.accessToken;
}

test('Fase 1 real: altas, flota, reasignación, tres roles y revocación', async ({ page, browser, baseURL }, testInfo) => {
  test.setTimeout(240_000);
  if (baseURL !== QA_ORIGIN || process.env.E2E_BASE_URL !== QA_ORIGIN) {
    throw new Error('phase1.spec.ts requiere E2E_BASE_URL=http://127.0.0.1:8099 y la base QA aislada.');
  }
  const adminCredentials = credentials();
  const apiContexts: APIRequestContext[] = [];
  const browserContexts: Awaited<ReturnType<typeof browser.newContext>>[] = [];
  const javascriptErrors: string[] = [];
  page.on('pageerror', error => javascriptErrors.push(error.name));
  const suffix = randomBytes(4).toString('hex');
  const prefix = `qa_${suffix}`;
  async function actor(account: Pick<Credentials, 'username' | 'password'>): Promise<Actor> {
    const context = await apiRequest.newContext({ baseURL: QA_ORIGIN });
    apiContexts.push(context);
    return authenticate(context, account);
  }
  async function account(admin: Actor, kind: 'PROPIETARIO' | 'PILOTO', label: string) {
    const username = `${prefix}_${label}`;
    const password = `Qa!${randomBytes(24).toString('base64url')}`;
    const user = await create<User>(admin, '/usuarios', { username, password, email: `${username}@example.invalid`, rol: kind });
    return { username, password, user };
  }
  try {
    await test.step('Login real y fixture de dos propietarios separados', async () => {
      await page.setViewportSize({ width: 1366, height: 768 });
      await page.goto('/login');
      await expect(page.getByRole('heading', { name: 'Iniciar sesión', exact: true })).toBeVisible();
      await page.screenshot({ path: testInfo.outputPath('fase1-login.png'), fullPage: true });
    });
    const admin = await actor(adminCredentials);
    const adminBrowserToken = await browserLogin(page, adminCredentials);
    await status(admin, '/openapi', 200);
    const ownerAccountA = await account(admin, 'PROPIETARIO', 'owner_a');
    const ownerAccountB = await account(admin, 'PROPIETARIO', 'owner_b');
    const pilotAccountA = await account(admin, 'PILOTO', 'pilot_a');
    const pilotAccountB = await account(admin, 'PILOTO', 'pilot_b');
    const ownerA = await create<Owner>(admin, '/propietarios', { usuarioId: ownerAccountA.user.id, nombre: `QA propietario A ${suffix}`, telefono: '55501001' });
    const ownerB = await create<Owner>(admin, '/propietarios', { usuarioId: ownerAccountB.user.id, nombre: `QA propietario B ${suffix}`, telefono: '55501002' });
    const pilotA = await create<Pilot>(admin, '/pilotos', { usuarioId: pilotAccountA.user.id, nombre: `QA piloto A ${suffix}`, telefono: '55501003', licencia: `LIC-A-${suffix}`, fechaIngreso: '2020-01-01' });
    const pilotB = await create<Pilot>(admin, '/pilotos', { usuarioId: pilotAccountB.user.id, nombre: `QA piloto B ${suffix}`, telefono: '55501004', licencia: `LIC-B-${suffix}`, fechaIngreso: '2020-01-01' });
    const vehicleA1 = await test.step('Vehículo UI: corregir propietario obligatorio permite una sola alta', async () => {
      await page.goto('/vehiculos');
      await page.getByRole('button', { name: 'Crear vehículo', exact: true }).click();
      const dialog = page.getByRole('dialog', { name: 'Crear vehículo', exact: true });
      await dialog.getByLabel('Placa (obligatorio)', { exact: true }).fill(`Q${suffix}A1`);
      await dialog.getByLabel('Marca (obligatorio)', { exact: true }).fill('Bajaj');
      await dialog.getByLabel('Modelo (obligatorio)', { exact: true }).fill('RE');
      await dialog.getByLabel('Año (obligatorio)', { exact: true }).fill('2025');
      await dialog.getByLabel('Color (obligatorio)', { exact: true }).fill('Rojo');
      const posts = observePosts(page, '/tuc-tucs');
      try {
        await dialog.getByRole('button', { name: 'Crear registro', exact: true }).click();
        await expect(dialog.getByText('Selecciona una opción válida', { exact: true })).toBeVisible();
        expect(posts.count(), 'No enviar vehículo sin propietario').toBe(0);
        await dialog.getByRole('textbox', { name: 'Buscar en Propietario', exact: true }).fill(ownerA.nombre);
        const select = dialog.getByLabel('Propietario (obligatorio)', { exact: true });
        await expect(select.locator(`option[value="${ownerA.id}"]`)).toHaveCount(1);
        await select.selectOption(ownerA.id);
        await expect(dialog.getByText('Selecciona una opción válida', { exact: true })).toHaveCount(0);
        const pending = page.waitForResponse(response => response.url().endsWith('/api/v1/tuc-tucs') && response.request().method() === 'POST');
        await dialog.getByRole('button', { name: 'Crear registro', exact: true }).click();
        const response = await pending;
        expect(response.status(), 'Alta UI de vehículo tras corregir propietario').toBe(201);
        const created = await response.json() as Vehicle;
        await expect(dialog).not.toBeVisible();
        expect(posts.count(), 'Una sola alta de vehículo tras corregir selección').toBe(1);
        expect((await get<Vehicle>(admin, `/tuc-tucs/${created.id}`)).propietarioId).toBe(ownerA.id);
        const matches = await get<Items<Vehicle>>(admin, `/tuc-tucs?q=${encodeURIComponent(created.placa)}&size=100`);
        expect(matches.items.filter(vehicle => vehicle.placa === created.placa).map(vehicle => vehicle.id)).toEqual([created.id]);
        return created;
      } finally {
        posts.stop();
      }
    });
    const vehicleA2 = await create<Vehicle>(admin, '/tuc-tucs', { placa: `Q${suffix}A2`, marca: 'TVS', modelo: 'King', anio: 2026, color: 'Azul', propietarioId: ownerA.id });
    const vehicleB = await create<Vehicle>(admin, '/tuc-tucs', { placa: `Q${suffix}B1`, marca: 'Bajaj', modelo: 'RE', anio: 2024, color: 'Verde', propietarioId: ownerB.id });
    const numberA = `QA-${suffix}-A`.toUpperCase();
    let lineA: Line;
    await test.step('Alta de línea mediante formulario UI conectado a API', async () => {
      await page.goto('/lineas');
      await page.getByRole('button', { name: 'Crear línea', exact: true }).click();
      const dialog = page.getByRole('dialog', { name: 'Crear línea', exact: true });
      await dialog.getByLabel('Número de línea', { exact: false }).fill(numberA);
      await dialog.getByLabel('Observación', { exact: true }).fill('Alta real desde navegador en base QA aislada.');
      const posts = observePosts(page, '/lineas');
      try {
      await dialog.getByRole('button', { name: 'Crear registro', exact: true }).click();
      await expect(dialog.getByText('Selecciona una opción válida', { exact: true })).toBeVisible();
      expect(posts.count(), 'No enviar línea sin propietario').toBe(0);
      await dialog.getByRole('textbox', { name: 'Buscar en Propietario', exact: true }).fill(ownerA.nombre);
      const select = dialog.getByLabel('Propietario (obligatorio)', { exact: true });
      await expect(select.locator(`option[value="${ownerA.id}"]`)).toHaveCount(1);
      await select.selectOption(ownerA.id);
      await expect(dialog.getByText('Selecciona una opción válida', { exact: true })).toHaveCount(0);
      const pending = page.waitForResponse(response => response.url().endsWith('/api/v1/lineas') && response.request().method() === 'POST');
      await dialog.getByRole('button', { name: 'Crear registro', exact: true }).click();
      const response = await pending;
      expect(response.status(), 'Alta UI de línea').toBe(201);
      lineA = await response.json() as Line;
      await expect(dialog).not.toBeVisible();
      await expect(page.getByRole('heading', { name: `Línea ${numberA}`, exact: true })).toBeVisible();
      expect(posts.count(), 'Una sola alta de línea tras corregir selección').toBe(1);
      expect((await get<Line>(admin, `/lineas/${lineA.id}`)).numero).toBe(numberA);
      } finally {
        posts.stop();
      }
    });
    // Assigned in the awaited step above; no setup is skipped or mocked.
    const lineAId = lineA!.id;
    const lineB = await create<Line>(admin, '/lineas', { numero: `QA-${suffix}-B`, propietarioId: ownerB.id, observacion: 'Ámbito independiente B' });
    await command(admin, 'POST', `/pilotos/${pilotA.id}/asignar`, { lineaId: lineAId, motivo: 'QA asignación piloto A', version: (await get<Pilot>(admin, `/pilotos/${pilotA.id}`)).version });
    await command(admin, 'POST', `/pilotos/${pilotB.id}/asignar`, { lineaId: lineB.id, motivo: 'QA asignación piloto B', version: (await get<Pilot>(admin, `/pilotos/${pilotB.id}`)).version });
    await command(admin, 'POST', `/lineas/${lineB.id}/asignar-tuc-tuc`, { tucTucId: vehicleB.id, motivo: 'QA vehículo propietario B', version: (await get<Line>(admin, `/lineas/${lineB.id}`)).version });

    await test.step('Asignación y reasignación UI preservan piloto e historial', async () => {
      await page.goto(`/lineas/${lineAId}`);
      await expect(page.getByRole('heading', { name: `Línea ${numberA}`, exact: true })).toBeVisible();
      for (const [vehicle, action, reason] of [
        [vehicleA1, 'Asignar vehículo', 'QA primera asignación física'],
        [vehicleA2, 'Reasignar vehículo', 'QA cambio físico conserva piloto'],
      ] as const) {
        await page.getByRole('button', { name: action, exact: true }).click();
        const dialog = page.getByRole('dialog', { name: 'Asignar vehículo', exact: true });
        const select = dialog.getByLabel('Vehículo del propietario (obligatorio)', { exact: true });
        const posts = observePosts(page, `/lineas/${lineAId}/asignar-tuc-tuc`);
        try {
        await dialog.getByLabel('Motivo', { exact: false }).fill(reason);
        if (vehicle.id === vehicleA1.id) {
          await dialog.getByRole('button', { name: 'Confirmar operación', exact: true }).click();
          await expect(dialog.getByText('Selecciona un registro', { exact: true })).toBeVisible();
          expect(posts.count(), 'No asignar sin seleccionar vehículo').toBe(0);
        }
        await expect(select.locator(`option[value="${vehicle.id}"]`)).toHaveCount(1);
        await select.selectOption(vehicle.id);
        await expect(dialog.getByText('Selecciona un registro', { exact: true })).toHaveCount(0);
        const pending = page.waitForResponse(response => response.url().endsWith(`/lineas/${lineAId}/asignar-tuc-tuc`) && response.request().method() === 'POST');
        await dialog.getByRole('button', { name: 'Confirmar operación', exact: true }).click();
        const assignmentResponse = await pending;
        if (assignmentResponse.status() !== 200) {
          const headers = await assignmentResponse.request().allHeaders();
          const cookie = headers.cookie?.split(';').map(value => value.trim()).find(value => value.startsWith('XSRF-TOKEN='))?.slice('XSRF-TOKEN='.length);
          const responseHeaders = await assignmentResponse.allHeaders();
          const diagnostic = JSON.stringify({
            action, status: assignmentResponse.status(), authorizationPresent: Boolean(headers.authorization),
            csrfHeaderPresent: Boolean(headers['x-xsrf-token']), csrfCookiePresent: Boolean(cookie),
            csrfHeaderMatchesCookie: Boolean(cookie && headers['x-xsrf-token'] === decodeURIComponent(cookie)),
            csrfDeletedByResponse: /xsrf-token=;/i.test(responseHeaders['set-cookie'] ?? ''),
          });
          const diagnosticPath = testInfo.outputPath('asignacion-ui-diagnostico-seguro.json');
          writeFileSync(diagnosticPath, diagnostic);
          await testInfo.attach('asignacion-ui-diagnostico-seguro', { contentType: 'application/json', path: diagnosticPath });
        }
        expect(assignmentResponse.status(), 'Asignación UI de vehículo').toBe(200);
        await expect(dialog).not.toBeVisible();
        await expect(page.getByRole('region', { name: 'Vehículo asignado', exact: true }).getByText(vehicle.placa, { exact: true })).toBeVisible();
        await expect(page.getByRole('region', { name: 'Piloto asignado', exact: true }).getByText(pilotA.nombre, { exact: true })).toBeVisible();
        expect(posts.count(), 'Una sola asignación tras corregir selección').toBe(1);
        } finally {
          posts.stop();
        }
      }
      const current = await get<Line>(admin, `/lineas/${lineAId}`);
      expect(current.tucTuc?.id).toBe(vehicleA2.id);
      expect(current.piloto?.id).toBe(pilotA.id);
      expect(current.estadoOperativo).toBe('OPERANDO');
      const history = await get<LineHistory>(admin, `/lineas/${lineAId}/historial`);
      expect(history.asignacionesVehiculo).toHaveLength(2);
      expect(history.asignacionesVehiculo.filter(row => row.hasta === null).map(row => row.referenciaId)).toEqual([vehicleA2.id]);
      expect(history.asignacionesVehiculo.find(row => row.referenciaId === vehicleA1.id)?.hasta).toBeTruthy();
      expect(history.asignacionesPiloto).toHaveLength(1);
      expect(history.asignacionesPiloto[0]?.referenciaId).toBe(pilotA.id);
      await expect(page.getByRole('region', { name: 'Historial de la línea', exact: true }).getByText('QA cambio físico conserva piloto', { exact: true }).first()).toBeVisible();
      for (const [width, height] of [[320, 800], [390, 844], [1366, 768]] as const) {
        await page.setViewportSize({ width, height });
        await expect(page.getByRole('heading', { name: `Línea ${numberA}`, exact: true })).toBeVisible();
        expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), `Detalle autenticado sin overflow a ${width}px`).toBe(true);
        await page.screenshot({ path: testInfo.outputPath(`fase1-detalle-${width}.png`), fullPage: true });
      }
    });

    const ownerActorA = await actor(ownerAccountA);
    const ownerActorB = await actor(ownerAccountB);
    const pilotActorA = await actor(pilotAccountA);
    const pilotActorB = await actor(pilotAccountB);
    await test.step('Scopes reales de ambos propietarios y pilotos; negativas con CSRF válido', async () => {
      for (const [who, ownLine, foreignLine, ownVehicle, foreignVehicle, ownPilot, foreignPilot] of [
        [ownerActorA, lineAId, lineB.id, vehicleA2.id, vehicleB.id, pilotA.id, pilotB.id],
        [ownerActorB, lineB.id, lineAId, vehicleB.id, vehicleA2.id, pilotB.id, pilotA.id],
        [pilotActorA, lineAId, lineB.id, vehicleA2.id, vehicleB.id, pilotA.id, pilotB.id],
        [pilotActorB, lineB.id, lineAId, vehicleB.id, vehicleA2.id, pilotB.id, pilotA.id],
      ] as const) {
        expect((await get<Items<Line>>(who, '/lineas?size=100')).items.map(row => row.id)).toEqual([ownLine]);
        expect((await get<Items<Line>>(who, '/lineas/estado-flota?size=100')).items.map(row => row.id)).toEqual([ownLine]);
        expect((await get<Items<Pilot>>(who, '/pilotos?size=100')).items.map(row => row.id)).toEqual([ownPilot]);
        await status(who, `/lineas/${ownLine}`, 200);
        await status(who, `/tuc-tucs/${ownVehicle}`, 200);
        await status(who, `/lineas/${foreignLine}`, 404);
        await status(who, `/tuc-tucs/${foreignVehicle}`, 404);
        await status(who, `/pilotos/${foreignPilot}`, 404);
        await status(who, '/usuarios', 403);
        await status(who, '/openapi', 403);
      }
      expect((await get<Items<Owner>>(ownerActorA, '/propietarios')).items.map(row => row.id)).toEqual([ownerA.id]);
      await status(ownerActorA, `/propietarios/${ownerB.id}`, 404);
      expect((await get<Items<Vehicle>>(ownerActorA, '/tuc-tucs?size=100')).items.map(row => row.id).sort()).toEqual([vehicleA1.id, vehicleA2.id].sort());
      expect((await get<Items<Vehicle>>(pilotActorA, '/tuc-tucs?size=100')).items.map(row => row.id)).toEqual([vehicleA2.id]);
      await status(pilotActorA, `/tuc-tucs/${vehicleA1.id}`, 404);
      await status(pilotActorA, `/lineas/${lineAId}/historial`, 403);
      await status(pilotActorA, '/propietarios', 403);
      await command(pilotActorA, 'POST', '/lineas', { numero: `DENY-${suffix}`, propietarioId: ownerA.id }, 403);
      await command(pilotActorA, 'PATCH', `/tuc-tucs/${vehicleA2.id}/activo`, { activo: false, motivo: 'QA permiso prohibido piloto', version: (await get<Vehicle>(admin, `/tuc-tucs/${vehicleA2.id}`)).version }, 403);
      await command(pilotActorA, 'POST', '/usuarios', { username: `${prefix}_denied`, email: `${prefix}_denied@example.invalid`, password: `Qa!${randomBytes(24).toString('base64url')}`, rol: 'ADMIN' }, 403);
      // Payments do not exist in F1. A pilot must still be denied before routing.
      await command(pilotActorA, 'POST', '/pagos', { monto: '1.00' }, 403);
      await command(ownerActorA, 'PATCH', `/tuc-tucs/${vehicleB.id}/activo`, { activo: false, motivo: 'QA ID ajeno', version: (await get<Vehicle>(admin, `/tuc-tucs/${vehicleB.id}`)).version }, 404);
    });

    await test.step('Propietario inactiva y reactiva conservando asignaciones', async () => {
      for (const activo of [false, true]) {
        const before = await get<Vehicle>(ownerActorA, `/tuc-tucs/${vehicleA2.id}`);
        await command(ownerActorA, 'PATCH', `/tuc-tucs/${vehicleA2.id}/activo`, { activo, motivo: `QA propietario ${activo ? 'reactiva' : 'inactiva'}`, version: before.version });
        const current = await get<Line>(ownerActorA, `/lineas/${lineAId}`);
        expect(current.tucTuc?.id).toBe(vehicleA2.id);
        expect(current.piloto?.id).toBe(pilotA.id);
        expect(current.tucTuc?.activo).toBe(activo);
        expect(current.estadoOperativo).toBe(activo ? 'OPERANDO' : 'INACTIVO');
      }
      expect((await get<LineHistory>(admin, `/lineas/${lineAId}/historial`)).asignacionesVehiculo).toHaveLength(2);
    });

    await test.step('Restauración real por cookie HttpOnly y logout revoca la sesión', async () => {
      const before = (await page.context().cookies(`${QA_ORIGIN}/api/v1/auth/refresh`)).find(cookie => cookie.name === 'tuctuc_refresh');
      expect(Boolean(before?.httpOnly)).toBe(true);
      expect(before?.sameSite).toBe('Strict');
      const refreshing = page.waitForResponse(response => response.url().endsWith('/api/v1/auth/refresh') && response.request().method() === 'POST');
      await page.reload();
      expect((await refreshing).status(), 'Rotación al restaurar sesión en memoria').toBe(200);
      await expect(page.getByRole('heading', { name: `Línea ${numberA}`, exact: true })).toBeVisible();
      const after = (await page.context().cookies(`${QA_ORIGIN}/api/v1/auth/refresh`)).find(cookie => cookie.name === 'tuctuc_refresh');
      expect(Boolean(before?.value && after?.value && before.value !== after.value)).toBe(true);
      expect(await page.evaluate(() => ({ local: localStorage.length, session: sessionStorage.length }))).toEqual({ local: 0, session: 0 });
      const loggingOut = page.waitForResponse(response => response.url().endsWith('/api/v1/auth/logout') && response.request().method() === 'POST');
      await page.getByRole('button', { name: 'Salir', exact: true }).click();
      expect((await loggingOut).status()).toBe(204);
      await expect(page.getByRole('heading', { name: 'Iniciar sesión', exact: true })).toBeVisible();
      await status({ context: admin.context, token: adminBrowserToken }, '/auth/me', 401);
      expect((await page.context().cookies(`${QA_ORIGIN}/api/v1/auth/refresh`)).some(cookie => cookie.name === 'tuctuc_refresh')).toBe(false);
      await page.goto(`/lineas/${lineAId}`);
      await expect(page.getByRole('heading', { name: 'Iniciar sesión', exact: true })).toBeVisible();
    });

    await test.step('Interfaz por rol y desactivación revoca JWT del piloto inmediatamente', async () => {
      const ownerContext = await browser.newContext({ baseURL: QA_ORIGIN, viewport: { width: 390, height: 844 } });
      browserContexts.push(ownerContext);
      const ownerPage = await ownerContext.newPage();
      ownerPage.on('pageerror', error => javascriptErrors.push(error.name));
      await browserLogin(ownerPage, ownerAccountA);
      await ownerPage.goto('/lineas');
      await expect(ownerPage.getByRole('heading', { name: `Línea ${numberA}`, exact: true })).toBeVisible();
      await expect(ownerPage.getByRole('heading', { name: `Línea ${lineB.numero}`, exact: true })).toHaveCount(0);
      await expect(ownerPage.getByRole('button', { name: 'Crear línea', exact: true })).toHaveCount(0);
      expect(await ownerPage.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      await ownerPage.screenshot({ path: testInfo.outputPath('fase1-propietario-390.png'), fullPage: true });

      const pilotContext = await browser.newContext({ baseURL: QA_ORIGIN, viewport: { width: 320, height: 800 } });
      browserContexts.push(pilotContext);
      const pilotPage = await pilotContext.newPage();
      pilotPage.on('pageerror', error => javascriptErrors.push(error.name));
      await browserLogin(pilotPage, pilotAccountA);
      await pilotPage.goto(`/lineas/${lineAId}`);
      await expect(pilotPage.getByRole('heading', { name: `Línea ${numberA}`, exact: true })).toBeVisible();
      await expect(pilotPage.getByRole('button', { name: /^(Asignar|Reasignar|Desasignar) vehículo$/ })).toHaveCount(0);
      await expect(pilotPage.getByRole('region', { name: 'Historial de la línea', exact: true })).toHaveCount(0);
      await expect(pilotPage.getByRole('link', { name: /^(Usuarios|Pagos|Cuotas)$/ })).toHaveCount(0);
      expect(await pilotPage.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      await pilotPage.screenshot({ path: testInfo.outputPath('fase1-piloto-320.png'), fullPage: true });
      const currentUser = await get<User>(admin, `/usuarios/${pilotAccountA.user.id}`);
      await command(admin, 'PATCH', `/usuarios/${currentUser.id}/activo`, { activo: false, version: currentUser.version });
      await status(pilotActorA, '/auth/me', 401);
      const deniedRefresh = await pilotActorA.context.post('/api/v1/auth/refresh', { headers: await csrf(pilotActorA.context) });
      expect(deniedRefresh.status(), 'Refresh del piloto desactivado').toBe(401);
      await pilotPage.reload();
      await expect(pilotPage.getByRole('heading', { name: 'Iniciar sesión', exact: true })).toBeVisible();
      const currentLine = await get<Line>(admin, `/lineas/${lineAId}`);
      expect(currentLine.piloto?.id).toBe(pilotA.id);
      expect(currentLine.tucTuc?.id).toBe(vehicleA2.id);
      expect(currentLine.estadoOperativo).toBe('SIN_PILOTO');
      await status(pilotActorB, '/auth/me', 200);
    });
    expect(javascriptErrors, 'Excepciones JavaScript no controladas').toEqual([]);
  } finally {
    await Promise.all(browserContexts.map(context => context.close()));
    await Promise.all(apiContexts.map(context => context.dispose()));
  }
});
