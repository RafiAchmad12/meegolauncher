import React, { useEffect, useRef, useState } from 'react';
import {
  INITIAL_APPS,
  INITIAL_MEDIA,
  INITIAL_NOTIFICATIONS,
  INITIAL_OPEN_APPS,
  INITIAL_QUICK_SETTINGS,
} from './data/mockData';
import type {
  MediaPlaybackState,
  MeeGoAppItem,
  MeeGoNotificationItem,
  OpenAppTask,
  PaneIndex,
  QuickSettingsState,
} from './types/meego';
import { StatusBar } from './components/StatusBar';
import { PullDownCurtain } from './components/PullDownCurtain';
import { EventsPane } from './components/EventsPane';
import { ApplicationsPane } from './components/ApplicationsPane';
import { OpenAppsPane } from './components/OpenAppsPane';
import { SquircleIcon } from './components/SquircleIcon';
import './styles/meego.css';

const TRACKS: Pick<MediaPlaybackState, 'title' | 'artist' | 'album' | 'durationLabel' | 'coverGradient'>[] = [
  {
    title: 'Midnight City (Harmattan Mix)',
    artist: 'M83',
    album: 'Hurry Up, We’re Dreaming',
    durationLabel: '4:03',
    coverGradient: ['#D81B60', '#0072C6'],
  },
  {
    title: 'Nokia Tune (N9 Minimal)',
    artist: 'Francisco Tárrega',
    album: 'MeeGo Soundscape',
    durationLabel: '2:18',
    coverGradient: ['#0072C6', '#003B66'],
  },
  {
    title: 'AMOLED Horizon',
    artist: 'Espoo Labs',
    album: 'Finlandia Sessions',
    durationLabel: '3:45',
    coverGradient: ['#00897B', '#004D40'],
  },
];

