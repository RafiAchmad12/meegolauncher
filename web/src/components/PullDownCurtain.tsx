import React from 'react';
import type { MeeGoNotificationItem, QuickSettingsState } from '../types/meego';
import { SquircleIcon } from './SquircleIcon';

interface PullDownCurtainProps {
  isOpen: boolean;
  quickSettings: QuickSettingsState;
  notifications: MeeGoNotificationItem[];
  onClose: () => void;
  onUpdateSettings: (patch: Partial<QuickSettingsState>) => void;
  onOpenEvents: () => void;
}

export const PullDownCurtain: React.FC<PullDownCurtainProps> = ({
  isOpen,
  quickSettings,
  notifications,
  onClose,
  onUpdateSettings,
  onOpenEvents,
}) => {
  const unread = notifications.filter((n) => n.unread);

  return (
    <>
      {isOpen && <div className="curtain-backdrop" onClick={onClose} aria-hidden="true" />}
      <aside
        className={`meego-curtain ${isOpen ? 'open' : ''}`}
        aria-hidden={!isOpen}
        aria-label="MeeGo Quick Settings Curtain"
      >
        {/* Top Row: 4 Quick Toggles */}
        <div className="curtain-toggles">
          <button
            type="button"
            className={`curtain-toggle-btn ${quickSettings.ringer === 'silent' ? 'active' : ''}`}
            onClick={() =>
              onUpdateSettings({ ringer: quickSettings.ringer === 'ring' ? 'silent' : 'ring' })
            }
          >
            <span className="toggle-glyph">{quickSettings.ringer === 'silent' ? '🔇' : '🔔'}</span>
            <span className="toggle-label">
              {quickSettings.ringer === 'silent' ? 'Silent' : 'Ringer'}
            </span>
          </button>

          <button
            type="button"
            className={`curtain-toggle-btn ${quickSettings.wifi ? 'active' : ''}`}
            onClick={() => onUpdateSettings({ wifi: !quickSettings.wifi })}
          >
            <span className="toggle-glyph">ᯤ</span>
            <span className="toggle-label">Wi-Fi</span>
          </button>

          <button
            type="button"
            className={`curtain-toggle-btn ${quickSettings.bluetooth ? 'active' : ''}`}
            onClick={() => onUpdateSettings({ bluetooth: !quickSettings.bluetooth })}
          >
            <span className="toggle-glyph">ᛒ</span>
            <span className="toggle-label">Bluetooth</span>
          </button>

          <button
            type="button"
            className={`curtain-toggle-btn ${quickSettings.flashlight ? 'active' : ''}`}
            onClick={() => onUpdateSettings({ flashlight: !quickSettings.flashlight })}
          >
            <span className="toggle-glyph">☀</span>
            <span className="toggle-label">Torch</span>
          </button>
        </div>

        {/* Brightness Slider */}
        <div className="curtain-brightness">
          <div className="brightness-header">
            <span>Display Brightness</span>
            <span className="brightness-val">{quickSettings.brightness}%</span>
          </div>
          <input
            type="range"
            min={25}
            max={100}
            value={quickSettings.brightness}
            onChange={(e) => onUpdateSettings({ brightness: Number(e.target.value) })}
            className="meego-slider"
            aria-label="Display Brightness"
          />
        </div>

        {/* Compact Mirror of Unread Notifications */}
        <div className="curtain-notifications">
          <div className="curtain-section-header">
            <span>Unread Notifications ({unread.length})</span>
            <button
              type="button"
              className="curtain-link-btn"
              onClick={() => {
                onClose();
                onOpenEvents();
              }}
            >
              Events →
            </button>
          </div>

          {unread.length === 0 ? (
            <div className="curtain-empty">All caught up</div>
          ) : (
            <div className="curtain-notif-list">
              {unread.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className="curtain-notif-row"
                  onClick={() => {
                    onClose();
                    onOpenEvents();
                  }}
                >
                  <SquircleIcon glyph={item.glyph} gradient={item.gradient} size={30} />
                  <div className="curtain-notif-text">
                    <div className="curtain-notif-title">{item.title}</div>
                    <div className="curtain-notif-body">{item.body}</div>
                  </div>
                  <span className="curtain-notif-time">{item.timestamp}</span>
                </button>
              ))}
            </div>
          )}
        </div>

        {/* Drag-up Handle */}
        <button
          type="button"
          className="curtain-close-handle"
          onClick={onClose}
          aria-label="Close Quick Settings"
        >
          <span className="curtain-handle-bar" />
        </button>
      </aside>
    </>
  );
};
