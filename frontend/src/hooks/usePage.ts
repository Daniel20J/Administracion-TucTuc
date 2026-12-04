import { useCallback, useEffect, useState } from 'react';
import { http, errorMessage } from '../api/http';
import type { Page } from '../types/domain';

export function usePage<T>(path: string, query: string, page: number, extra = '') {
  const [data, setData] = useState<Page<T> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [revision, setRevision] = useState(0);
  const reload = useCallback(() => setRevision(value => value + 1), []);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true); setError('');
    const params = new URLSearchParams(extra);
    params.set('q', query); params.set('page', String(page)); params.set('size', '20');
    void http.get<Page<T>>(path, { params, signal: controller.signal }).then(({ data: result }) => {
      if (!controller.signal.aborted) setData(result);
    }).catch((failure: unknown) => { if (!controller.signal.aborted) { setData(null); setError(errorMessage(failure)); } })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [path, query, page, extra, revision]);
  return { data, loading, error, reload };
}