export function App() {
  const [activePane, setActivePane] = useState<PaneIndex>(1); // Default: Applications
  const [curtainOpen, setCurtainOpen] = useState(false);
  const [fullscreenMode, setFullscreenMode] = useState(false);

  const [apps, setApps] = useState<MeeGoAppItem[]>(INITIAL_APPS);
  const [notifications, setNotifications] = useState<MeeGoNotificationItem[]>(INITIAL_NOTIFICATIONS);
  const [media, setMedia] = useState<MediaPlaybackState>(INITIAL_MEDIA);
  const [trackIndex, setTrackIndex] = useState(0);
  const [openTasks, setOpenTasks] = useState<OpenAppTask[]>(INITIAL_OPEN_APPS);
  const [switcherCols, setSwitcherCols] = useState<2 | 3>(2);
  const [quickSettings, setQuickSettings] = useState<QuickSettingsState>(INITIAL_QUICK_SETTINGS);
  const [foregroundApp, setForegroundApp] = useState<MeeGoAppItem | null>(null);

  // Clock state
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 15_000);
    return () => clearInterval(timer);
  }, []);

  const clockText = now.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false });
  const dateText = now.toLocaleDateString([], { weekday: 'short', month: 'short', day: 'numeric' });

  // Horizontal pager drag physics
  const viewportRef = useRef<HTMLDivElement>(null);
  const [dragOffsetPx, setDragOffsetPx] = useState(0);
  const [isDragging, setIsDragging] = useState(false);
  const dragOrigin = useRef<{ x: number; y: number; time: number; lockedAxis: 'x' | 'y' | null } | null>(null);
  const curtainPullY = useRef<number | null>(null);

  const handlePagerPointerDown = (e: React.PointerEvent) => {
    if ((e.target as HTMLElement).closest('input, button, .task-card, .notif-card')) return;
    dragOrigin.current = { x: e.clientX, y: e.clientY, time: performance.now(), lockedAxis: null };
    setIsDragging(false);
  };

  const handlePagerPointerMove = (e: React.PointerEvent) => {
    if (!dragOrigin.current) return;
    const dx = e.clientX - dragOrigin.current.x;
    const dy = e.clientY - dragOrigin.current.y;

    if (!dragOrigin.current.lockedAxis) {
      if (Math.abs(dx) > 10 && Math.abs(dx) > Math.abs(dy) * 1.2) {
        dragOrigin.current.lockedAxis = 'x';
        setIsDragging(true);
      } else if (Math.abs(dy) > 10) {
        dragOrigin.current.lockedAxis = 'y';
      }
    }

    if (dragOrigin.current.lockedAxis === 'x') {
      // Clamp bounce at outer edges
      const atLeftEdge = activePane === 0 && dx > 0;
      const atRightEdge = activePane === 2 && dx < 0;
      setDragOffsetPx(atLeftEdge || atRightEdge ? dx * 0.25 : dx);
    }
  };

  const handlePagerPointerUp = () => {
    if (!dragOrigin.current) return;
    if (dragOrigin.current.lockedAxis === 'x') {
      const width = viewportRef.current?.clientWidth ?? 390;
      const dt = Math.max(1, performance.now() - dragOrigin.current.time);
      const velocity = dragOffsetPx / dt;

      if ((dragOffsetPx < -width * 0.22 || velocity < -0.4) && activePane < 2) {
        setActivePane((p) => (p + 1) as PaneIndex);
      } else if ((dragOffsetPx > width * 0.22 || velocity > 0.4) && activePane > 0) {
        setActivePane((p) => (p - 1) as PaneIndex);
      }
    }
    dragOrigin.current = null;
    setIsDragging(false);
    setDragOffsetPx(0);
  };

  // Keyboard shortcuts for desktop preview
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.target as HTMLElement).tagName === 'INPUT') return;
      if (e.key === 'ArrowLeft') setActivePane((p) => (p > 0 ? ((p - 1) as PaneIndex) : p));
      if (e.key === 'ArrowRight') setActivePane((p) => (p < 2 ? ((p + 1) as PaneIndex) : p));
      if (e.key === 'Escape') {
        setCurtainOpen(false);
        setForegroundApp(null);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  const launchApp = (app: MeeGoAppItem) => {
    setForegroundApp(app);
    setOpenTasks((prev) => {
      const existing = prev.find((t) => t.appId === app.id);
      if (existing) {
        return [{ ...existing, lastActive: 'Just now' }, ...prev.filter((t) => t.appId !== app.id)];
      }
      return [
        {
          id: `task-${app.id}-${Date.now()}`,
          appId: app.id,
          appName: app.name,
          glyph: app.glyph,
          gradient: app.gradient,
          previewTitle: `${app.name} Workspace`,
          previewLines: [app.packageName, 'Running in MeeGo N9 Sandbox'],
          lastActive: 'Just now',
        },
        ...prev,
      ];
    });
  };

  const launchAppById = (appId: string) => {
    const found = apps.find((a) => a.id === appId);
    if (found) launchApp(found);
  };

  const unreadCount = notifications.filter((n) => n.unread).length;
  const baseTranslatePct = -(activePane * 100) / 3;
  const brightnessDimOpacity = Math.max(0, (100 - quickSettings.brightness) / 115);

  return (
    <div className={`stage-shell ${fullscreenMode ? 'fullscreen' : ''}`}>
      <div
        className="device-frame"
        onPointerMove={(e) => {
          if (curtainPullY.current !== null && e.clientY - curtainPullY.current > 36) {
            setCurtainOpen(true);
            curtainPullY.current = null;
          }
        }}
        onPointerUp={() => {
          curtainPullY.current = null;
        }}
      >
        {/* Simulated brightness & flashlight */}
        <div className="brightness-overlay" style={{ opacity: brightnessDimOpacity }} />
        {quickSettings.flashlight && <div className="flashlight-glow" />}

        {/* Module D: Global Status Bar */}
        <StatusBar
          clockText={clockText}
          unreadCount={unreadCount}
          quickSettings={quickSettings}
          onPullStart={(y) => {
            curtainPullY.current = y;
          }}
          onToggleCurtain={() => setCurtainOpen((o) => !o)}
        />

        {/* Module D: Pull-Down Quick-Settings Curtain */}
        <PullDownCurtain
          isOpen={curtainOpen}
          quickSettings={quickSettings}
          notifications={notifications}
          onClose={() => setCurtainOpen(false)}
          onUpdateSettings={(patch) => setQuickSettings((s) => ({ ...s, ...patch }))}
          onOpenEvents={() => setActivePane(0)}
        />

        {/* Module A: 3-Pane Continuous Horizontal Pager */}
        <div
          ref={viewportRef}
          className="pager-viewport"
          onPointerDown={handlePagerPointerDown}
          onPointerMove={handlePagerPointerMove}
          onPointerUp={handlePagerPointerUp}
          onPointerCancel={handlePagerPointerUp}
        >
          <div
            className={`pager-track ${!isDragging ? 'animating' : ''}`}
            style={{
              transform: `translateX(calc(${baseTranslatePct}% + ${dragOffsetPx}px))`,
            }}
          >
            <EventsPane
              clockText={clockText}
              dateText={dateText}
              notifications={notifications}
              media={media}
              onDismissNotification={(id) =>
                setNotifications((prev) => prev.filter((n) => n.id !== id))
              }
              onReplyNotification={(id, text) =>
                setNotifications((prev) =>
                  prev.map((n) =>
                    n.id === id
                      ? { ...n, unread: false, replies: [...(n.replies ?? []), text] }
                      : n,
                  ),
                )
              }
              onLaunchApp={launchAppById}
              onToggleMediaPlay={() =>
                setMedia((m) => ({ ...m, isPlaying: !m.isPlaying }))
              }
              onSkipMedia={(dir) => {
                const nextIdx = (trackIndex + dir + TRACKS.length) % TRACKS.length;
                setTrackIndex(nextIdx);
                const t = TRACKS[nextIdx];
                setMedia((m) => ({
                  ...m,
                  ...t,
                  progress: 12,
                  elapsedLabel: '0:24',
                  isPlaying: true,
                }));
              }}
            />

            <ApplicationsPane
              apps={apps}
              onLaunchApp={launchApp}
              onPinToggle={(appId) =>
                setApps((prev) =>
                  prev.map((a) => (a.id === appId ? { ...a, pinned: !a.pinned } : a)),
                )
              }
              onUninstallApp={(appId) =>
                setApps((prev) => prev.filter((a) => a.id !== appId))
              }
            />

            <OpenAppsPane
              tasks={openTasks}
              columns={switcherCols}
              onToggleColumns={() => setSwitcherCols((c) => (c === 2 ? 3 : 2))}
              onCloseTask={(taskId) =>
                setOpenTasks((prev) => prev.filter((t) => t.id !== taskId))
              }
              onFocusTask={(task) => launchAppById(task.appId)}
              onCloseAll={() => setOpenTasks([])}
            />
          </div>
        </div>

        {/* Simulated Foreground App Sheet (Swipe-up / Return to Home) */}
        {foregroundApp && (
          <div className="app-launch-sheet">
            <SquircleIcon glyph={foregroundApp.glyph} gradient={foregroundApp.gradient} size={74} />
            <div className="app-launch-title">{foregroundApp.name}</div>
            <div className="app-launch-sub">
              {foregroundApp.packageName} · Active in MeeGo Harmattan foreground
            </div>
            <div className="app-launch-actions">
              <button
                type="button"
                className="n9-pill-btn"
                onClick={() => {
                  setForegroundApp(null);
                  setActivePane(1);
                }}
              >
                Swipe Home
              </button>
              <button
                type="button"
                className="n9-pill-btn subtle"
                onClick={() => {
                  setForegroundApp(null);
                  setActivePane(2);
                }}
              >
                Open Switcher
              </button>
            </div>
          </div>
        )}

        {/* Bottom Edge Navigation Strip */}
        <nav className="bottom-edge-nav" aria-label="Pane Navigation">
          <button
            type="button"
            className={`pane-nav-label ${activePane === 0 ? 'active' : ''}`}
            onClick={() => {
              setForegroundApp(null);
              setActivePane(0);
            }}
          >
            Events
          </button>
          <button
            type="button"
            className={`pane-nav-label ${activePane === 1 ? 'active' : ''}`}
            onClick={() => {
              setForegroundApp(null);
              setActivePane(1);
            }}
          >
            Applications
          </button>
          <button
            type="button"
            className={`pane-nav-label ${activePane === 2 ? 'active' : ''}`}
            onClick={() => {
              setForegroundApp(null);
              setActivePane(2);
            }}
          >
            Open Apps
          </button>
        </nav>
      </div>

      {/* Desktop Preview HUD */}
      <div className="desktop-hud">
        <span className="hud-badge">MeeGo 1.2 Harmattan Prototype</span>
        <button
          type="button"
          className={`hud-btn ${fullscreenMode ? 'active' : ''}`}
          onClick={() => setFullscreenMode((f) => !f)}
        >
          {fullscreenMode ? 'Phone Frame' : 'Fullscreen'}
        </button>
      </div>
    </div>
  );
}

export default App;
