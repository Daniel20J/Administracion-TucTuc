export type Role = 'ADMIN' | 'PROPIETARIO' | 'PILOTO';
export interface User { id: string; username: string; email: string; rol: Role; activo: boolean; version: number }
export interface AuthResponse { accessToken: string; tokenType: string; expiresIn: number; usuario: User }
export interface Page<T> { items: T[]; page: number; size: number; totalElements: number; totalPages: number }
export interface Owner { id: string; usuarioId: string; nombre: string; telefono: string | null; version: number }
export interface Pilot extends Owner { licencia: string; fechaIngreso: string; activo: boolean; lineaId: string | null }
export interface Vehicle { id: string; placa: string; marca: string; modelo: string; anio: number; color: string; propietarioId: string; activo: boolean; version: number; lineaId: string | null }
export type FleetState = 'OPERANDO' | 'VARADO' | 'SIN_PERMISO' | 'SIN_PILOTO' | 'SIN_VEHICULO' | 'INACTIVO';
export interface Line { id: string; numero: string; propietarioId: string; observacion: string | null; version: number; piloto: { id: string; nombre: string; usuarioId: string } | null; tucTuc: { id: string; placa: string; marca: string; modelo: string; activo: boolean } | null; estadoOperativo: FleetState; causasEstado: FleetState[] }
export interface AssignmentHistory { id: string; referenciaId: string; referencia: string; desde: string; hasta: string | null; motivo: string }
export interface StateHistory { id: string; estado: string; desde: string; hasta: string | null; motivo: string; causasEstado: string[] }
export interface LineHistory { asignacionesVehiculo: AssignmentHistory[]; asignacionesPiloto: AssignmentHistory[]; estados: StateHistory[] }
export type Entity = User | Owner | Pilot | Vehicle | Line;
export type Resource = 'usuarios' | 'propietarios' | 'pilotos' | 'tuc-tucs' | 'lineas';
