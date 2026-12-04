import { useEffect, useId, useRef, type ReactNode } from 'react';

export function Dialog({ title, children, close }: { title: string; children: ReactNode; close: () => void }) {
  const reference = useRef<HTMLDialogElement>(null);
  const id = useId();
  useEffect(() => {
    const dialog = reference.current;
    dialog?.showModal();
    return () => { dialog?.close(); };
  }, []);
  return <dialog ref={reference} className="p1-dialog" aria-labelledby={id} onCancel={event => { event.preventDefault(); close(); }}>
    <h2 id={id}>{title}</h2>{children}
  </dialog>;
}
