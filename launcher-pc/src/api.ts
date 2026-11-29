import { invoke } from "@tauri-apps/api/core";
import { listen, type UnlistenFn } from "@tauri-apps/api/event";
import { confirm, open } from "@tauri-apps/plugin-dialog";
import type {
  AppSettings,
  CacheClearResult,
  GameDirValidation,
  GameStatusEvent,
  ModsListing,
  UpdateCheckResult,
  UpdateDownloadResult,
  UpdateProgressEvent,
} from "./types";

export async function loadSettings(): Promise<AppSettings> {
  return invoke<AppSettings>("load_settings");
}

export async function saveSettings(settings: AppSettings): Promise<AppSettings> {
  return invoke<AppSettings>("save_settings", { settings });
}

export async function validateGameDir(path: string): Promise<GameDirValidation> {
  return invoke<GameDirValidation>("validate_game_dir", { path });
}

export async function importGameDir(sourcePath: string): Promise<GameDirValidation> {
  return invoke<GameDirValidation>("import_game_dir", { sourcePath });
}

export async function deleteGameData(): Promise<AppSettings> {
  return invoke<AppSettings>("delete_game_data");
}

export async function clearShaderCache(): Promise<CacheClearResult> {
  return invoke<CacheClearResult>("clear_shader_cache");
}

export async function launchGame(): Promise<GameStatusEvent> {
  return invoke<GameStatusEvent>("launch_game");
}

export async function getGameStatus(): Promise<GameStatusEvent> {
  return invoke<GameStatusEvent>("get_game_status");
}

export async function listMods(): Promise<ModsListing> {
  return invoke<ModsListing>("list_mods");
}

export async function openModsFolder(): Promise<string> {
  return invoke<string>("open_mods_folder");
}

export async function pickGameFolder(): Promise<string | null> {
  const selected = await open({
    directory: true,
    multiple: false,
    title: "Select Sonic the Fighters _unpacked Folder (containing default.xex)",
  });
  return typeof selected === "string" ? selected : null;
}

export async function confirmAction(title: string, message: string): Promise<boolean> {
  return confirm(message, { title, kind: "warning" });
}

export function onGameStatus(cb: (event: GameStatusEvent) => void): Promise<UnlistenFn> {
  return listen<GameStatusEvent>("game-status", (e) => cb(e.payload));
}

export async function checkForUpdates(): Promise<UpdateCheckResult> {
  return invoke<UpdateCheckResult>("check_for_updates");
}

export async function downloadUpdate(
  downloadUrl: string,
  fileName: string,
): Promise<UpdateDownloadResult> {
  return invoke<UpdateDownloadResult>("download_update", { downloadUrl, fileName });
}

export async function openDownloadedUpdate(filePath: string): Promise<void> {
  return invoke<void>("open_downloaded_update", { filePath });
}

export function onUpdateProgress(
  cb: (event: UpdateProgressEvent) => void,
): Promise<UnlistenFn> {
  return listen<UpdateProgressEvent>("update-progress", (e) => cb(e.payload));
}

export function formatBytes(bytes: number): string {
  if (bytes <= 0) return "0 B";
  const units = ["B", "KB", "MB", "GB"];
  let value = bytes;
  let idx = 0;
  while (value >= 1024 && idx < units.length - 1) {
    value /= 1024;
    idx++;
  }
  return `${value.toFixed(idx === 0 ? 0 : 1)} ${units[idx]}`;
}
