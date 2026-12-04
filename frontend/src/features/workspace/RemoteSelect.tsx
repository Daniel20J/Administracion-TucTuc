import { useState, type Ref } from 'react';
import { useId } from 'react';
import { Button } from '../../components/Button';
import { usePage } from '../../hooks/usePage';
import type { Entity } from '../../types/domain';

export function entityLabel(item: Entity): string {
  if ('username' in item) return `${item.username} · ${item.email}`;
  if ('numero' in item) return `Línea ${item.numero}`;
  if ('placa' in item) return `${item.placa} · ${item.marca} ${item.modelo}`;
  return item.nombre;
}

export function RemoteSelect({ label, path, params = '', value, onChange, onBlur, inputRef, name, error }: {
  label: string; path: string; params?: string; value: string; onChange: (value: string) => void; onBlur?: () => void;
  inputRef?: Ref<HTMLSelectElement>; name?: string; error?: string;
}) {
  const id = useId();
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const { data, loading, error: fetchError, reload } = usePage<Entity>(path, q, page, params);
  return <div className="p1-lookup"><label htmlFor={id}>{label} (obligatorio)</label>
    <input aria-label={`Buscar en ${label}`} value={q} placeholder="Buscar por nombre o identificación" onChange={event => { setQ(event.target.value); setPage(0); }} />
    <select id={id} name={name} ref={inputRef} value={value} onBlur={onBlur} required aria-invalid={Boolean(error)} aria-describedby={error ? `${id}-error` : undefined} onChange={event => onChange(event.target.value)}>
      <option value="">{loading ? 'Cargando opciones…' : 'Seleccionar…'}</option>
      {value && !data?.items.some(item => item.id === value) ? <option value={value}>Selección guardada</option> : null}
      {data?.items.map(item => <option key={item.id} value={item.id}>{entityLabel(item)}</option>)}
    </select>
    {error ? <p className="tt-field__error" id={`${id}-error`}>{error}</p> : null}
    {fetchError ? <div role="alert"><p>{fetchError}</p><Button type="button" variant="secondary" onClick={reload}>Reintentar opciones</Button></div> : null}
    {data && data.totalPages > 1 ? <div className="p1-lookup__pages"><Button type="button" variant="secondary" disabled={page === 0 || loading} onClick={() => setPage(value => value - 1)}>Opciones anteriores</Button>
      <span>Página {page + 1} de {data.totalPages}</span><Button type="button" variant="secondary" disabled={page + 1 >= data.totalPages || loading} onClick={() => setPage(value => value + 1)}>Más opciones</Button></div> : null}
    {data?.totalElements === 0 ? <p className="tt-muted">No hay opciones que coincidan. Registra primero el recurso correspondiente.</p> : null}
  </div>;
}
