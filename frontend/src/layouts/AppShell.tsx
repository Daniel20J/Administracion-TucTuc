import type { LucideIcon } from 'lucide-react';
import type { ReactNode } from 'react';
import { TucTucMark } from '../assets/TucTucMark';

export interface NavigationItem {
  label: string;
  href: string;
  icon: LucideIcon;
}

export interface AppShellProps {
  children: ReactNode;
  navigation?: readonly NavigationItem[];
  activeHref?: string;
  headerAside?: ReactNode;
}

export function AppShell({ children, navigation = [], activeHref, headerAside }: AppShellProps) {
  const hasNavigation = navigation.length > 0;

  return (
    <div className={`tt-shell${hasNavigation ? ' tt-shell--with-navigation' : ''}`}>
      <a className="tt-skip-link" href="#contenido-principal">Saltar al contenido</a>
      <header className="tt-header">
        <div className="tt-header__inner">
          <div className="tt-brand" aria-label="TucTuc Manager, gestión de líneas">
            <span className="tt-brand__symbol"><TucTucMark /></span>
            <span className="tt-brand__text">
              <strong>TucTuc Manager</strong>
              <span>GESTIÓN DE LÍNEAS</span>
            </span>
          </div>
          {hasNavigation ? (
            <nav className="tt-navigation tt-navigation--desktop" aria-label="Navegación principal">
              {navigation.map(({ label, href, icon: Icon }) => (
                <a key={href} href={href} aria-current={activeHref === href ? 'page' : undefined}>
                  <Icon size={18} aria-hidden="true" /><span>{label}</span>
                </a>
              ))}
            </nav>
          ) : null}
          {headerAside ? <div className="tt-header__aside">{headerAside}</div> : null}
        </div>
      </header>
      <main id="contenido-principal" className="tt-main" tabIndex={-1}>{children}</main>
      {hasNavigation ? (
        <nav className="tt-navigation tt-navigation--mobile" aria-label="Navegación principal móvil">
          {navigation.map(({ label, href, icon: Icon }) => (
            <a key={href} href={href} aria-current={activeHref === href ? 'page' : undefined}>
              <Icon size={22} aria-hidden="true" /><span>{label}</span>
            </a>
          ))}
        </nav>
      ) : null}
    </div>
  );
}
