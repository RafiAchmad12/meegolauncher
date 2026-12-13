export type PaneIndex = 0 | 1 | 2; // 0: Events, 1: Applications, 2: Open Applications

export type AppIconGlyph =
  | 'phone'
  | 'messages'
  | 'browser'
  | 'camera'
  | 'gallery'
  | 'music'
  | 'maps'
  | 'mail'
  | 'calendar'
  | 'clock'
  | 'settings'
  | 'terminal'
  | 'store'
  | 'notes'
  | 'calculator'
  | 'weather';

export interface MeeGoAppItem {
  id: string;
  name: string;
  packageName: string;
  glyph: AppIconGlyph;
  gradient: [string, string];
  pinned?: boolean;
  version: string;
}

export interface MeeGoNotificationItem {
  id: string;
  appId: string;
  appName: string;
  packageName: string;
  glyph: AppIconGlyph;
  gradient: [string, string];
  title: string;
  body: string;
  timestamp: string;
  unread: boolean;
  canReply?: boolean;
  replies?: string[];
}

export interface MediaPlaybackState {
  title: string;
  artist: string;
  album: string;
  isPlaying: boolean;
  progress: number; // 0..100
  durationLabel: string;
  elapsedLabel: string;
  coverGradient: [string, string];
}

export interface OpenAppTask {
  id: string;
  appId: string;
  appName: string;
  glyph: AppIconGlyph;
  gradient: [string, string];
  previewTitle: string;
  previewLines: string[];
  lastActive: string;
}

export interface QuickSettingsState {
  ringer: 'ring' | 'silent';
  wifi: boolean;
  bluetooth: boolean;
  flashlight: boolean;
  brightness: number; // 20..100
}
