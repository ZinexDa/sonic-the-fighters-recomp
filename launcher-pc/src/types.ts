export type GuestResolution = "480p" | "720p" | "1080p";
export type MsaaMode = "game" | "1x";
export type ScreenMode = "original" | "wide16_9" | "fullscreen";

export type PageId = "home" | "mods" | "multiplayer" | "settings";
export type SettingsTabId = "video" | "general" | "data";

export interface AppSettings {
  guestResolution: GuestResolution;
  msaaMode: MsaaMode;
  offscreenRtHalfRes: boolean;
  frameSkip30Fps: boolean;
  skipIntroLogos: boolean;
  screenMode: ScreenMode;
  gameDataPath: string;
  onboardingCompleted: boolean;
  windowFullscreen: boolean;
}

export const DEFAULT_SETTINGS: AppSettings = {
  guestResolution: "720p",
  msaaMode: "game",
  offscreenRtHalfRes: false,
  frameSkip30Fps: false,
  skipIntroLogos: true,
  screenMode: "fullscreen",
  gameDataPath: "",
  onboardingCompleted: false,
  windowFullscreen: true,
};

export interface UpdateCheckResult {
  currentVersion: string;
  latestVersion: string;
  updateAvailable: boolean;
  releaseName: string;
  releaseNotes: string;
  htmlUrl: string;
  assetName: string;
  downloadUrl: string;
  assetSizeBytes: number;
  errorMessage: string | null;
}

export interface UpdateProgressEvent {
  percent: number;
  downloadedBytes: number;
  totalBytes: number;
}

export interface UpdateDownloadResult {
  filePath: string;
  fileName: string;
  bytes: number;
}

export interface GameDirValidation {
  valid: boolean;
  resolvedPath: string;
  fileCount: number;
  totalBytes: number;
  message: string;
}

export interface CacheClearResult {
  deletedFiles: number;
  freedBytes: number;
}

export interface GameStatusEvent {
  running: boolean;
  pid: number | null;
  exitCode: number | null;
  message: string;
}

export interface ModEntry {
  id: string;
  name: string;
  version: string;
  author: string;
  description: string;
  path: string;
}

export interface ModsListing {
  modsDir: string;
  mods: ModEntry[];
}
