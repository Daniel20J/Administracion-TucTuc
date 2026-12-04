import { randomBytes } from 'node:crypto';
import { isAbsolute, resolve } from 'node:path';
import { lstatSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { test, expect, request as apiRequest } from '@playwright/test';
import type { APIRequestContext, APIResponse, Locator, Page, Response } from '@playwright/test';
import { v7 as uuidv7 } from 'uuid';
import type { Line, Owner, Pilot, User, Vehicle } from '../src/types/domain';
import type { FleetQuotaLine, Payment, PaymentPreview, Quota, QuotaApplication, QuotaCalendarResponse } from '../src/features/cuotas/financialTypes';

const QA_ORIGIN = 'http://127.0.0.1:8099';
const toolsDirectory = resolve(process.cwd(), '../.tools');
const expectedClock = resolve(toolsDirectory, 'phase2-qa-clock.txt');
interface Credentials { username: string; email: string; password: string }
interface Actor { context: APIRequestContext; token: string }
interface Items<T> { items: T[]; totalElements: number }
interface Reason { id: string; nombre: string; exonera: boolean; cuentaDiaTrabajado: boolean }

function guatemalaDate(instant: Date) {
  const parts = new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Guatemala', year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts(instant);
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find(value => value.type === type)?.value;
  return `${part('year')}-${part('month')}-${part('day')}`;
}
function plusDays(date: string, days: number) {
  const value = new Date(`${date}T12:00:00Z`);
  value.setUTCDate(value.getUTCDate() + days);
  return value.toISOString().slice(0, 10);
}

/** Validate every environment guard before credentials are read or the clock is written. */
function controlledHarness(baseURL: string | undefined) {
  if (baseURL !== QA_ORIGIN || process.env.E2E_BASE_URL !== QA_ORIGIN || process.env.E2E_CONTROLLED_CLOCK !== 'true') {
    throw new Error('El E2E financiero exige QA8099 y E2E_CONTROLLED_CLOCK=true; no se ejecutará con un reloj de producción.');
  }
  let marker: unknown;
  try { marker = JSON.parse(readFileSync(resolve(toolsDirectory, 'phase2-clock-harness.json'), 'utf8')); }
  catch { throw new Error('Falta el marcador válido del harness financiero TEST_ONLY.'); }
  if (!marker || typeof marker !== 'object') throw new Error('El marcador del harness financiero no es válido.');
  const value = marker as Record<string, unknown>;
  if (value.mode !== 'TEST_ONLY' || value.databaseProject !== 'tuctuc-phase1-qa' || value.baseURL !== QA_ORIGIN
    || typeof value.clockFile !== 'string' || !isAbsolute(value.clockFile) || resolve(value.clockFile) !== expectedClock) {
    throw new Error('El marcador no corresponde al proyecto QA, origen y archivo de reloj autorizados.');
  }
  const directory = lstatSync(toolsDirectory);
  const file = lstatSync(expectedClock);
  if (!directory.isDirectory() || directory.isSymbolicLink() || !file.isFile() || file.isSymbolicLink()) {
    throw new Error('El reloj QA debe ser un archivo regular dentro del directorio local autorizado.');
  }
  const initialText = readFileSync(expectedClock, 'utf8').trim();
  const initial = Date.parse(initialText);
  if (!/^\d{4}-\d{2}-\d{2}T/.test(initialText) || !Number.isFinite(initial)) throw new Error('El reloj QA inicial debe contener un instante ISO válido.');
  const dayZero = guatemalaDate(new Date(initial));
  return {
    dayZero,
    advance(date: string) {
      // Revalidate marker and file properties immediately before each mutation.
      controlledHarness(baseURL);
      if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || date < dayZero || date > plusDays(dayZero, 4)) {
        throw new Error('El avance QA está limitado a cuatro fechas de negocio desde D0.');
      }
      const next = `${date}T06:06:00.000Z`; // Guatemala 00:06, after the agreed 00:05 cutoff.
      const current = Date.parse(readFileSync(expectedClock, 'utf8').trim());
      if (!Number.isFinite(current) || Date.parse(next) < current) throw new Error('El reloj de pruebas no puede retroceder.');
      const temporary = `${expectedClock}.${randomBytes(8).toString('hex')}.tmp`;
      writeFileSync(temporary, `${next}\n`, { encoding: 'utf8', flag: 'wx' });
      renameSync(temporary, expectedClock);
      if (readFileSync(expectedClock, 'utf8').trim() !== next) throw new Error('No se confirmó la escritura atómica del reloj QA.');
    },
  };
}

