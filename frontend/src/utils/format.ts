export const dateLabel = (value: string | null) => value ? new Intl.DateTimeFormat('es-GT', {
  dateStyle: 'short', timeStyle: 'short', timeZone: 'America/Guatemala',
}).format(new Date(value)) : 'Vigente';

const labels: Record<string, string> = { OPERANDO: 'Operando', SIN_PILOTO: 'Sin piloto',
  SIN_VEHICULO: 'Sin vehículo', INACTIVO: 'Inactivo', VARADO: 'Varado', SIN_PERMISO: 'Sin permiso',
  ADMIN: 'Administrador', PROPIETARIO: 'Propietario', PILOTO: 'Piloto' };
export const stateLabel = (value: string) => labels[value] ?? value;
