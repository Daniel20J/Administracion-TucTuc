import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/Button';
import { Card } from '../../components/Card';
import type { Page } from '../../types/domain';
import { ErrorNotice, Pagination } from '../workspace/Feedback';
import { catalogMoney } from './catalogSupport';
import { QuotaCalendar } from './QuotaCalendar';
import type { FleetQuotaLine } from './financialTypes';
import { FinancialFeedback, MoneySummary, queryUrl, useFinancialResult } from './operaciones/shared';
import './financial.css';

function FleetView() {
  const navigate = useNavigate();
  const [month, setMonth] = useState('');
  const [search, setSearch] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  const result = useFinancialResult<Page<FleetQuotaLine>>(queryUrl('/cuotas/flota', { mes: month, q: query, page, size: 20 }));
  return <><div className="tt-page-heading"><div><h1>Cuotas de la flota</h1><p>Calendario mensual y saldo acumulado de tus líneas.</p></div>
    <Link className="p1-link-button" to="/cuotas">Consultar una línea</Link></div>
    <section className="financial-filters" aria-label="Filtros de flota"><form className="p1-search" onSubmit={event => {
      event.preventDefault(); setQuery(search.trim()); setPage(0);
    }}><label className="p1-visually-hidden" htmlFor="buscar-flota-cuotas">Buscar línea</label>
      <input id="buscar-flota-cuotas" type="search" maxLength={100} value={search} onChange={event => setSearch(event.target.value)} placeholder="Número de línea" />
      <Button type="submit">Buscar</Button></form>
      <label className="financial-native-field">Mes de flota<input type="month" value={month || result.data?.items[0]?.mes || ''}
        onChange={event => { setMonth(event.target.value); setPage(0); }} /></label></section>
    <FinancialFeedback loading={result.loading} error={result.error} retry={result.reload} />
    {result.data?.totalElements === 0 ? <p>No hay líneas disponibles para estos filtros.</p> : null}
    <div className="financial-fleet">{result.data?.items.map(line => <Card key={line.lineaId} title={`Línea ${line.numero}`}
      description={`Resumen del mes ${line.mes}`}><MoneySummary value={line.resumen} /><p>Saldo acumulado de todos los meses: <strong>{catalogMoney(line.saldoAcumulado)}</strong></p>
      <Link className="p1-link-button" to={`/cuotas?lineaId=${line.lineaId}&mes=${line.mes}`}>Ver detalle de cuotas</Link>
      <QuotaCalendar month={line.mes} days={line.dias} onSelect={date => navigate(`/cuotas?lineaId=${line.lineaId}&mes=${line.mes}&fecha=${date}`)} />
    </Card>)}</div>
    {result.data ? <Pagination page={page} totalPages={result.data.totalPages} total={result.data.totalElements} loading={result.loading} change={setPage} /> : null}
  </>;
}

export function FleetQuotasPage() {
  const { user } = useAuth();
  if (!user || user.rol === 'PILOTO') return <ErrorNotice message="No tienes permiso para consultar la flota financiera." />;
  return <FleetView />;
}