function qaCredentials(): Credentials {
  let value: unknown;
  try { value = JSON.parse(readFileSync(resolve(toolsDirectory, 'phase1-qa-credentials.json'), 'utf8')); }
  catch { throw new Error('Faltan credenciales exclusivas QA válidas; no se utilizará la cuenta personal.'); }
  if (!value || typeof value !== 'object' || !['username', 'email', 'password'].every(key =>
    key in value && typeof (value as Record<string, unknown>)[key] === 'string' && Boolean((value as Record<string, unknown>)[key]))) {
    throw new Error('El archivo QA requiere username, email y password no vacíos.');
  }
  return value as Credentials;
}

async function csrf(context: APIRequestContext) {
  const response = await context.get('/api/v1/auth/csrf');
  expect(response.status(), 'CSRF del entorno financiero QA').toBe(200);
  const body = await response.json() as { token: string; headerName: string };
  expect(body.headerName).toBe('X-XSRF-TOKEN');
  expect(typeof body.token === 'string' && body.token.length > 0).toBe(true);
  return { [body.headerName]: body.token };
}
async function authenticate(context: APIRequestContext, account: Pick<Credentials, 'username' | 'password'>): Promise<Actor> {
  const response = await context.post('/api/v1/auth/login', { headers: await csrf(context), data: { identificador: account.username, password: account.password } });
  expect(response.status(), 'Login financiero exclusivo QA').toBe(200);
  const body = await response.json() as { accessToken: string };
  expect(typeof body.accessToken === 'string' && body.accessToken.length > 0).toBe(true);
  return { context, token: body.accessToken };
}
async function get<T>(actor: Actor, path: string): Promise<T> {
  const response = await actor.context.get(`/api/v1${path}`, { headers: { Authorization: `Bearer ${actor.token}` } });
  expect(response.status(), `GET ${path}`).toBe(200);
  return await response.json() as T;
}
async function denied(actor: Actor, path: string, status: number) {
  const response = await actor.context.get(`/api/v1${path}`, { headers: { Authorization: `Bearer ${actor.token}` } });
  expect(response.status(), `Permiso GET ${path}`).toBe(status);
}
async function command(actor: Actor, method: 'POST' | 'PATCH', path: string, data: Record<string, unknown>, status = 200): Promise<APIResponse> {
  const response = await actor.context.fetch(`/api/v1${path}`, { method, data,
    headers: { ...await csrf(actor.context), Authorization: `Bearer ${actor.token}`, 'Idempotency-Key': uuidv7() } });
  expect(response.status(), `${method} ${path}`).toBe(status);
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
  expect((await pending).status(), 'Login financiero desde UI').toBe(200);
  await expect(page.getByRole('heading', { name: /^(Panel de flota|Mi unidad)$/ })).toBeVisible();
}
async function submit(page: Page, dialog: Locator, button: string, path: string, expected: number): Promise<Response> {
  const pending = page.waitForResponse(response => new URL(response.url()).pathname === `/api/v1${path}` && response.request().method() === 'POST');
  await dialog.getByRole('button', { name: button, exact: true }).click();
  const response = await pending;
  expect(response.status(), `UI POST ${path}`).toBe(expected);
  return response;
}
async function selectRemote(dialog: Locator, label: string, id: string, search: string) {
  await dialog.getByRole('searchbox', { name: `Buscar ${label.toLowerCase()}`, exact: true }).fill(search);
  const select = dialog.getByRole('combobox', { name: `${label} (obligatorio)`, exact: true });
  await expect(select.locator(`option[value="${id}"]`)).toHaveCount(1);
  await select.selectOption(id);
}
function sumMoney(values: readonly string[]) {
  const minor = values.reduce((sum, amount) => {
    if (!/^\d+\.\d{2}$/.test(amount)) throw new Error('La API financiera debe devolver cadenas decimales exactas con dos posiciones.');
    const [whole = '', fraction = ''] = amount.split('.');
    return sum + BigInt(whole) * 100n + BigInt(fraction);
  }, 0n);
  return `${minor / 100n}.${String(minor % 100n).padStart(2, '0')}`;
}
function dateButton(page: Page, date: string) {
  const label = new Intl.DateTimeFormat('es-GT', { dateStyle: 'full', timeZone: 'UTC' }).format(new Date(`${date}T12:00:00Z`));
  return page.getByRole('button', { name: new RegExp(`^${label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}\\.`) });
}

