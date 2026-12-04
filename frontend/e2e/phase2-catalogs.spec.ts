import { randomBytes } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { test, expect, request as apiRequest } from '@playwright/test';
import type { APIRequestContext, APIResponse, Locator, Page } from '@playwright/test';
import { v7 as uuidv7 } from 'uuid';
import type { Line, Owner, Pilot, User } from '../src/types/domain';

const QA_ORIGIN = 'http://127.0.0.1:8099';
interface Credentials { username: string; email: string; password: string }
interface Actor { context: APIRequestContext; token: string }
interface Reason { id: string; nombre: string; exonera: boolean; cuentaDiaTrabajado: boolean; activo: boolean; version: number }
interface SchemeDay { diaSemana: number; monto: string }
interface Scheme { id: string; lineaId: string; vigenteDesde: string; vigenteHasta: string | null; version: number; dias: SchemeDay[] }
interface Items<T> { items: T[]; totalElements: number }

function qaCredentials(): Credentials {
  let value: unknown;
  try {
    value = JSON.parse(readFileSync(resolve(process.cwd(), '../.tools/phase1-qa-credentials.json'), 'utf8'));
  } catch {
    throw new Error('Falta el archivo válido de credenciales exclusivas QA; no se utilizará una cuenta personal.');
  }
  if (!value || typeof value !== 'object' || !['username', 'email', 'password'].every(key =>
    key in value && typeof (value as Record<string, unknown>)[key] === 'string' && Boolean((value as Record<string, unknown>)[key]))) {
    throw new Error('El archivo de credenciales QA requiere username, email y password no vacíos.');
  }
  return value as Credentials;
}

async function csrf(context: APIRequestContext) {
  const response = await context.get('/api/v1/auth/csrf');
  expect(response.status(), 'CSRF real de QA').toBe(200);
  const body = await response.json() as { token: string; headerName: string };
  expect(body.headerName).toBe('X-XSRF-TOKEN');
  expect(typeof body.token === 'string' && body.token.length > 0).toBe(true);
  return { [body.headerName]: body.token };
}

async function login(context: APIRequestContext, account: Pick<Credentials, 'username' | 'password'>): Promise<Actor> {
  const response = await context.post('/api/v1/auth/login', {
    headers: await csrf(context), data: { identificador: account.username, password: account.password },
  });
  expect(response.status(), 'Login API exclusivo QA').toBe(200);
  const body = await response.json() as { accessToken: string };
  expect(typeof body.accessToken === 'string' && body.accessToken.length > 0).toBe(true);
  return { context, token: body.accessToken };
}

async function get<T>(actor: Actor, path: string): Promise<T> {
  const response = await actor.context.get(`/api/v1${path}`, { headers: { Authorization: `Bearer ${actor.token}` } });
  expect(response.status(), `GET ${path}`).toBe(200);
  return await response.json() as T;
}

async function deniedGet(actor: Actor, path: string, expected: number) {
  const response = await actor.context.get(`/api/v1${path}`, { headers: { Authorization: `Bearer ${actor.token}` } });
  expect(response.status(), `Permiso GET ${path}`).toBe(expected);
}

async function command(actor: Actor, method: 'POST' | 'PUT' | 'PATCH', path: string,
  data: Record<string, unknown>, expected: number): Promise<APIResponse> {
  const response = await actor.context.fetch(`/api/v1${path}`, {
    method, data, headers: { ...await csrf(actor.context), Authorization: `Bearer ${actor.token}`, 'Idempotency-Key': uuidv7() },
  });
  expect(response.status(), `${method} ${path}`).toBe(expected);
  return response;
}

async function create<T>(actor: Actor, path: string, data: Record<string, unknown>): Promise<T> {
  return await (await command(actor, 'POST', path, data, 201)).json() as T;
}

