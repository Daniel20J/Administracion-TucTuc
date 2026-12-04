import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { CalendarDays, Plus, RefreshCw } from 'lucide-react';
import { useAuth } from '../../auth/AuthContext';
import { http, errorMessage } from '../../api/http';
import { Button } from '../../components/Button';
import { Card } from '../../components/Card';
import { EmptyState } from '../../components/EmptyState';
import { FormField } from '../../components/FormField';
import type { Line } from '../../types/domain';
import { Dialog } from '../workspace/Dialog';
import { ErrorNotice } from '../workspace/Feedback';
import { addCalendarDays, catalogDate, catalogMoney, quotaAmount, quotaWeekdays, tomorrowGuatemala,
  useCatalogOperation, type QuotaScheme } from './catalogSupport';
import './catalogs.css';

function schemeSchema(minimum: string) {
  return z.object({
    vigenteDesde: z.iso.date('Selecciona una fecha válida').refine(value => value >= minimum,
      `El inicio debe ser el ${catalogDate(minimum)} o después`),
    vigenteHasta: z.union([z.literal(''), z.iso.date('Selecciona una fecha válida')]),
    dias: z.array(z.object({ diaSemana: z.number().int().min(1).max(7), monto: quotaAmount })).length(7),
  }).refine(values => !values.vigenteHasta || values.vigenteHasta >= values.vigenteDesde,
    { message: 'La fecha final no puede ser anterior al inicio', path: ['vigenteHasta'] });
}
type SchemeValues = z.infer<ReturnType<typeof schemeSchema>>;

function minimumStart(replacement?: QuotaScheme): string {
  const tomorrow = tomorrowGuatemala();
  const afterPrevious = replacement ? addCalendarDays(replacement.vigenteDesde, 1) : tomorrow;
  return afterPrevious > tomorrow ? afterPrevious : tomorrow;
}

function SchemeForm({ lineId, replacement, done, cancel }: {
  lineId: string; replacement?: QuotaScheme; done: () => void; cancel: () => void;
}) {
  const [error, setError] = useState('');
  const operation = useCatalogOperation();
  const minimum = minimumStart(replacement);
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<SchemeValues>({
    resolver: zodResolver(schemeSchema(minimum)),
    defaultValues: { vigenteDesde: minimum, vigenteHasta: '', dias: quotaWeekdays.map((_, index) => ({
      diaSemana: index + 1, monto: replacement?.dias.find(day => day.diaSemana === index + 1)?.monto ?? '',
    })) },
  });
  const submit = handleSubmit(async values => {
    const payload = { vigenteDesde: values.vigenteDesde, vigenteHasta: values.vigenteHasta || null, dias: values.dias,
      ...(replacement ? { reemplazaId: replacement.id, versionReemplazada: replacement.version } : {}) };
    setError('');
    try { await http.post(`/lineas/${encodeURIComponent(lineId)}/esquemas-cuota`, payload, operation(payload)); done(); }
    catch (failure) { setError(errorMessage(failure)); }
  });
  return <form className="tt-stack" noValidate onSubmit={event => void submit(event)}>
    <p>{replacement ? 'La vigencia anterior se cerrará el día previo al nuevo inicio. Sus importes y las cuotas históricas se conservarán.'
      : 'Define la cuota de cada día para esta línea. Los días con monto cero no generan cuota.'}</p>
    <div className="quota-catalog__dates">
      <FormField label="Vigente desde" type="date" required min={minimum} {...register('vigenteDesde')}
        {...(errors.vigenteDesde?.message ? { error: errors.vigenteDesde.message } : {})} />
      <FormField label="Vigente hasta" type="date" hint="Déjala vacía para mantener una vigencia abierta." {...register('vigenteHasta')}
        {...(errors.vigenteHasta?.message ? { error: errors.vigenteHasta.message } : {})} />
    </div>
    <fieldset className="quota-catalog__fieldset"><legend>Monto por día de la semana</legend>
      <div className="quota-catalog__amounts">{quotaWeekdays.map((name, index) => {
        const message = errors.dias?.[index]?.monto?.message;
        return <FormField key={name} label={`${name} (GTQ)`} required inputMode="decimal" autoComplete="off"
          {...register(`dias.${index}.monto`)} {...(message ? { error: message } : {})} />;
      })}</div>
    </fieldset>
    <ErrorNotice message={error} /><div className="p1-actions">
      <Button type="submit" loading={isSubmitting} loadingLabel="Guardando…">{replacement ? 'Confirmar reemplazo' : 'Guardar esquema'}</Button>
      <Button variant="secondary" disabled={isSubmitting} onClick={cancel}>Cancelar</Button>
    </div>
  </form>;
}

