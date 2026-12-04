import { useEffect, useId, useState, type Ref } from 'react';
import { z } from 'zod';
import { useAuth } from '../../../auth/AuthContext';
import { http, errorMessage } from '../../../api/http';
import type { Line, Page } from '../../../types/domain';
import { ErrorNotice, Pagination } from '../../workspace/Feedback';
import { quotaAmount, catalogMoney } from '../catalogSupport';
import type { Quota, QuotaSummary } from '../financialTypes';

export function queryUrl(path: string, params: Record<string, string | number | undefined>): string {
  const query = new URLSearchParams();
  for (const [name, value] of Object.entries(params)) if (value !== undefined && value !== '') query.set(name, String(value));
  return query.size ? `${path}?${query}` : path;
}

export function useFinancialResult<T>(url: string | null) {
  const { user } = useAuth();
  const identity = `${user?.id ?? ''}:${url ?? ''}`;
  const [result, setResult] = useState<{ identity: string; data: T } | null>(null);
  const [loading, setLoading] = useState(Boolean(url));
  const [error, setError] = useState('');
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setResult(null); setError(''); setLoading(Boolean(url));
    if (url) void http.get<T>(url, { signal: controller.signal }).then(response => {
      if (!controller.signal.aborted) setResult({ identity, data: response.data });
    }).catch((failure: unknown) => { if (!controller.signal.aborted) setError(errorMessage(failure)); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [url, revision, identity]);
  return { data: result && result.identity === identity ? result.data : null, loading, error, reload: () => setRevision(value => value + 1) };
}

export const positiveAmount = quotaAmount.refine(value => !/^0(?:\.0{1,2})?$/.test(value), 'El monto debe ser mayor que cero');
export const observation = z.string().trim().max(2000, 'Máximo 2000 caracteres');
export function isZero(value: string) { return /^0(?:\.0{1,2})?$/.test(value); }
export function amountAtMost(value: string, maximum: string) {
  const minor = (amount: string) => {
    const [whole = '0', fraction = ''] = amount.split('.');
    return BigInt(whole + fraction.padEnd(2, '0'));
  };
  return quotaAmount.safeParse(value).success && quotaAmount.safeParse(maximum).success && minor(value) <= minor(maximum);
}

export function FinancialSelect<T extends { id: string }>({ label, path, params, labelOf, value, onChange, onBlur, inputRef, error, required = true }: {
  label: string; path: string | null; params?: Record<string, string>; labelOf: (item: T) => string; value: string;
  onChange: (value: string) => void; onBlur?: () => void; inputRef?: Ref<HTMLSelectElement>; error?: string; required?: boolean;
}) {
  const id = useId();
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const result = useFinancialResult<Page<T>>(path ? queryUrl(path, { ...params, q: search, page, size: 20 }) : null);
  return <div className="financial-select"><label htmlFor={id}>{label}{required ? ' (obligatorio)' : ''}</label>
    <input type="search" aria-label={`Buscar ${label.toLowerCase()}`} value={search} maxLength={100}
      onChange={event => { setSearch(event.target.value); setPage(0); }} placeholder="Buscar…" disabled={!path} />
    <select id={id} ref={inputRef} value={value} onBlur={onBlur} required={required} disabled={!path}
      aria-invalid={Boolean(error)} aria-describedby={error ? `${id}-error` : undefined} onChange={event => onChange(event.target.value)}>
      <option value="">{result.loading ? 'Cargando opciones…' : 'Seleccionar…'}</option>
      {value && !result.data?.items.some(item => item.id === value) ? <option value={value}>Selección guardada</option> : null}
      {result.data?.items.map(item => <option key={item.id} value={item.id}>{labelOf(item)}</option>)}
    </select>
    {error ? <p id={`${id}-error`} className="tt-field__error">{error}</p> : null}
    <ErrorNotice message={result.error} retry={result.reload} />
    {result.data?.totalElements === 0 && !result.loading ? <p className="tt-muted">No hay opciones disponibles.</p> : null}
    {result.data && result.data.totalPages > 1 ? <Pagination page={page} totalPages={result.data.totalPages}
      total={result.data.totalElements} loading={result.loading} change={setPage} /> : null}
  </div>;
}

export function LinePicker({ value, onChange }: { value: string; onChange: (id: string) => void }) {
  return <FinancialSelect<Line> label="Línea" path="/lineas" value={value} onChange={onChange} labelOf={line => `Línea ${line.numero}`} />;
}

export function MoneySummary({ value }: { value: QuotaSummary }) {
  return <dl className="financial-summary"><div><dt>Original</dt><dd>{catalogMoney(value.montoEsperado)}</dd></div>
    <div><dt>Exigible</dt><dd>{catalogMoney(value.montoExigible)}</dd></div>
    <div><dt>Exonerado</dt><dd>{catalogMoney(value.montoExonerado)}</dd></div>
    <div><dt>Pagado</dt><dd>{catalogMoney(value.montoPagado)}</dd></div>
    <div><dt>Saldo pendiente</dt><dd>{catalogMoney(value.saldoPendiente)}</dd></div></dl>;
}

export function PendingSelector({ lineId, pilotId, value, onChange, error }: {
  lineId: string; pilotId: string; value: string[]; onChange: (value: string[]) => void; error?: string;
}) {
  const [page, setPage] = useState(0);
  const result = useFinancialResult<Page<Quota>>(pilotId ? queryUrl('/cuotas/pendientes', { lineaId: lineId, pilotoId: pilotId, page, size: 20 }) : null);
  return <fieldset className="financial-fieldset"><legend>Cuotas seleccionadas</legend>
    <p className="tt-muted">Se aplicará sólo a las cuotas marcadas de este piloto, sin trasladar el excedente a otros días.</p>
    {result.loading ? <p role="status">Cargando cuotas pendientes…</p> : null}
    <ErrorNotice message={result.error} retry={result.reload} />
    {result.data?.items.map(quota => <label className="financial-check" key={quota.id}>
      <input type="checkbox" checked={value.includes(quota.id)} onChange={event => onChange(event.target.checked
        ? [...value, quota.id] : value.filter(id => id !== quota.id))} />
      <span>{quota.fecha} · Saldo {catalogMoney(quota.saldo)}</span></label>)}
    {result.data?.totalElements === 0 ? <p>No hay cuotas pendientes de este piloto.</p> : null}
    {error ? <p className="tt-field__error" role="alert">{error}</p> : null}
    {result.data && result.data.totalPages > 1 ? <Pagination page={page} totalPages={result.data.totalPages}
      total={result.data.totalElements} loading={result.loading} change={setPage} /> : null}
    <p className="tt-muted">{value.length} cuotas seleccionadas.</p>
  </fieldset>;
}

export function FinancialFeedback({ loading, error, retry }: { loading: boolean; error: string; retry: () => void }) {
  return <>{loading ? <p role="status">Cargando datos…</p> : null}<ErrorNotice message={error} retry={retry} /></>;
}
