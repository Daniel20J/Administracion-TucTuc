import { useId, type ReactNode } from 'react';
import type { LucideIcon } from 'lucide-react';

export interface CardProps {
  title: string;
  children: ReactNode;
  description?: string;
  icon?: LucideIcon;
  headingLevel?: 2 | 3;
  className?: string;
  actions?: ReactNode;
}

export function Card({
  title,
  description,
  children,
  icon: Icon,
  headingLevel = 2,
  className = '',
  actions,
}: CardProps) {
  const titleId = useId();
  const Heading = headingLevel === 2 ? 'h2' : 'h3';

  return (
    <section className={`tt-card ${className}`.trim()} aria-labelledby={titleId}>
      <div className="tt-card__header">
        <div className="tt-card__heading">
          {Icon ? <Icon size={22} className="tt-card__icon" aria-hidden="true" /> : null}
          <div>
            <Heading id={titleId} className="tt-card__title">{title}</Heading>
            {description ? <p className="tt-card__description">{description}</p> : null}
          </div>
        </div>
        {actions ? <div className="tt-card__actions">{actions}</div> : null}
      </div>
      <div className="tt-card__body">{children}</div>
    </section>
  );
}
