import { spawn } from 'node:child_process';
import process from 'node:process';

// One-shot setup. Credentials arrive through hidden stdin, never argv or a file.
const project = process.argv[2] ?? 'tuctuc-phase0';
const composeOptions = ['-p', project];
if (process.argv[3]) composeOptions.push('--env-file', process.argv[3]);
if (process.argv[4]) composeOptions.push('-f', 'docker-compose.yml', '-f', process.argv[4]);
if (!/^[a-z0-9][a-z0-9_-]{0,60}$/.test(project)) throw new Error('Nombre de proyecto inválido');
if (process.stdin.isTTY) process.stdin.setRawMode(true);
process.stdin.setEncoding('utf8');
process.stdin.resume();
process.stdout.write('Inicialización lista. Entrada de credenciales oculta.\n');
let buffer = '';
process.stdin.on('data', chunk => {
  if (chunk.includes('\u0003')) process.exit(130);
  buffer += chunk;
  if (!/[\r\n]/.test(buffer)) return;
  process.stdin.removeAllListeners('data');
  process.stdin.pause();
  if (process.stdin.isTTY) process.stdin.setRawMode(false);
  let credentials;
  try { credentials = JSON.parse(buffer.trim()); }
  catch { process.stderr.write('Entrada inválida.\n'); process.exit(1); }
  buffer = '';
  if (!credentials || typeof credentials.username !== 'string' || typeof credentials.email !== 'string'
      || typeof credentials.password !== 'string' || credentials.password.length < 12) {
    process.stderr.write('Se requieren usuario, correo y contraseña de al menos 12 caracteres.\n');
    process.exit(1);
  }
  const environment = { ...process.env,
    BOOTSTRAP_ADMIN_USERNAME: credentials.username,
    BOOTSTRAP_ADMIN_EMAIL: credentials.email,
    BOOTSTRAP_ADMIN_PASSWORD: credentials.password };
  const child = spawn('docker', ['compose', ...composeOptions, 'run', '--rm', '--no-deps', '-T',
    '-e', 'SPRING_PROFILES_ACTIVE=bootstrap', '-e', 'BOOTSTRAP_ADMIN_USERNAME',
    '-e', 'BOOTSTRAP_ADMIN_EMAIL', '-e', 'BOOTSTRAP_ADMIN_PASSWORD', 'backend'],
    { env: environment, stdio: ['ignore', 'pipe', 'pipe'], windowsHide: true });
  const redact = value => {
    for (const secret of [credentials.password, environment.AUTH_JWT_SECRET, environment.POSTGRES_PASSWORD]) {
      if (secret) value = value.split(secret).join('[OCULTO]');
    }
    return value;
  };
  let diagnostics = '';
  for (const stream of [child.stdout, child.stderr]) stream.on('data', data => {
    diagnostics = (diagnostics + data.toString('utf8')).slice(-12000);
  });
  child.on('error', () => { process.stderr.write('No fue posible iniciar Docker.\n'); process.exitCode = 1; });
  child.on('close', code => {
    if (code === 0) process.stdout.write('Administrador inicial configurado. No se han impreso credenciales.\n');
    else process.stderr.write(`La inicialización no se completó (código ${code}).\n${redact(diagnostics)}\n`);
    delete environment.BOOTSTRAP_ADMIN_PASSWORD;
    credentials.password = '';
    process.exitCode = code ?? 1;
  });
});
