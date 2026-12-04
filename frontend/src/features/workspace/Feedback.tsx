import { AlertCircle } from 'lucide-react';
import { Button } from '../../components/Button';

export function ErrorNotice({ message, retry }: { message: string; retry?: () => void }) {
  if (!message) return null;
  return <div className="p1-error" role="alert"><AlertCircle size={20} aria-hidden="true" /><div><p>{message}</p>
    {retry ? <Button variant="secondary" onClick={retry}>Volver a intentar</Button> : null}</div></div>;
}

export function Pagination({ page, totalPages, total, loading, change }: {
  page: number; totalPages: number; total: number; loading: boolean; change: (value: number) => void;
}) {
  return <nav className="p1-pagination" aria-label="Paginación"><p>{total} registros · Página {page + 1} de {Math.max(1, totalPages)}</p>
    <div className="p1-actions"><Button variant="secondary" disabled={loading || page === 0} onClick={() => change(page - 1)}>Anterior</Button>
      <Button variant="secondary" disabled={loading || page + 1 >= totalPages} onClick={() => change(page + 1)}>Siguiente</Button></div></nav>;
}
