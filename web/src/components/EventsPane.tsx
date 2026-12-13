import React, { useState } from 'react';
import type { MediaPlaybackState, MeeGoNotificationItem } from '../types/meego';
import { SquircleIcon } from './SquircleIcon';

interface EventsPaneProps {
  clockText: string;
  dateText: string;
  notifications: MeeGoNotificationItem[];
  media: MediaPlaybackState;
  onDismissNotification: (id: string) => void;
  onReplyNotification: (id: string, text: string) => void;
  onLaunchApp: (appId: string) => void;
  onToggleMediaPlay: () => void;
  onSkipMedia: (dir: -1 | 1) => void;
}

export const EventsPane: React.FC<EventsPaneProps> = ({
  clockText,
  dateText,
  notifications,
  media,
  onDismissNotification,
  onReplyNotification,
  onLaunchApp,
  onToggleMediaPlay,
  onSkipMedia,
}) => {
  const [replyTargetId, setReplyTargetId] = useState<string | null>(null);
  const [replyDraft, setReplyDraft] = useState('');
  const [swipeOffsets, setSwipeOffsets] = useState<Record<string, number>>({});
  const [dragState, setDragState] = useState<{ id: string; startX: number } | null>(null);

  const handleCardPointerDown = (id: string, e: React.PointerEvent) => {
    if ((e.target as HTMLElement).closest('button, input')) return;
    setDragState({ id, startX: e.clientX });
  };

  const handleCardPointerMove = (id: string, e: React.PointerEvent) => {
    if (!dragState || dragState.id !== id) return;
    const dx = Math.max(0, e.clientX - dragState.startX);
    if (dx > 8) {
      e.stopPropagation();
      setSwipeOffsets((prev) => ({ ...prev, [id]: dx }));
    }
  };

  const handleCardPointerEnd = (id: string) => {
    if (!dragState || dragState.id !== id) return;
    const dx = swipeOffsets[id] ?? 0;
    if (dx > 110) {
      onDismissNotification(id);
    }
    setSwipeOffsets((prev) => {
      const next = { ...prev };
      delete next[id];
      return next;
    });
    setDragState(null);
  };

  const submitReply = (id: string) => {
    const trimmed = replyDraft.trim();
    if (!trimmed) return;
    onReplyNotification(id, trimmed);
    setReplyDraft('');
    setReplyTargetId(null);
  };

  return (
    <section className="meego-pane events-pane" aria-label="Events View">
      {/* Header: Light clock, date & weather */}
      <div className="events-header">
        <div className="events-clock">{clockText}</div>
        <div className="events-meta">
          <div className="events-date">{dateText}</div>
          <div className="events-weather">24°C · Partly Cloudy</div>
        </div>
      </div>

      <div className="events-feed">
        {/* Media Playback Card */}
        <div className="meego-card media-card">
          <div className="media-row">
            <SquircleIcon glyph="music" gradient={media.coverGradient} size={46} />
            <div className="media-info">
              <div className="media-title">{media.title}</div>
              <div className="media-artist">
                {media.artist} · {media.album}
              </div>
            </div>
          </div>

          <div className="media-progress-track">
            <div className="media-progress-fill" style={{ width: `${media.progress}%` }} />
          </div>

          <div className="media-controls-row">
            <span className="media-time">
              {media.elapsedLabel} / {media.durationLabel}
            </span>
            <div className="media-buttons">
              <button
                type="button"
                className="media-btn"
                onClick={() => onSkipMedia(-1)}
                aria-label="Previous track"
              >
                ⏮
              </button>
              <button
                type="button"
                className="media-btn primary"
                onClick={onToggleMediaPlay}
                aria-label={media.isPlaying ? 'Pause' : 'Play'}
              >
                {media.isPlaying ? '⏸' : '▶'}
              </button>
              <button
                type="button"
                className="media-btn"
                onClick={() => onSkipMedia(1)}
                aria-label="Next track"
              >
                ⏭
              </button>
            </div>
          </div>
        </div>

        {/* Notifications Header */}
        <div className="feed-section-label">
          <span>EVENTS FEED</span>
          <span className="feed-hint">Swipe right to dismiss</span>
        </div>

        {notifications.length === 0 ? (
          <div className="meego-card empty-events">
            No active notifications. Enjoy the silence.
          </div>
        ) : (
          notifications.map((item) => {
            const dx = swipeOffsets[item.id] ?? 0;
            const opacity = Math.max(0.25, 1 - dx / 180);

            return (
              <div
                key={item.id}
                className={`meego-card notif-card ${item.unread ? 'unread' : ''}`}
                style={{
                  transform: dx ? `translateX(${dx}px)` : undefined,
                  opacity,
                }}
                onPointerDown={(e) => handleCardPointerDown(item.id, e)}
                onPointerMove={(e) => handleCardPointerMove(item.id, e)}
                onPointerUp={() => handleCardPointerEnd(item.id)}
                onPointerCancel={() => handleCardPointerEnd(item.id)}
              >
                <div
                  className="notif-main"
                  onClick={() => onLaunchApp(item.appId)}
                  role="button"
                  tabIndex={0}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter') onLaunchApp(item.appId);
                  }}
                >
                  <SquircleIcon glyph={item.glyph} gradient={item.gradient} size={38} />
                  <div className="notif-content">
                    <div className="notif-top-line">
                      <span className="notif-title">{item.title}</span>
                      <span className="notif-time">{item.timestamp}</span>
                    </div>
                    <div className="notif-body">{item.body}</div>
                    {item.replies && item.replies.length > 0 && (
                      <div className="notif-replies">
                        {item.replies.map((r, idx) => (
                          <div key={idx} className="notif-reply-chip">
                            You: {r}
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                </div>

                <div className="notif-actions">
                  {item.canReply && (
                    <button
                      type="button"
                      className="notif-action-btn"
                      onClick={() =>
                        setReplyTargetId((cur) => (cur === item.id ? null : item.id))
                      }
                    >
                      Reply
                    </button>
                  )}
                  <button
                    type="button"
                    className="notif-action-btn subtle"
                    onClick={() => onDismissNotification(item.id)}
                  >
                    Dismiss
                  </button>
                </div>

                {replyTargetId === item.id && (
                  <div className="notif-reply-box">
                    <input
                      type="text"
                      value={replyDraft}
                      onChange={(e) => setReplyDraft(e.target.value)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') submitReply(item.id);
                      }}
                      placeholder="Direct reply..."
                      autoFocus
                    />
                    <button type="button" onClick={() => submitReply(item.id)}>
                      Send
                    </button>
                  </div>
                )}
              </div>
            );
          })
        )}
      </div>
    </section>
  );
};