async function browserLogin(page: Page, account: Pick<Credentials, 'username' | 'password'>) {
  await page.goto('/login');
  await expect(page.getByRole('heading', { name: 'Iniciar sesión', exact: true })).toBeVisible();
  await page.getByLabel('Usuario o correo (obligatorio)', { exact: true }).fill(account.username);
  await page.getByLabel('Contraseña (obligatorio)', { exact: true }).fill(account.password);
  const pending = page.waitForResponse(response => response.url().endsWith('/api/v1/auth/login') && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Iniciar sesión', exact: true }).click();
  expect((await pending).status(), 'Login navegador QA').toBe(200);
  await expect(page.getByRole('heading', { name: /^(Panel de flota|Mi unidad)$/ })).toBeVisible();
}

function plusDays(date: string, days: number) {
  const instant = new Date(`${date}T12:00:00Z`);
  instant.setUTCDate(instant.getUTCDate() + days);
  return instant.toISOString().slice(0, 10);
}

async function businessDate(context: APIRequestContext) {
  const response = await context.get('/api/v1/health');
  expect(response.status(), 'Reloj HTTP del entorno QA').toBe(200);
  const date = response.headers().date;
  if (!date || Number.isNaN(Date.parse(date))) throw new Error('QA debe proporcionar un encabezado Date válido para derivar la fecha de negocio.');
  const parts = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Guatemala', year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts(new Date(date));
  const part = (type: string) => parts.find(value => value.type === type)?.value;
  return `${part('year')}-${part('month')}-${part('day')}`;
}

const weekdays = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'] as const;
function weekly(values: readonly string[]): SchemeDay[] {
  return values.map((monto, index) => ({ diaSemana: index + 1, monto }));
}
function orderedDays(scheme: Scheme) { return [...scheme.dias].sort((a, b) => a.diaSemana - b.diaSemana); }
async function fillDays(dialog: Locator, values: readonly string[], requireEmpty: boolean) {
  for (const [index, day] of weekdays.entries()) {
    const field = dialog.getByLabel(`${day} (GTQ) (obligatorio)`, { exact: true });
    if (requireEmpty) await expect(field).toHaveValue('');
    const amount = values[index];
    if (amount === undefined) throw new Error('La prueba requiere siete importes explícitos.');
    await field.fill(amount);
  }
}

test('Fase 2 catálogos reales: motivos, siete días, reemplazo explícito y permisos', async ({ page, browser, baseURL }, testInfo) => {
  test.setTimeout(240_000);
  if (baseURL !== QA_ORIGIN || process.env.E2E_BASE_URL !== QA_ORIGIN) {
    throw new Error('phase2-catalogs.spec.ts requiere E2E_BASE_URL=http://127.0.0.1:8099 y la base QA aislada.');
  }
  const credentials = qaCredentials();
  const contexts: APIRequestContext[] = [];
  const browserContexts: Awaited<ReturnType<typeof browser.newContext>>[] = [];
  const javascriptErrors: string[] = [];
  page.on('pageerror', error => javascriptErrors.push(error.name));
  const suffix = randomBytes(4).toString('hex');
  const prefix = `qa2_${suffix}`;
  async function actor(account: Pick<Credentials, 'username' | 'password'>) {
    const context = await apiRequest.newContext({ baseURL: QA_ORIGIN });
    contexts.push(context);
    return login(context, account);
  }
  async function account(admin: Actor, rol: 'PROPIETARIO' | 'PILOTO', name: string) {
    const username = `${prefix}_${name}`;
    const password = `Qa!${randomBytes(24).toString('base64url')}`;
    const user = await create<User>(admin, '/usuarios', { username, email: `${username}@example.invalid`, password, rol });
    return { username, password, user };
  }
  async function rolePage(account: Pick<Credentials, 'username' | 'password'>) {
    const context = await browser.newContext({ baseURL: QA_ORIGIN, viewport: { width: 1366, height: 768 } });
    browserContexts.push(context);
    const rolePage = await context.newPage();
    rolePage.on('pageerror', error => javascriptErrors.push(error.name));
    await browserLogin(rolePage, account);
    return rolePage;
  }
  try {
    const admin = await actor(credentials);
    const today = await businessDate(admin.context);
    const firstDate = plusDays(today, 2);
    const replacementDate = plusDays(today, 9);
    const firstAmounts = ['50.00', '55.00', '60.00', '65.00', '70.00', '25.00', '0.00'];
    const replacementAmounts = ['60.00', '65.00', '70.00', '75.00', '80.00', '30.00', '0.00'];
    const ownerAccountA = await account(admin, 'PROPIETARIO', 'owner_a');
    const ownerAccountB = await account(admin, 'PROPIETARIO', 'owner_b');
    const pilotAccount = await account(admin, 'PILOTO', 'pilot_a');
    const ownerA = await create<Owner>(admin, '/propietarios', { usuarioId: ownerAccountA.user.id, nombre: `QA2 propietario A ${suffix}`, telefono: '55502001' });
    const ownerB = await create<Owner>(admin, '/propietarios', { usuarioId: ownerAccountB.user.id, nombre: `QA2 propietario B ${suffix}`, telefono: '55502002' });
    const lineA = await create<Line>(admin, '/lineas', { numero: `QA2-${suffix}-A`, propietarioId: ownerA.id, observacion: 'QA independiente de catálogos A' });
    const lineB = await create<Line>(admin, '/lineas', { numero: `QA2-${suffix}-B`, propietarioId: ownerB.id, observacion: 'QA independiente de catálogos B' });
    const pilot = await create<Pilot>(admin, '/pilotos', { usuarioId: pilotAccount.user.id, nombre: `QA2 piloto A ${suffix}`, telefono: '55502003', licencia: `QA2-${suffix}`, fechaIngreso: '2020-01-01' });
    await command(admin, 'POST', `/pilotos/${pilot.id}/asignar`, { lineaId: lineA.id, motivo: 'QA catálogo lectura piloto', version: pilot.version }, 200);
    const ownerActorA = await actor(ownerAccountA);
    const ownerActorB = await actor(ownerAccountB);
    const pilotActor = await actor(pilotAccount);
    const foreignScheme = await create<Scheme>(ownerActorB, `/lineas/${lineB.id}/esquemas-cuota`, { vigenteDesde: firstDate, vigenteHasta: null, dias: weekly(['101.00', '102.00', '103.00', '104.00', '105.00', '106.00', '0.00']) });
    await browserLogin(page, credentials);
    const reasonName = `QA motivo ${suffix}`;
    let reason!: Reason;
    await test.step('ADMIN crea, edita opciones y cambia actividad de motivo mediante UI', async () => {
      await page.goto('/motivos-cuota');
      await expect(page.getByRole('heading', { name: 'Motivos de cuota', exact: true })).toBeVisible();
      await page.getByRole('button', { name: 'Crear motivo', exact: true }).click();
      let dialog = page.getByRole('dialog', { name: 'Crear motivo', exact: true });
      await dialog.getByLabel('Nombre del motivo (obligatorio)', { exact: true }).fill(reasonName);
      await dialog.getByRole('checkbox', { name: 'Exonera cuota', exact: true }).check();
      await dialog.getByRole('checkbox', { name: 'Cuenta como día trabajado', exact: true }).uncheck();
      let pending = page.waitForResponse(response => response.url().endsWith('/api/v1/motivos-no-entrega') && response.request().method() === 'POST');
      await dialog.getByRole('button', { name: 'Guardar motivo', exact: true }).click();
      let response = await pending;
      expect(response.status(), 'Alta UI motivo').toBe(201);
      reason = await response.json() as Reason;
      expect({ nombre: reason.nombre, exonera: reason.exonera, cuentaDiaTrabajado: reason.cuentaDiaTrabajado, activo: reason.activo }).toEqual({ nombre: reasonName, exonera: true, cuentaDiaTrabajado: false, activo: true });
      await expect(dialog).not.toBeVisible();
      await page.getByRole('searchbox', { name: 'Buscar motivos', exact: true }).fill(reasonName);
      await page.getByRole('button', { name: 'Buscar', exact: true }).click();
      await page.getByRole('button', { name: `Editar ${reasonName}`, exact: true }).click();
      dialog = page.getByRole('dialog', { name: 'Editar motivo', exact: true });
      await dialog.getByRole('checkbox', { name: 'Exonera cuota', exact: true }).uncheck();
      await dialog.getByRole('checkbox', { name: 'Cuenta como día trabajado', exact: true }).check();
      pending = page.waitForResponse(value => value.url().endsWith(`/api/v1/motivos-no-entrega/${reason.id}`) && value.request().method() === 'PUT');
      await dialog.getByRole('button', { name: 'Guardar motivo', exact: true }).click();
      response = await pending;
      expect(response.status(), 'Edición UI de opciones explícitas').toBe(200);
      reason = await response.json() as Reason;
      expect({ exonera: reason.exonera, cuentaDiaTrabajado: reason.cuentaDiaTrabajado }).toEqual({ exonera: false, cuentaDiaTrabajado: true });
      await expect(dialog).not.toBeVisible();
      for (const active of [false, true]) {
        await page.getByRole('button', { name: `${active ? 'Activar' : 'Desactivar'} ${reasonName}`, exact: true }).click();
        dialog = page.getByRole('dialog', { name: `${active ? 'Activar' : 'Desactivar'} motivo`, exact: true });
        pending = page.waitForResponse(value => value.url().endsWith(`/api/v1/motivos-no-entrega/${reason.id}/activo`) && value.request().method() === 'PATCH');
        await dialog.getByRole('button', { name: `Confirmar ${active ? 'activación' : 'desactivación'}`, exact: true }).click();
        response = await pending;
        expect(response.status(), 'Actividad UI del motivo').toBe(200);
        reason = await response.json() as Reason;
        expect(reason.activo).toBe(active);
        await expect(dialog).not.toBeVisible();
      }
      const matches = await get<Items<Reason>>(admin, `/motivos-no-entrega?q=${encodeURIComponent(reasonName)}&size=100`);
      expect(matches.items.map(value => value.id)).toEqual([reason.id]);
      expect(matches.items[0]?.exonera).toBe(false);
      expect(matches.items[0]?.cuentaDiaTrabajado).toBe(true);
    });

    const ownerPage = await rolePage(ownerAccountA);
    let previous!: Scheme;
    let replacement!: Scheme;
    await test.step('PROPIETARIO crea siete importes explícitos y reemplaza con ID y versión', async () => {
      await ownerPage.goto(`/lineas/${lineA.id}/esquemas`);
      await expect(ownerPage.getByRole('heading', { name: 'Esquemas de cuotas', exact: true })).toBeVisible();
      await ownerPage.getByRole('button', { name: 'Crear esquema', exact: true }).click();
      let dialog = ownerPage.getByRole('dialog', { name: 'Crear esquema', exact: true });
      await dialog.getByLabel('Vigente desde (obligatorio)', { exact: true }).fill(firstDate);
      await expect(dialog.getByLabel('Vigente hasta', { exact: true })).toHaveValue('');
      await fillDays(dialog, firstAmounts, true);
      let pending = ownerPage.waitForResponse(response => response.url().endsWith(`/api/v1/lineas/${lineA.id}/esquemas-cuota`) && response.request().method() === 'POST');
      await dialog.getByRole('button', { name: 'Guardar esquema', exact: true }).click();
      let response = await pending;
      expect(response.status(), 'Creación UI de esquema con domingo cero').toBe(201);
      previous = await response.json() as Scheme;
      expect(previous.lineaId).toBe(lineA.id);
      expect(previous.vigenteDesde).toBe(firstDate);
      expect(previous.vigenteHasta).toBeNull();
      expect(orderedDays(previous)).toEqual(weekly(firstAmounts));
      const firstRequest = response.request().postDataJSON() as Record<string, unknown>;
      expect(firstRequest.reemplazaId == null && firstRequest.versionReemplazada == null).toBe(true);
      await expect(dialog).not.toBeVisible();
      await ownerPage.getByRole('button', { name: `Reemplazar esquema desde ${firstDate}`, exact: true }).click();
      dialog = ownerPage.getByRole('dialog', { name: 'Reemplazar esquema', exact: true });
      await dialog.getByLabel('Vigente desde (obligatorio)', { exact: true }).fill(replacementDate);
      await fillDays(dialog, replacementAmounts, false);
      pending = ownerPage.waitForResponse(value => value.url().endsWith(`/api/v1/lineas/${lineA.id}/esquemas-cuota`) && value.request().method() === 'POST');
      await dialog.getByRole('button', { name: 'Confirmar reemplazo', exact: true }).click();
      response = await pending;
      expect(response.status(), 'Reemplazo UI de esquema').toBe(201);
      expect(response.request().postDataJSON()).toMatchObject({ reemplazaId: previous.id, versionReemplazada: previous.version, vigenteDesde: replacementDate, dias: weekly(replacementAmounts) });
      replacement = await response.json() as Scheme;
      expect(replacement.id === previous.id).toBe(false);
      expect(orderedDays(replacement)).toEqual(weekly(replacementAmounts));
      await expect(dialog).not.toBeVisible();
      const schemes = await get<Scheme[]>(ownerActorA, `/lineas/${lineA.id}/esquemas-cuota`);
      expect(schemes.map(value => value.id)).toEqual([replacement.id, previous.id]);
      const closed = schemes.find(value => value.id === previous.id);
      expect(closed?.vigenteDesde).toBe(firstDate);
      expect(closed?.vigenteHasta).toBe(plusDays(replacementDate, -1));
      expect(closed?.version).toBe(previous.version + 1);
      expect(closed && orderedDays(closed)).toEqual(weekly(firstAmounts));
      expect(schemes[0]?.vigenteDesde).toBe(replacementDate);
      expect(schemes[0]?.vigenteHasta).toBeNull();
      expect((await get<Scheme[]>(ownerActorB, `/lineas/${lineB.id}/esquemas-cuota`)).map(value => value.id)).toEqual([foreignScheme.id]);
      for (const [width, height] of [[320, 800], [390, 844], [1366, 768]] as const) {
        await ownerPage.setViewportSize({ width, height });
        await expect(ownerPage.getByRole('heading', { name: 'Esquemas de cuotas', exact: true })).toBeVisible();
        expect(await ownerPage.evaluate(() => document.documentElement.scrollWidth <= innerWidth), `Esquemas sin overflow ${width}px`).toBe(true);
        await ownerPage.screenshot({ path: testInfo.outputPath(`catalogos-esquemas-${width}.png`), fullPage: true });
      }
    });

    await test.step('Permisos negativos backend con CSRF válido y aislamiento de esquemas', async () => {
      const next = { vigenteDesde: plusDays(today, 12), vigenteHasta: null, dias: weekly(firstAmounts) };
      await deniedGet(ownerActorA, `/lineas/${lineB.id}/esquemas-cuota`, 404);
      await deniedGet(ownerActorB, `/lineas/${lineA.id}/esquemas-cuota`, 404);
      await deniedGet(pilotActor, `/lineas/${lineB.id}/esquemas-cuota`, 404);
      expect((await get<Scheme[]>(pilotActor, `/lineas/${lineA.id}/esquemas-cuota`)).map(value => value.id)).toEqual([replacement.id, previous.id]);
      await command(pilotActor, 'POST', `/lineas/${lineA.id}/esquemas-cuota`, next, 403);
      await command(ownerActorA, 'POST', `/lineas/${lineB.id}/esquemas-cuota`, next, 404);
      await command(ownerActorA, 'POST', `/lineas/${lineA.id}/esquemas-cuota`, { ...next, reemplazaId: foreignScheme.id, versionReemplazada: foreignScheme.version }, 404);
      const reasonWrite = { nombre: `QA denegado ${suffix}`, exonera: false, cuentaDiaTrabajado: false };
      await command(ownerActorA, 'POST', '/motivos-no-entrega', reasonWrite, 403);
      await command(ownerActorA, 'PUT', `/motivos-no-entrega/${reason.id}`, { ...reasonWrite, version: reason.version }, 403);
      await command(ownerActorA, 'PATCH', `/motivos-no-entrega/${reason.id}/activo`, { activo: false, version: reason.version }, 403);
      await deniedGet(pilotActor, '/motivos-no-entrega', 403);
      expect((await get<Scheme[]>(ownerActorA, `/lineas/${lineA.id}/esquemas-cuota`)).map(value => value.id)).toEqual([replacement.id, previous.id]);
    });

    await test.step('Lectura UI de propietario y piloto sin acciones prohibidas', async () => {
      await ownerPage.goto('/motivos-cuota');
      await expect(ownerPage.getByRole('heading', { name: 'Motivos de cuota', exact: true })).toBeVisible();
      await ownerPage.getByRole('searchbox', { name: 'Buscar motivos', exact: true }).fill(reasonName);
      await ownerPage.getByRole('button', { name: 'Buscar', exact: true }).click();
      await expect(ownerPage.getByRole('region', { name: reasonName, exact: true })).toBeVisible();
      await expect(ownerPage.getByRole('button', { name: 'Crear motivo', exact: true })).toHaveCount(0);
      await expect(ownerPage.getByRole('button', { name: /^(Editar|Activar|Desactivar) / })).toHaveCount(0);
      await ownerPage.setViewportSize({ width: 390, height: 844 });
      expect(await ownerPage.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      await ownerPage.screenshot({ path: testInfo.outputPath('catalogos-motivos-propietario-390.png'), fullPage: true });
      const pilotPage = await rolePage(pilotAccount);
      await pilotPage.goto(`/lineas/${lineA.id}/esquemas`);
      await expect(pilotPage.getByRole('heading', { name: 'Esquemas de cuotas', exact: true })).toBeVisible();
      await expect(pilotPage.getByText('Q60.00', { exact: true }).first()).toBeVisible();
      await expect(pilotPage.getByText('Q0.00', { exact: true })).toHaveCount(2);
      await expect(pilotPage.getByRole('button', { name: 'Crear esquema', exact: true })).toHaveCount(0);
      await expect(pilotPage.getByRole('button', { name: /^Reemplazar esquema desde / })).toHaveCount(0);
      await expect(pilotPage.locator('form')).toHaveCount(0);
      await pilotPage.setViewportSize({ width: 320, height: 800 });
      expect(await pilotPage.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      await pilotPage.screenshot({ path: testInfo.outputPath('catalogos-esquemas-piloto-320.png'), fullPage: true });
      await pilotPage.goto('/motivos-cuota');
      await expect(pilotPage.getByRole('heading', { name: 'Mi unidad', exact: true })).toBeVisible();
      await expect(pilotPage.getByRole('heading', { name: 'Motivos de cuota', exact: true })).toHaveCount(0);
    });
    expect(javascriptErrors, 'Errores JavaScript no controlados').toEqual([]);
  } finally {
    await Promise.all(browserContexts.map(context => context.close()));
    await Promise.all(contexts.map(context => context.dispose()));
  }
});