export function QuotaSchemesPage() {
  const { id } = useParams();
  const { user } = useAuth();
  const [result, setResult] = useState<{ line: Line; schemes: QuotaScheme[] } | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [revision, setRevision] = useState(0);
  const [dialog, setDialog] = useState<{ replacement?: QuotaScheme } | null>(null);
  const canWrite = user?.rol === 'ADMIN' || user?.rol === 'PROPIETARIO';
  const reload = () => setRevision(value => value + 1);
  useEffect(() => {
    const controller = new AbortController();
    setResult(null); setError(''); setLoading(true); setDialog(null);
    if (!id) { setError('No se indicó una línea válida.'); setLoading(false); return () => controller.abort(); }
    const path = `/lineas/${encodeURIComponent(id)}`;
    void Promise.all([http.get<Line>(path, { signal: controller.signal }),
      http.get<QuotaScheme[]>(`${path}/esquemas-cuota`, { signal: controller.signal })])
      .then(([line, schemes]) => { if (!controller.signal.aborted) setResult({ line: line.data, schemes: schemes.data }); })
      .catch((failure: unknown) => { if (!controller.signal.aborted) setError(errorMessage(failure)); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [id, revision, user?.id]);
  const close = () => setDialog(null);
  return <>
    {id ? <Link className="p1-back" to={`/lineas/${encodeURIComponent(id)}`}>Volver al detalle de línea</Link> : null}
    <div className="tt-page-heading"><div><h1>Esquemas de cuotas</h1><p>{result ? `Línea ${result.line.numero}` : 'Cuotas por día y vigencia de la línea.'}</p></div>
      {canWrite && result && !loading ? <Button icon={Plus} onClick={() => setDialog({})}>Crear esquema</Button> : null}</div>
    <ErrorNotice message={error} retry={reload} />
    {loading ? <p role="status">Cargando esquemas…</p> : null}
    {!loading && result?.schemes.length === 0 ? <EmptyState title="Esta línea no tiene esquemas de cuotas"
      description={canWrite ? 'Crea un esquema con los siete días de la semana y su vigencia.' : 'Aquí aparecerán los esquemas configurados para tu línea.'} /> : null}
    {!loading && result ? <div className="quota-catalog__schemes">{result.schemes.map(scheme => {
      const minimum = minimumStart(scheme);
      const replaceable = !scheme.vigenteHasta || scheme.vigenteHasta >= minimum;
      return <Card key={scheme.id} title={`Desde ${catalogDate(scheme.vigenteDesde)}`} icon={CalendarDays}
        description={scheme.vigenteHasta ? `Hasta ${catalogDate(scheme.vigenteHasta)}, inclusive` : 'Sin fecha de fin'}>
        <dl className="quota-catalog__week">{quotaWeekdays.map((name, index) => {
          const day = scheme.dias.find(value => value.diaSemana === index + 1);
          return <div key={name}><dt>{name}</dt><dd>{day ? catalogMoney(day.monto) : 'Sin información'}</dd></div>;
        })}</dl>
        {canWrite && replaceable ? <div className="p1-actions"><Button icon={RefreshCw} variant="secondary"
          aria-label={`Reemplazar esquema desde ${scheme.vigenteDesde}`} onClick={() => setDialog({ replacement: scheme })}>Reemplazar esquema</Button></div> : null}
      </Card>;
    })}</div> : null}
    {canWrite && id && dialog ? <Dialog title={dialog.replacement ? 'Reemplazar esquema' : 'Crear esquema'} close={close}>
      <SchemeForm lineId={id} {...(dialog.replacement ? { replacement: dialog.replacement } : {})} done={() => { close(); reload(); }} cancel={close} />
    </Dialog> : null}
  </>;
}
