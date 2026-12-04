import { ClipboardList, type LucideIcon } from 'lucide-react';
import type { ReactNode } from 'react';

export interface EmptyStateProps {
  title: string;
  description: string;
  icon?: LucideIcon;
  action?: ReactNode;
}

export function EmptyState({ title, description, icon: Icon = ClipboardList, action }: EmptyStateProps) {
  return (
    <div className="tt-empty">
      <span className="tt-empty__icon"><Icon size={28} aria-hidden="true" /></span>
      <p className="tt-empty__title">{title}</p>
      <p className="tt-empty__description">{description}</p>
      {action ? <div className="tt-empty__action">{action}</div> : null}
    </div>
  );
}
