import type { HTMLAttributes, ReactNode } from 'react';

export type StatusTone = 'success' | 'warning' | 'error' | 'info' | 'neutral' | 'category';

export interface StatusBadgeProps extends HTMLAttributes<HTMLSpanElement> {
  children: ReactNode;
  tone?: StatusTone;
}

export function StatusBadge({ children, tone = 'neutral', className = '', ...props }: StatusBadgeProps) {
  return (
    <span {...props} className={`tt-badge tt-badge--${tone} ${className}`.trim()}>
      <span className="tt-badge__mark" aria-hidden="true" />
      {children}
    </span>
  );
}
