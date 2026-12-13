import React, { useMemo, useRef, useState } from 'react';
import type { MeeGoAppItem } from '../types/meego';
import { SquircleIcon } from './SquircleIcon';

interface ApplicationsPaneProps {
  apps: MeeGoAppItem[];
  onLaunchApp: (app: MeeGoAppItem) => void;
  onPinToggle: (appId: string) => void;
  onUninstallApp: (appId: string) => void;
}

export const ApplicationsPane: React.FC<ApplicationsPaneProps> = ({
  apps,
  onLaunchApp,
  onPinToggle,
  onUninstallApp,
}) => {
  const [searchVisible, setSearchVisible] = useState(false);
  const [query, setQuery] = useState('');
  const [contextApp, setContextApp] = useState<MeeGoAppItem | null>(null);
  const [appInfoModal, setAppInfoModal] = useState<MeeGoAppItem | null>(null);

  const gridRef = useRef<HTMLDivElement>(null);
  const pullStartY = useRef<number | null>(null);
  const longPressTimer = useRef<number | null>(null);

  const sortedAndFiltered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const filtered = q
      ? apps.filter(
          (a) =>
            a.name.toLowerCase().includes(q) ||
            a.packageName.toLowerCase().includes(q),
        )
      : apps;

    return [...filtered].sort((a, b) => Number(Boolean(b.pinned)) - Number(Boolean(a.pinned)));
  }, [apps, query]);

  const handleGridPointerDown = (e: React.PointerEvent) => {
    if (gridRef.current && gridRef.current.scrollTop <= 2) {
      pullStartY.current = e.clientY;
    } else {
      pullStartY.current = null;
    }
  };

  const handleGridPointerMove = (e: React.PointerEvent) => {
    if (pullStartY.current !== null && e.clientY - pullStartY.current > 42) {
      setSearchVisible(true);
      pullStartY.current = null;
    }
  };

  const startLongPress = (app: MeeGoAppItem) => {
    longPressTimer.current = window.setTimeout(() => {
      setContextApp(app);
    }, 450);
  };

  const cancelLongPress = () => {
    if (longPressTimer.current !== null) {
      clearTimeout(longPressTimer.current);
      longPressTimer.current = null;
    }
  };

  return (
    <section className="meego-pane apps-pane" aria-label="Applications Grid">
      {/* Subtle pull-down search trigger & pill */}
      <div className={`apps-search-wrapper ${searchVisible ? 'visible' : ''}`}>
        {!searchVisible ? (
          <button
            type="button"
            className="apps-search-reveal-btn"
            onClick={() => setSearchVisible(true)}
          >
            Pull down or tap to search apps
          </button>
        ) : (
          <div className="apps-search-pill">
            <span className="search-icon">⌕</span>
            <input
              type="text"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search applications..."
              autoFocus
            />
            <button
              type="button"
              className="search-clear-btn"
              onClick={() => {
                setQuery('');
                setSearchVisible(false);
              }}
              aria-label="Close search"
            >
              ✕
            </button>
          </div>
        )}
      </div>

      {/* Continuous 4-column scrolling grid (zero pagination dots) */}
      <div
        ref={gridRef}
        className="apps-grid"
        onPointerDown={handleGridPointerDown}
        onPointerMove={handleGridPointerMove}
      >
        {sortedAndFiltered.map((app) => (
          <button
            key={app.id}
            type="button"
            className="app-tile"
            onClick={() => {
              if (!contextApp) onLaunchApp(app);
            }}
            onContextMenu={(e) => {
              e.preventDefault();
              setContextApp(app);
            }}
            onPointerDown={() => startLongPress(app)}
            onPointerUp={cancelLongPress}
            onPointerLeave={cancelLongPress}
            onPointerCancel={cancelLongPress}
          >
            <div className="app-icon-wrap">
              <SquircleIcon glyph={app.glyph} gradient={app.gradient} size={58} />
              {app.pinned && <span className="app-pin-dot" title="Pinned to top" />}
            </div>
            <span className="app-label">{app.name}</span>
          </button>
        ))}

        {sortedAndFiltered.length === 0 && (
          <div className="apps-empty">No applications match “{query}”.</div>
        )}
      </div>

      {/* Minimal N9 Context Menu */}
      {contextApp && (
        <div
          className="n9-modal-backdrop"
          onClick={() => setContextApp(null)}
          role="presentation"
        >
          <div
            className="n9-context-menu"
            onClick={(e) => e.stopPropagation()}
            role="dialog"
            aria-label={`${contextApp.name} options`}
          >
            <div className="context-header">
              <SquircleIcon glyph={contextApp.glyph} gradient={contextApp.gradient} size={34} />
              <div>
                <div className="context-title">{contextApp.name}</div>
                <div className="context-pkg">{contextApp.packageName}</div>
              </div>
            </div>
            <button
              type="button"
              className="context-item"
              onClick={() => {
                onPinToggle(contextApp.id);
                setContextApp(null);
              }}
            >
              {contextApp.pinned ? 'Unpin from Top' : 'Pin to Top'}
            </button>
            <button
              type="button"
              className="context-item"
              onClick={() => {
                setAppInfoModal(contextApp);
                setContextApp(null);
              }}
            >
              App Info
            </button>
            <button
              type="button"
              className="context-item danger"
              onClick={() => {
                onUninstallApp(contextApp.id);
                setContextApp(null);
              }}
            >
              Uninstall
            </button>
          </div>
        </div>
      )}

      {/* App Info Sheet */}
      {appInfoModal && (
        <div
          className="n9-modal-backdrop"
          onClick={() => setAppInfoModal(null)}
          role="presentation"
        >
          <div className="n9-context-menu" onClick={(e) => e.stopPropagation()}>
            <div className="context-header">
              <SquircleIcon glyph={appInfoModal.glyph} gradient={appInfoModal.gradient} size={40} />
              <div>
                <div className="context-title">{appInfoModal.name}</div>
                <div className="context-pkg">v{appInfoModal.version}</div>
              </div>
            </div>
            <div className="app-info-row">
              <span>Package</span>
              <span>{appInfoModal.packageName}</span>
            </div>
            <div className="app-info-row">
              <span>Icon Mask</span>
              <span>N9 Squircle (n=4.2)</span>
            </div>
            <button
              type="button"
              className="context-item"
              onClick={() => setAppInfoModal(null)}
            >
              Close
            </button>
          </div>
        </div>
      )}
    </section>
  );
};
