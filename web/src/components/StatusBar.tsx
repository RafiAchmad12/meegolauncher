import React from 'react';
import type { QuickSettingsState } from '../types/meego';

interface StatusBarProps {
  clockText: string;
  unreadCount: number;
  quickSettings: QuickSettingsState;
  onPullStart: (clientY: number) => void;
  onToggleCurtain: () => void;
}

export const StatusBar: React.FC<StatusBarProps> = ({
  clockText,
  unreadCount,
  quickSettings,
  onPullStart,
  onToggleCurtain,
}) => {
  return (
    <header
      className="meego-statusbar"
      onPointerDown={(e) => onPullStart(e.clientY)}
      onClick={onToggleCurtain}
      role="button"
      tabIndex={0}
      aria-label="Status bar. Click or drag down for Quick Settings"
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') onToggleCurtain();
      }}
    >
      <div className="statusbar-left">
        {/* Signal bars */}
        <svg width="16" height="11" viewBox="0 0 16 11" className="sb-icon" aria-hidden="true">
          <rect x="1" y="7" width="2.2" height="3" rx="0.5" fill="#fff" />
          <rect x="4.6" y="5" width="2.2" height="5" rx="0.5" fill="#fff" />
          <rect x="8.2" y="3" width="2.2" height="7" rx="0.5" fill="#fff" />
          <rect x="11.8" y="1" width="2.2" height="9" rx="0.5" fill="#fff" />
        </svg>

        <span className="sb-network">5G</span>

        {quickSettings.wifi && (
          <svg width="14" height="11" viewBox="0 0 16 12" className="sb-icon" aria-hidden="true">
            <path
              d="M8 9.6a1.3 1.3 0 1 1 0 2.6 1.3 1.3 0 0 1 0-2.6zm-3.2-2a4.6 4.6 0 0 1 6.4 0l-1.1 1.1a3 3 0 0 0-4.2 0L4.8 7.6zm-2.6-2.6a8.2 8.2 0 0 1 11.6 0l-1.1 1.1a6.6 6.6 0 0 0-9.4 0L2.2 5z"
              fill="#fff"
            />
          </svg>
        )}

        {unreadCount > 0 && <span className="sb-notif-dot" title={`${unreadCount} unread notifications`} />}
      </div>

      <div className="statusbar-center">
        <span className="sb-handle-pill" />
      </div>

      <div className="statusbar-right">
        {quickSettings.ringer === 'silent' && (
          <span className="sb-silent-badge" title="Silent mode">
            ×
          </span>
        )}
        <span className="sb-clock">{clockText}</span>
        <span className="sb-battery-pct">86%</span>
        {/* N9 Battery Pill */}
        <div className="sb-battery-pill" aria-hidden="true">
          <div className="sb-battery-fill" style={{ width: '86%' }} />
        </div>
      </div>
    </header>
  );
};