test('Fase 2 financiera real con reloj QA: 330−250, anticipo explícito, reversión y cuota parcial', async ({ page, browser, baseURL }, testInfo) => {
  test.setTimeout(300_000);
  page.setDefaultTimeout(30_000);
  // Paths/status only: never log bodies, headers, credentials or query strings.
  page.on('response', response => {
    const path = new URL(response.url()).pathname;
    if (path.startsWith('/api/v1/')) console.info(`[QA financiero] ${response.request().method()} ${path} ${response.status()}`);
  });
  const harness = controlledHarness(baseURL);
  const credentials = qaCredentials();
  const contexts: APIRequestContext[] = [];
  const browsers: Awaited<ReturnType<typeof browser.newContext>>[] = [];
  const javascriptErrors: string[] = [];
  page.on('pageerror', error => javascriptErrors.push(error.name));
  const suffix = randomBytes(4).toString('hex');
  const prefix = `qafin_${suffix}`;
  const day1 = plusDays(harness.dayZero, 1), day2 = plusDays(harness.dayZero, 2), day3 = plusDays(harness.dayZero, 3), day4 = plusDays(harness.dayZero, 4);
  const quotaIds = new Map<string, string>();
  async function actor(account: Pick<Credentials, 'username' | 'password'>) {
    const context = await apiRequest.newContext({ baseURL: QA_ORIGIN });
    contexts.push(context);
    return authenticate(context, account);
  }
  async function account(admin: Actor, rol: 'PROPIETARIO' | 'PILOTO', label: string) {
    const username = `${prefix}_${label}`, password = `Qa!${randomBytes(24).toString('base64url')}`;
    const user = await create<User>(admin, '/usuarios', { username, email: `${username}@example.invalid`, password, rol });
    return { username, password, user };
  }
  try {
    let admin = await actor(credentials);
    const ownerAccount = await account(admin, 'PROPIETARIO', 'owner_a');
    const otherAccount = await account(admin, 'PROPIETARIO', 'owner_b');
    const pilotAccount = await account(admin, 'PILOTO', 'pilot_a');
    const owner = await create<Owner>(admin, '/propietarios', { usuarioId: ownerAccount.user.id, nombre: `QA fin propietario A ${suffix}`, telefono: '55503001' });
    const otherOwner = await create<Owner>(admin, '/propietarios', { usuarioId: otherAccount.user.id, nombre: `QA fin propietario B ${suffix}`, telefono: '55503002' });
    const line = await create<Line>(admin, '/lineas', { numero: `QAF-${suffix}-A`, propietarioId: owner.id, observacion: 'QA financiera aislada' });
    const otherLine = await create<Line>(admin, '/lineas', { numero: `QAF-${suffix}-B`, propietarioId: otherOwner.id, observacion: 'QA ámbito distinto' });
    const pilot = await create<Pilot>(admin, '/pilotos', { usuarioId: pilotAccount.user.id, nombre: `QA fin piloto ${suffix}`, telefono: '55503003', licencia: `QAF-${suffix}`, fechaIngreso: '2020-01-01' });
    const vehicle = await create<Vehicle>(admin, '/tuc-tucs', { placa: `QF${suffix}`, marca: 'Bajaj', modelo: 'RE', anio: 2025, color: 'Rojo', propietarioId: owner.id });
    await command(admin, 'POST', `/pilotos/${pilot.id}/asignar`, { lineaId: line.id, motivo: 'QA asignación antes del primer corte', version: pilot.version });
    await command(admin, 'POST', `/lineas/${line.id}/asignar-tuc-tuc`, { tucTucId: vehicle.id, motivo: 'QA vehículo antes del primer corte', version: (await get<Line>(admin, `/lineas/${line.id}`)).version });
    await create(admin, `/lineas/${line.id}/esquemas-cuota`, { vigenteDesde: day1, vigenteHasta: null, dias: Array.from({ length: 7 }, (_, index) => ({ diaSemana: index + 1, monto: '110.00' })) });
    const exemptReason = await create<Reason>(admin, '/motivos-no-entrega', { nombre: `QA exonera ${suffix}`, exonera: true, cuentaDiaTrabajado: true });
    const noteReason = await create<Reason>(admin, '/motivos-no-entrega', { nombre: `QA anota ${suffix}`, exonera: false, cuentaDiaTrabajado: false });
    expect((await get<QuotaCalendarResponse>(admin, `/cuotas/calendario?lineaId=${line.id}`)).fechaActual).toBe(harness.dayZero);

    await test.step('D3: generación real tras el corte y tres obligaciones de 110', async () => {
      harness.advance(day3);
      admin = await actor(credentials);
      await command(admin, 'POST', '/cuotas/generar', { hasta: day3 }, 201);
      for (const date of [day1, day2, day3]) {
        const calendar = await get<QuotaCalendarResponse>(admin, `/cuotas/calendario?lineaId=${line.id}&mes=${date.slice(0, 7)}`);
        expect(calendar.fechaActual).toBe(day3);
        const day = calendar.dias.find(value => value.fecha === date);
        expect(day).toMatchObject({ montoEsperado: '110.00', montoExigible: '110.00', montoExonerado: '0.00', montoPagado: '0.00', saldo: '110.00', estado: 'PENDIENTE' });
        if (!day?.cuotaId) throw new Error('El generador real no devolvió la obligación de la fecha esperada.');
        quotaIds.set(date, day.cuotaId);
      }
    });
    let ownerActor = await actor(ownerAccount);
    async function quota(date: string) {
      const id = quotaIds.get(date);
      if (!id) throw new Error('Falta el identificador de una cuota generada realmente.');
      return get<Quota>(ownerActor, `/cuotas/${id}`);
    }
    async function quotas() { return Promise.all([day1, day2, day3, day4].map(date => quota(date))); }
    async function openQuota(date: string) {
      await page.goto(`/cuotas?lineaId=${line.id}&mes=${date.slice(0, 7)}`);
      await dateButton(page, date).click();
      const detail = page.getByRole('region', { name: `Cuota del ${date}`, exact: true });
      await expect(detail).toBeVisible();
      return detail;
    }
    async function pay(amount: string, date: string, applied: string, available: string, selectedDate?: string) {
      const before = await get<Items<Payment>>(ownerActor, `/cuotas/pagos?lineaId=${line.id}&size=100`);
      await page.getByRole('button', { name: 'Registrar pago', exact: true }).click();
      const dialog = page.getByRole('dialog', { name: 'Registrar pago', exact: true });
      await selectRemote(dialog, 'Piloto responsable', pilot.id, pilot.nombre);
      await expect(dialog.getByLabel('Fecha del pago (obligatorio)', { exact: true })).toHaveValue(date);
      await dialog.getByLabel('Monto recibido (GTQ) (obligatorio)', { exact: true }).fill(amount);
      await dialog.getByRole('combobox', { name: /^Método de pago \(obligatorio\)/ }).selectOption('EFECTIVO');
      if (selectedDate) {
        await dialog.getByRole('combobox', { name: /^Aplicación del pago/ }).selectOption('SELECCION');
        await dialog.getByRole('checkbox', { name: new RegExp(`^${selectedDate} · Saldo `) }).check();
      }
      const previewResponse = await submit(page, dialog, 'Simular pago', '/cuotas/pagos/simular', 200);
      const preview = await previewResponse.json() as PaymentPreview;
      expect(preview).toMatchObject({ montoRecibido: amount, montoAplicado: applied, montoSinAplicar: available });
      if (selectedDate) expect(preview.aplicaciones.map(value => value.cuotaId)).toEqual([quotaIds.get(selectedDate)]);
      expect((await get<Items<Payment>>(ownerActor, `/cuotas/pagos?lineaId=${line.id}&size=100`)).totalElements).toBe(before.totalElements);
      await expect(dialog.getByRole('region', { name: 'Vista previa del pago', exact: true })).toBeVisible();
      const response = await submit(page, dialog, 'Confirmar pago', '/cuotas/pagos', 201);
      if (selectedDate) expect(response.request().postDataJSON()).toMatchObject({ modoAplicacion: 'SELECCION', cuotasSeleccionadas: [quotaIds.get(selectedDate)] });
      const payment = await response.json() as Payment;
      expect(payment).toMatchObject({ montoRecibido: amount, montoAplicado: applied, montoSinAplicar: available, estado: 'CONFIRMADO', lineaId: line.id, pilotoId: pilot.id });
      await expect(dialog).not.toBeVisible();
      expect((await get<Items<Payment>>(ownerActor, `/cuotas/pagos?lineaId=${line.id}&size=100`)).totalElements).toBe(before.totalElements + 1);
      return payment;
    }
    await browserLogin(page, ownerAccount);
    let payment250!: Payment, payment100!: Payment;
    await test.step('UI: mes omitido usa D3 servidor, simulación y pago 250 dejan saldo 80', async () => {
      const pending = page.waitForResponse(response => {
        const url = new URL(response.url());
        return url.pathname === '/api/v1/cuotas/calendario' && url.searchParams.get('lineaId') === line.id && !url.searchParams.has('mes');
      });
      await page.goto(`/cuotas?lineaId=${line.id}`);
      const response = await pending;
      expect(response.status()).toBe(200);
      expect(await response.json()).toMatchObject({ fechaActual: day3, mes: day3.slice(0, 7) });
      payment250 = await pay('250.00', day3, '250.00', '0.00');
      expect(payment250.aplicaciones.map(value => ({ fecha: value.fecha, monto: value.monto, origen: value.origen })).sort((a, b) => a.fecha.localeCompare(b.fecha))).toEqual([
        { fecha: day1, monto: '110.00', origen: 'PAGO' }, { fecha: day2, monto: '110.00', origen: 'PAGO' }, { fecha: day3, monto: '30.00', origen: 'PAGO' },
      ]);
      expect(await quota(day1)).toMatchObject({ estado: 'ENTREGADA', montoPagado: '110.00', saldo: '0.00' });
      expect(await quota(day2)).toMatchObject({ estado: 'ENTREGADA', montoPagado: '110.00', saldo: '0.00' });
      expect(await quota(day3)).toMatchObject({ estado: 'PARCIAL', montoPagado: '30.00', saldo: '80.00' });
      payment100 = await pay('100.00', day3, '80.00', '20.00');
    });
    await test.step('D4: anticipo de 20 no se aplica automáticamente; UI lo aplica sin nuevo efectivo', async () => {
      harness.advance(day4);
      admin = await actor(credentials);
      ownerActor = await actor(ownerAccount);
      await command(admin, 'POST', '/cuotas/generar', { hasta: day4 }, 201);
      const calendar = await get<QuotaCalendarResponse>(ownerActor, `/cuotas/calendario?lineaId=${line.id}`);
      expect(calendar.fechaActual).toBe(day4);
      const day = calendar.dias.find(value => value.fecha === day4);
      expect(day).toMatchObject({ estado: 'PENDIENTE', montoEsperado: '110.00', montoPagado: '0.00', saldo: '110.00' });
      if (!day?.cuotaId) throw new Error('Falta la cuota D4 generada.');
      quotaIds.set(day4, day.cuotaId);
      expect((await get<Payment>(ownerActor, `/cuotas/pagos/${payment100.id}`)).montoSinAplicar).toBe('20.00');
      await page.goto(`/cuotas/pagos?lineaId=${line.id}`);
      const card = page.getByRole('region', { name: /^Pago de Q100\.00 · / });
      await card.getByRole('button', { name: 'Aplicar anticipo', exact: true }).click();
      const dialog = page.getByRole('dialog', { name: 'Aplicar anticipo', exact: true });
      await dialog.getByLabel('Monto de anticipo a aplicar (GTQ) (obligatorio)', { exact: true }).fill('20.00');
      await dialog.getByRole('combobox', { name: /^Aplicación del anticipo/ }).selectOption('SELECCION');
      await dialog.getByRole('checkbox', { name: new RegExp(`^${day4} · Saldo `) }).check();
      const response = await submit(page, dialog, 'Confirmar aplicación de anticipo', `/cuotas/pagos/${payment100.id}/aplicar-anticipo`, 200);
      payment100 = await response.json() as Payment;
      expect(payment100).toMatchObject({ montoRecibido: '100.00', montoAplicado: '100.00', montoSinAplicar: '0.00' });
      expect(payment100.aplicaciones.filter(value => value.origen === 'ANTICIPO').map(value => ({ cuotaId: value.cuotaId, monto: value.monto }))).toEqual([{ cuotaId: day.cuotaId, monto: '20.00' }]);
      await expect(dialog).not.toBeVisible();
      expect((await get<Items<Payment>>(ownerActor, `/cuotas/pagos?lineaId=${line.id}&size=100`)).totalElements).toBe(2);
      expect(await quota(day4)).toMatchObject({ estado: 'PARCIAL', montoPagado: '20.00', saldo: '90.00' });
    });
    await test.step('UI revierte los 250 completos, conserva aplicaciones y reabre sólo su deuda', async () => {
      const historical = payment250.aplicaciones;
      await page.goto(`/cuotas/pagos?lineaId=${line.id}`);
      await page.getByRole('region', { name: /^Pago de Q250\.00 · / }).getByRole('button', { name: 'Revertir pago', exact: true }).click();
      const dialog = page.getByRole('dialog', { name: 'Revertir pago', exact: true });
      const reason = 'QA corrección explícita de registro original 250';
      await dialog.getByLabel('Motivo de reversión (obligatorio)', { exact: true }).fill(reason);
      await dialog.getByRole('checkbox', { name: 'Confirmo la reversión completa del pago', exact: true }).check();
      const response = await submit(page, dialog, 'Revertir pago completo', `/cuotas/pagos/${payment250.id}/revertir`, 200);
      payment250 = await response.json() as Payment;
      expect(payment250).toMatchObject({ estado: 'REVERTIDO', montoRecibido: '250.00', montoAplicado: '0.00', montoSinAplicar: '0.00', reversion: { motivo: reason } });
      expect(payment250.aplicaciones).toEqual(historical);
      await expect(dialog).not.toBeVisible();
      expect(await quota(day1)).toMatchObject({ estado: 'PENDIENTE', montoPagado: '0.00', saldo: '110.00', fechaCubierta: null });
      expect(await quota(day2)).toMatchObject({ estado: 'PENDIENTE', montoPagado: '0.00', saldo: '110.00' });
      expect(await quota(day3)).toMatchObject({ estado: 'PARCIAL', montoPagado: '80.00', saldo: '30.00' });
      expect(await quota(day4)).toMatchObject({ estado: 'PARCIAL', montoPagado: '20.00', saldo: '90.00' });
    });
    await test.step('UI ajusta D1 a exigible 50, selección paga sólo D1 y exonera D2', async () => {
      const detail = await openQuota(day1);
      await detail.getByRole('button', { name: 'Ajustar monto exigible', exact: true }).click();
      let dialog = page.getByRole('dialog', { name: 'Ajustar cuota', exact: true });
      await dialog.getByLabel('Nuevo monto exigible (GTQ) (obligatorio)', { exact: true }).fill('50.00');
      await selectRemote(dialog, 'Motivo de exoneración', exemptReason.id, exemptReason.nombre);
      let response = await submit(page, dialog, 'Confirmar ajuste', `/cuotas/${quotaIds.get(day1)}/ajustar-monto`, 200);
      expect(await response.json()).toMatchObject({ montoEsperado: '110.00', montoExigible: '50.00', montoExonerado: '60.00', montoPagado: '0.00', saldo: '50.00', estado: 'PENDIENTE' });
      await expect(dialog).not.toBeVisible();
      await pay('50.00', day4, '50.00', '0.00', day1);
      expect(await quota(day1)).toMatchObject({ montoEsperado: '110.00', montoExigible: '50.00', montoExonerado: '60.00', montoPagado: '50.00', saldo: '0.00', estado: 'ENTREGADA', fechaCubierta: day4 });
      expect(await quota(day2)).toMatchObject({ montoExigible: '110.00', montoPagado: '0.00', saldo: '110.00' });
      await page.getByRole('button', { name: 'Exonerar cuotas', exact: true }).click();
      dialog = page.getByRole('dialog', { name: 'Exonerar cuotas', exact: true });
      await dialog.getByLabel('Desde (obligatorio)', { exact: true }).fill(day2);
      await dialog.getByLabel('Hasta (obligatorio)', { exact: true }).fill(day2);
      await selectRemote(dialog, 'Motivo de exoneración', exemptReason.id, exemptReason.nombre);
      response = await submit(page, dialog, 'Confirmar exoneración', '/cuotas/exonerar', 201);
      expect((await response.json() as { cuotas: Quota[] }).cuotas).toHaveLength(1);
      await expect(dialog).not.toBeVisible();
      expect(await quota(day2)).toMatchObject({ montoEsperado: '110.00', montoExigible: '0.00', montoExonerado: '110.00', montoPagado: '0.00', saldo: '0.00', estado: 'EXONERADA', fechaCubierta: null });
    });
    await test.step('UI rechaza lote que incluye cuota pagada con 422 y sin mutación parcial', async () => {
      const before = await quotas();
      await page.getByRole('button', { name: 'Exonerar cuotas', exact: true }).click();
      const dialog = page.getByRole('dialog', { name: 'Exonerar cuotas', exact: true });
      await dialog.getByLabel('Desde (obligatorio)', { exact: true }).fill(day1);
      await dialog.getByLabel('Hasta (obligatorio)', { exact: true }).fill(day3);
      await selectRemote(dialog, 'Motivo de exoneración', exemptReason.id, exemptReason.nombre);
      const response = await submit(page, dialog, 'Confirmar exoneración', '/cuotas/exonerar', 422);
      expect((await response.json()).codigo).toBe('QUOTA_OPERATION_NOT_ALLOWED');
      await expect(dialog.getByRole('alert')).toContainText('Revierte explícitamente');
      expect(await quotas()).toEqual(before);
      await dialog.getByRole('button', { name: 'Cancelar', exact: true }).click();
    });
    await test.step('Anotación sin exoneración, saldos exactos e historial retenido', async () => {
      const before = await quota(day3);
      await command(ownerActor, 'PATCH', `/cuotas/${before.id}`, { motivoId: noteReason.id, observacion: 'QA anotación no altera saldo', version: before.version });
      expect(await quota(day3)).toMatchObject({ motivo: noteReason.nombre, montoEsperado: '110.00', montoExigible: '110.00', montoExonerado: '0.00', montoPagado: '80.00', saldo: '30.00' });
      const rows = await quotas();
      const totals = {
        original: sumMoney(rows.map(value => value.montoEsperado)), exigible: sumMoney(rows.map(value => value.montoExigible)),
        exonerado: sumMoney(rows.map(value => value.montoExonerado)), pagado: sumMoney(rows.map(value => value.montoPagado)), saldo: sumMoney(rows.map(value => value.saldo)),
      };
      expect(totals).toEqual({ original: '440.00', exigible: '270.00', exonerado: '170.00', pagado: '150.00', saldo: '120.00' });
      const payments = await get<Items<Payment>>(ownerActor, `/cuotas/pagos?lineaId=${line.id}&size=100`);
      expect(payments.totalElements).toBe(3);
      expect(sumMoney(payments.items.filter(value => value.estado === 'CONFIRMADO').map(value => value.montoRecibido))).toBe('150.00');
      expect(payments.items.filter(value => value.estado === 'REVERTIDO').map(value => value.montoRecibido)).toEqual(['250.00']);
      const apps = await get<Items<QuotaApplication>>(ownerActor, `/cuotas/${quotaIds.get(day1)}/aplicaciones?size=100`);
      expect(apps.items.filter(value => value.pagoId === payment250.id).map(value => ({ monto: value.monto, estadoPago: value.estadoPago }))).toEqual([{ monto: '110.00', estadoPago: 'REVERTIDO' }]);
      writeFileSync(testInfo.outputPath('finance-exact-totals.json'), JSON.stringify({ dates: { day1, day2, day3, day4 }, totals, quotas: rows, payments: payments.items }, null, 2));
    });
    await test.step('Permisos reales PILOTO/propietario ajeno y lectura responsive', async () => {
      const pilotActor = await actor(pilotAccount), otherActor = await actor(otherAccount);
      await command(pilotActor, 'POST', '/cuotas/pagos', { lineaId: line.id, pilotoId: pilot.id, fechaPago: day4, monto: '10.00', metodo: 'EFECTIVO', modoAplicacion: 'ANTIGUEDAD', cuotasSeleccionadas: [], observacion: 'QA prohibido' }, 403);
      await denied(otherActor, `/cuotas/${quotaIds.get(day1)}`, 404);
      await denied(otherActor, `/cuotas/pagos/${payment250.id}`, 404);
      await denied(pilotActor, `/cuotas/calendario?lineaId=${otherLine.id}`, 404);
      await denied(pilotActor, '/cuotas/flota', 403);
      expect((await get<Items<FleetQuotaLine>>(ownerActor, '/cuotas/flota?size=100')).items.map(value => value.lineaId)).toEqual([line.id]);
      const calendar = await get<QuotaCalendarResponse>(pilotActor, `/cuotas/calendario?lineaId=${line.id}`);
      expect(calendar.fechaActual).toBe(day4);
      expect(calendar.dias.filter(value => value.cuotaId).every(value => value.pilotoId === pilot.id)).toBe(true);
      await openQuota(day3);
      for (const [width, height] of [[320, 800], [390, 844], [1366, 768]] as const) {
        await page.setViewportSize({ width, height });
        expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), `Finanzas sin overflow ${width}px`).toBe(true);
        await page.screenshot({ path: testInfo.outputPath(`finance-cuotas-${width}.png`), fullPage: true });
      }
      await page.goto('/cuotas/flota');
      await expect(page.getByRole('heading', { name: 'Cuotas de la flota', exact: true })).toBeVisible();
      await expect(page.getByRole('region', { name: `Línea ${line.numero}`, exact: true })).toBeVisible();
      await expect(page.getByRole('region', { name: `Línea ${otherLine.numero}`, exact: true })).toHaveCount(0);
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      await page.screenshot({ path: testInfo.outputPath('finance-flota-1366.png'), fullPage: true });
      const context = await browser.newContext({ baseURL: QA_ORIGIN, viewport: { width: 320, height: 800 } });
      browsers.push(context);
      const pilotPage = await context.newPage();
      pilotPage.on('pageerror', error => javascriptErrors.push(error.name));
      await browserLogin(pilotPage, pilotAccount);
      await pilotPage.goto(`/cuotas?lineaId=${line.id}`);
      await expect(pilotPage.getByRole('button', { name: 'Registrar pago', exact: true })).toHaveCount(0);
      await expect(pilotPage.getByRole('button', { name: 'Exonerar cuotas', exact: true })).toHaveCount(0);
      await dateButton(pilotPage, day4).click();
      await expect(pilotPage.getByRole('region', { name: `Cuota del ${day4}`, exact: true })).toBeVisible();
      await expect(pilotPage.getByRole('button', { name: 'Ajustar monto exigible', exact: true })).toHaveCount(0);
      expect(await pilotPage.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      await pilotPage.screenshot({ path: testInfo.outputPath('finance-piloto-320.png'), fullPage: true });
    });
    expect(javascriptErrors, 'Excepciones JavaScript financieras').toEqual([]);
  } catch (failure) {
    await page.screenshot({ path: testInfo.outputPath('finance-failure.png'), fullPage: true }).catch(() => undefined);
    throw failure;
  } finally {
    await Promise.all(browsers.map(context => context.close()));
    await Promise.all(contexts.map(context => context.dispose()));
  }
});
