use futures_util::StreamExt;
use serde::{Deserialize, Serialize};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::Duration;
use tauri::{AppHandle, Emitter, Manager, State};
use tokio::io::AsyncWriteExt;
use tokio::sync::Mutex;

static GAME_LAUNCH_ACTIVE: AtomicBool = AtomicBool::new(false);

const GITHUB_REPO: &str = "ZinexDA/sonic-the-fighters-recomp";
const LAUNCHER_USER_AGENT: &str = "SonicTheFighters-Launcher/1.0";

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AppSettings {
    #[serde(default = "default_guest_resolution")]
    pub guest_resolution: String,
    #[serde(default = "default_msaa_mode")]
    pub msaa_mode: String,
    #[serde(default)]
    pub offscreen_rt_half_res: bool,
    #[serde(default)]
    pub frame_skip_30_fps: bool,
    #[serde(default = "default_true")]
    pub skip_intro_logos: bool,
    #[serde(default = "default_screen_mode")]
    pub screen_mode: String,
    #[serde(default)]
    pub game_data_path: String,
    #[serde(default)]
    pub onboarding_completed: bool,
    #[serde(default = "default_true")]
    pub window_fullscreen: bool,
}

fn default_guest_resolution() -> String {
    "720p".to_string()
}

fn default_msaa_mode() -> String {
    "game".to_string()
}

fn default_screen_mode() -> String {
    "fullscreen".to_string()
}

fn default_true() -> bool {
    true
}

impl Default for AppSettings {
    fn default() -> Self {
        Self {
            guest_resolution: default_guest_resolution(),
            msaa_mode: default_msaa_mode(),
            offscreen_rt_half_res: false,
            frame_skip_30_fps: false,
            skip_intro_logos: true,
            screen_mode: default_screen_mode(),
            game_data_path: String::new(),
            onboarding_completed: false,
            window_fullscreen: true,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GameDirValidation {
    pub valid: bool,
    pub resolved_path: String,
    pub file_count: usize,
    pub total_bytes: u64,
    pub message: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CacheClearResult {
    pub deleted_files: usize,
    pub freed_bytes: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GameStatusEvent {
    pub running: bool,
    pub pid: Option<u32>,
    pub exit_code: Option<i32>,
    pub message: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ModEntry {
    pub id: String,
    pub name: String,
    pub version: String,
    pub author: String,
    pub description: String,
    pub path: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ModsListing {
    pub mods_dir: String,
    pub mods: Vec<ModEntry>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateCheckResult {
    pub current_version: String,
    pub latest_version: String,
    pub update_available: bool,
    pub release_name: String,
    pub release_notes: String,
    pub html_url: String,
    pub asset_name: String,
    pub download_url: String,
    pub asset_size_bytes: u64,
    pub error_message: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateProgressEvent {
    pub percent: u8,
    pub downloaded_bytes: u64,
    pub total_bytes: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateDownloadResult {
    pub file_path: String,
    pub file_name: String,
    pub bytes: u64,
}

struct RunningGameState {
    running: bool,
    pid: Option<u32>,
    last_message: String,
}

struct LauncherState {
    game: Arc<Mutex<RunningGameState>>,
}

impl Default for LauncherState {
    fn default() -> Self {
        Self {
            game: Arc::new(Mutex::new(RunningGameState {
                running: false,
                pid: None,
                last_message: String::new(),
            })),
        }
    }
}

fn app_data_root(app: &AppHandle) -> Result<PathBuf, String> {
    let dir = app
        .path()
        .app_data_dir()
        .map_err(|e| format!("Failed to resolve app data directory: {e}"))?;
    std::fs::create_dir_all(&dir)
        .map_err(|e| format!("Failed to create app data directory {}: {e}", dir.display()))?;
    Ok(dir)
}

fn settings_file_path(app: &AppHandle) -> Result<PathBuf, String> {
    Ok(app_data_root(app)?.join("stf_settings.json"))
}

fn resolve_xex_root(candidate: &Path) -> Option<PathBuf> {
    if !candidate.is_dir() {
        return None;
    }
    let direct = candidate.join("default.xex");
    if direct.is_file() {
        return Some(candidate.to_path_buf());
    }
    let nested = candidate.join("_unpacked").join("default.xex");
    if nested.is_file() {
        return Some(candidate.join("_unpacked"));
    }
    None
}

fn count_dir_stats(dir: &Path) -> (usize, u64) {
    let mut files = 0usize;
    let mut bytes = 0u64;
    let mut stack = vec![dir.to_path_buf()];
    while let Some(current) = stack.pop() {
        let Ok(entries) = std::fs::read_dir(&current) else {
            continue;
        };
        for entry in entries.flatten() {
            let path = entry.path();
            if let Ok(meta) = entry.metadata() {
                if meta.is_dir() {
                    stack.push(path);
                } else if meta.is_file() {
                    files += 1;
                    bytes = bytes.saturating_add(meta.len());
                }
            }
        }
    }
    (files, bytes)
}

fn copy_dir_recursive(src: &Path, dst: &Path) -> Result<(usize, u64), String> {
    std::fs::create_dir_all(dst)
        .map_err(|e| format!("Failed to create destination {}: {e}", dst.display()))?;
    let mut files = 0usize;
    let mut bytes = 0u64;
    let entries = std::fs::read_dir(src)
        .map_err(|e| format!("Failed to read source {}: {e}", src.display()))?;
    for entry in entries {
        let entry = entry.map_err(|e| format!("Directory entry error: {e}"))?;
        let src_path = entry.path();
        let dst_path = dst.join(entry.file_name());
        let file_type = entry
            .file_type()
            .map_err(|e| format!("Failed to inspect {}: {e}", src_path.display()))?;
        if file_type.is_dir() {
            let (sub_files, sub_bytes) = copy_dir_recursive(&src_path, &dst_path)?;
            files += sub_files;
            bytes = bytes.saturating_add(sub_bytes);
        } else if file_type.is_file() {
            let copied = std::fs::copy(&src_path, &dst_path).map_err(|e| {
                format!(
                    "Failed to copy {} -> {}: {e}",
                    src_path.display(),
                    dst_path.display()
                )
            })?;
            files += 1;
            bytes = bytes.saturating_add(copied);
        }
    }
    Ok((files, bytes))
}

fn locate_game_executable() -> Option<PathBuf> {
    #[cfg(target_os = "windows")]
    let exe_name = "stf_xbla.exe";
    #[cfg(not(target_os = "windows"))]
    let exe_name = "stf_xbla";

    let mut candidates: Vec<PathBuf> = Vec::new();

    if let Ok(current_exe) = std::env::current_exe() {
        if let Some(exe_dir) = current_exe.parent() {
            // Check sibling stf_xbla.exe first for standalone distribution packages, then walk
            // workspace ancestors for freshly built Release/RelWithDebInfo binaries.
            candidates.push(exe_dir.join(exe_name));
            let mut ancestor = exe_dir.to_path_buf();
            for _ in 0..6 {
                candidates.push(ancestor.join("out/build/win-amd64/Release").join(exe_name));
                candidates.push(
                    ancestor
                        .join("out/build/win-amd64/RelWithDebInfo")
                        .join(exe_name),
                );
                candidates.push(ancestor.join("out/build/linux-amd64/Release").join(exe_name));
                candidates.push(ancestor.join("out/build/mac-amd64/Release").join(exe_name));
                if !ancestor.pop() {
                    break;
                }
            }
        }
    }

    if let Ok(cwd) = std::env::current_dir() {
        candidates.push(cwd.join(exe_name));
        candidates.push(cwd.join("out/build/win-amd64/Release").join(exe_name));
        candidates.push(cwd.join("out/build/win-amd64/RelWithDebInfo").join(exe_name));
        candidates.push(cwd.join("../out/build/win-amd64/Release").join(exe_name));
        candidates.push(
            cwd.join("../out/build/win-amd64/RelWithDebInfo")
                .join(exe_name),
        );
    }

    candidates.into_iter().find(|p| p.is_file())
}

fn resolution_dims(key: &str) -> (u32, u32) {
    match key {
        "480p" => (800, 480),
        "1080p" => (1920, 1080),
        _ => (1280, 720),
    }
}

#[tauri::command]
async fn load_settings(app: AppHandle) -> Result<AppSettings, String> {
    let path = settings_file_path(&app)?;
    match tokio::fs::read_to_string(&path).await {
        Ok(content) => {
            let parsed = serde_json::from_str::<AppSettings>(&content).unwrap_or_default();
            Ok(parsed)
        }
        Err(_) => Ok(AppSettings::default()),
    }
}

#[tauri::command]
async fn save_settings(app: AppHandle, settings: AppSettings) -> Result<AppSettings, String> {
    let path = settings_file_path(&app)?;
    let json = serde_json::to_string_pretty(&settings)
        .map_err(|e| format!("Failed to serialize settings: {e}"))?;
    tokio::fs::write(&path, json)
        .await
        .map_err(|e| format!("Failed to write {}: {e}", path.display()))?;
    Ok(settings)
}

#[tauri::command]
async fn validate_game_dir(path: String) -> Result<GameDirValidation, String> {
    let trimmed = path.trim().to_string();
    if trimmed.is_empty() {
        return Ok(GameDirValidation {
            valid: false,
            resolved_path: String::new(),
            file_count: 0,
            total_bytes: 0,
            message: "No game data folder configured.".to_string(),
        });
    }

    tokio::task::spawn_blocking(move || {
        let input = PathBuf::from(&trimmed);
        match resolve_xex_root(&input) {
            Some(resolved) => {
                let (file_count, total_bytes) = count_dir_stats(&resolved);
                GameDirValidation {
                    valid: true,
                    resolved_path: resolved.to_string_lossy().to_string(),
                    file_count,
                    total_bytes,
                    message: format!("Valid Sonic the Fighters XBLA folder ({file_count} files)."),
                }
            }
            None => GameDirValidation {
                valid: false,
                resolved_path: trimmed,
                file_count: 0,
                total_bytes: 0,
                message: "default.xex was not found in the selected folder or its _unpacked subfolder."
                    .to_string(),
            },
        }
    })
    .await
    .map_err(|e| format!("Validation task failed: {e}"))
}

#[tauri::command]
async fn import_game_dir(app: AppHandle, source_path: String) -> Result<GameDirValidation, String> {
    let validation = validate_game_dir(source_path).await?;
    if !validation.valid {
        return Err(validation.message);
    }

    let src = PathBuf::from(&validation.resolved_path);
    let data_root = app_data_root(&app)?;
    let dst = data_root.join("_unpacked");

    let (file_count, total_bytes) = tokio::task::spawn_blocking(move || {
        if src == dst {
            return Ok(count_dir_stats(&dst));
        }
        let staging = data_root.join("_unpacked_staging");
        if staging.exists() {
            let _ = std::fs::remove_dir_all(&staging);
        }
        let stats = copy_dir_recursive(&src, &staging)?;
        if dst.exists() {
            std::fs::remove_dir_all(&dst)
                .map_err(|e| format!("Failed to replace existing game data: {e}"))?;
        }
        std::fs::rename(&staging, &dst)
            .map_err(|e| format!("Failed to finalize imported game data: {e}"))?;
        Ok::<(usize, u64), String>(stats)
    })
    .await
    .map_err(|e| format!("Import task failed: {e}"))??;

    let resolved_dst = app_data_root(&app)?.join("_unpacked");
    let resolved_str = resolved_dst.to_string_lossy().to_string();

    let mut settings = load_settings(app.clone()).await?;
    settings.game_data_path = resolved_str.clone();
    settings.onboarding_completed = true;
    save_settings(app, settings).await?;

    Ok(GameDirValidation {
        valid: true,
        resolved_path: resolved_str,
        file_count,
        total_bytes,
        message: format!("Imported {file_count} files into launcher storage."),
    })
}

#[tauri::command]
async fn delete_game_data(app: AppHandle) -> Result<AppSettings, String> {
    let managed = app_data_root(&app)?.join("_unpacked");
    tokio::task::spawn_blocking(move || {
        if managed.exists() {
            std::fs::remove_dir_all(&managed)
                .map_err(|e| format!("Failed to delete {}: {e}", managed.display()))?;
        }
        Ok::<(), String>(())
    })
    .await
    .map_err(|e| format!("Delete task failed: {e}"))??;

    let mut settings = load_settings(app.clone()).await?;
    settings.game_data_path.clear();
    save_settings(app, settings).await
}

#[tauri::command]
async fn clear_shader_cache(app: AppHandle) -> Result<CacheClearResult, String> {
    let data_root = app_data_root(&app)?;
    let exe_dir = locate_game_executable().and_then(|p| p.parent().map(|d| d.to_path_buf()));

    tokio::task::spawn_blocking(move || {
        let mut cache_dirs = vec![
            data_root.join("cache"),
            data_root.join("shadercache"),
            data_root.join("vk_cache"),
        ];
        if let Some(dir) = exe_dir {
            cache_dirs.push(dir.join("cache"));
            cache_dirs.push(dir.join("shadercache"));
            cache_dirs.push(dir.join("vk_cache"));
        }

        let mut deleted_files = 0usize;
        let mut freed_bytes = 0u64;

        for dir in cache_dirs {
            if !dir.is_dir() {
                continue;
            }
            let (f, b) = count_dir_stats(&dir);
            if std::fs::remove_dir_all(&dir).is_ok() {
                let _ = std::fs::create_dir_all(&dir);
                deleted_files += f;
                freed_bytes = freed_bytes.saturating_add(b);
            }
        }

        CacheClearResult {
            deleted_files,
            freed_bytes,
        }
    })
    .await
    .map_err(|e| format!("Cache clear task failed: {e}"))
}

#[tauri::command]
async fn get_game_status(state: State<'_, LauncherState>) -> Result<GameStatusEvent, String> {
    let guard = state.game.lock().await;
    Ok(GameStatusEvent {
        running: guard.running,
        pid: guard.pid,
        exit_code: None,
        message: guard.last_message.clone(),
    })
}

struct LaunchFlagGuard {
    armed: bool,
}

impl LaunchFlagGuard {
    fn try_acquire() -> Result<Self, String> {
        if GAME_LAUNCH_ACTIVE
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
            .is_err()
        {
            return Err("Sonic the Fighters is already starting or running.".to_string());
        }
        Ok(Self { armed: true })
    }

    fn disarm(&mut self) {
        self.armed = false;
    }
}

impl Drop for LaunchFlagGuard {
    fn drop(&mut self) {
        if self.armed {
            GAME_LAUNCH_ACTIVE.store(false, Ordering::SeqCst);
        }
    }
}

#[tauri::command]
async fn launch_game(
    app: AppHandle,
    state: State<'_, LauncherState>,
) -> Result<GameStatusEvent, String> {
    let mut launch_guard = LaunchFlagGuard::try_acquire()?;
    {
        let guard = state.game.lock().await;
        if guard.running {
            return Err("Sonic the Fighters is already running.".to_string());
        }
    }

    let settings = load_settings(app.clone()).await?;
    let validation = validate_game_dir(settings.game_data_path.clone()).await?;
    if !validation.valid {
        return Err("Game data folder is missing or invalid. Please select your _unpacked folder in Settings → Data.".to_string());
    }

    let exe_path = locate_game_executable().ok_or_else(|| {
        "Could not locate stf_xbla.exe. Build the PC Release target (cmake --build --preset win-amd64-release) or place stf_xbla.exe beside the launcher.".to_string()
    })?;

    let data_root = app_data_root(&app)?;
    let user_root = data_root.join("user");
    let cache_root = data_root.join("cache");
    tokio::fs::create_dir_all(&user_root)
        .await
        .map_err(|e| format!("Failed to create user directory: {e}"))?;
    tokio::fs::create_dir_all(&cache_root)
        .await
        .map_err(|e| format!("Failed to create cache directory: {e}"))?;

    let (guest_w, guest_h) = resolution_dims(&settings.guest_resolution);
    let force_1x_msaa = settings.msaa_mode == "1x";
    let present_letterbox = settings.screen_mode != "fullscreen";

    // Pass ONLY standard ReXGlue desktop CLI flags so both stock and newly rebuilt
    // stf_xbla.exe binaries accept the command line cleanly without unknown-setting errors.
    let args = vec![
        format!("--title.game_root={}", validation.resolved_path),
        format!("--app.root={}", data_root.to_string_lossy()),
        format!("--app.user_root={}", user_root.to_string_lossy()),
        format!("--app.cache_root={}", cache_root.to_string_lossy()),
        "--gpu.driver=vulkan".to_string(),
        format!("--gpu.xenos.present_letterbox={present_letterbox}"),
        format!("--ui.fullscreen={}", settings.window_fullscreen),
        "--ui.fullscreen_exclusive=false".to_string(),
        "--log.level=error".to_string(),
    ];

    let mut cmd = tokio::process::Command::new(&exe_path);
    cmd.args(&args);
    cmd.env("DISABLE_LAYER_NV_OPTIMUS_1", "1");
    // Pass custom STF overrides via environment variables (read by stf::GetLaunchOverrides()
    // and stf::FilterDesktopLaunchArgs()).
    cmd.env("STF_GUEST_WIDTH", guest_w.to_string());
    cmd.env("STF_GUEST_HEIGHT", guest_h.to_string());
    cmd.env("STF_FORCE_1X_MSAA", if force_1x_msaa { "1" } else { "0" });
    cmd.env(
        "STF_SKIP_INTRO_LOGOS",
        if settings.skip_intro_logos { "1" } else { "0" },
    );
    cmd.env("STF_SCREEN_MODE", &settings.screen_mode);
    cmd.env(
        "STF_WINDOW_FULLSCREEN",
        if settings.window_fullscreen { "1" } else { "0" },
    );
    if let Some(exe_dir) = exe_path.parent() {
        cmd.current_dir(exe_dir);
    }

    let mut child = cmd
        .spawn()
        .map_err(|e| format!("Failed to launch {}: {e}", exe_path.display()))?;
    launch_guard.disarm();
    let pid = child.id();

    let started = GameStatusEvent {
        running: true,
        pid,
        exit_code: None,
        message: format!("Running Sonic the Fighters ({guest_w}×{guest_h})"),
    };

    {
        let mut guard = state.game.lock().await;
        guard.running = true;
        guard.pid = pid;
        guard.last_message = started.message.clone();
    }
    let _ = app.emit("game-status", started.clone());

    let game_state = state.game.clone();
    let app_handle = app.clone();
    tauri::async_runtime::spawn(async move {
        let exit_result = child.wait().await;
        let (exit_code, msg) = match exit_result {
            Ok(status) => {
                let code = status.code();
                let label = match code {
                    Some(0) => "Game exited cleanly.".to_string(),
                    Some(c) => format!("Game exited with code {c}."),
                    None => "Game process terminated.".to_string(),
                };
                (code, label)
            }
            Err(e) => (None, format!("Error waiting for game process: {e}")),
        };

        let ended = GameStatusEvent {
            running: false,
            pid: None,
            exit_code,
            message: msg.clone(),
        };
        {
            let mut guard = game_state.lock().await;
            guard.running = false;
            guard.pid = None;
            guard.last_message = msg;
        }
        GAME_LAUNCH_ACTIVE.store(false, Ordering::SeqCst);
        let _ = app_handle.emit("game-status", ended);
    });

    Ok(started)
}

#[tauri::command]
async fn list_mods(app: AppHandle) -> Result<ModsListing, String> {
    let mods_dir = app_data_root(&app)?.join("mods");
    tokio::fs::create_dir_all(&mods_dir)
        .await
        .map_err(|e| format!("Failed to create mods directory: {e}"))?;

    let mods_dir_str = mods_dir.to_string_lossy().to_string();
    let mods = tokio::task::spawn_blocking(move || {
        let mut found = Vec::new();
        let Ok(entries) = std::fs::read_dir(&mods_dir) else {
            return found;
        };
        for entry in entries.flatten() {
            let path = entry.path();
            if !path.is_dir() {
                continue;
            }
            let manifest = path.join("mod.json");
            let folder_name = entry.file_name().to_string_lossy().to_string();
            if manifest.is_file() {
                if let Ok(text) = std::fs::read_to_string(&manifest) {
                    if let Ok(val) = serde_json::from_str::<serde_json::Value>(&text) {
                        found.push(ModEntry {
                            id: val
                                .get("id")
                                .and_then(|v| v.as_str())
                                .unwrap_or(&folder_name)
                                .to_string(),
                            name: val
                                .get("name")
                                .and_then(|v| v.as_str())
                                .unwrap_or(&folder_name)
                                .to_string(),
                            version: val
                                .get("version")
                                .and_then(|v| v.as_str())
                                .unwrap_or("0.1.0")
                                .to_string(),
                            author: val
                                .get("author")
                                .and_then(|v| v.as_str())
                                .unwrap_or("Community")
                                .to_string(),
                            description: val
                                .get("description")
                                .and_then(|v| v.as_str())
                                .unwrap_or("")
                                .to_string(),
                            path: path.to_string_lossy().to_string(),
                        });
                        continue;
                    }
                }
            }
            found.push(ModEntry {
                id: folder_name.clone(),
                name: folder_name,
                version: "—".to_string(),
                author: "Unpacked Folder".to_string(),
                description: "No mod.json manifest detected yet.".to_string(),
                path: path.to_string_lossy().to_string(),
            });
        }
        found.sort_by(|a, b| a.name.to_lowercase().cmp(&b.name.to_lowercase()));
        found
    })
    .await
    .map_err(|e| format!("Mod scan failed: {e}"))?;

    Ok(ModsListing {
        mods_dir: mods_dir_str,
        mods,
    })
}

#[tauri::command]
async fn open_mods_folder(app: AppHandle) -> Result<String, String> {
    let mods_dir = app_data_root(&app)?.join("mods");
    tokio::fs::create_dir_all(&mods_dir)
        .await
        .map_err(|e| format!("Failed to create mods directory: {e}"))?;

    #[cfg(target_os = "windows")]
    {
        tokio::process::Command::new("explorer")
            .arg(&mods_dir)
            .spawn()
            .map_err(|e| format!("Failed to open Explorer: {e}"))?;
    }
    #[cfg(target_os = "macos")]
    {
        tokio::process::Command::new("open")
            .arg(&mods_dir)
            .spawn()
            .map_err(|e| format!("Failed to open Finder: {e}"))?;
    }
    #[cfg(all(unix, not(target_os = "macos")))]
    {
        tokio::process::Command::new("xdg-open")
            .arg(&mods_dir)
            .spawn()
            .map_err(|e| format!("Failed to open file manager: {e}"))?;
    }

    Ok(mods_dir.to_string_lossy().to_string())
}

fn parse_semver(raw: &str) -> (u64, u64, u64) {
    let stripped = raw
        .trim()
        .trim_start_matches(['v', 'V'])
        .split(['-', '+'])
        .next()
        .unwrap_or("0.0.0");
    let mut parts = stripped.split('.');
    let major = parts.next().and_then(|s| s.parse().ok()).unwrap_or(0);
    let minor = parts.next().and_then(|s| s.parse().ok()).unwrap_or(0);
    let patch = parts.next().and_then(|s| s.parse().ok()).unwrap_or(0);
    (major, minor, patch)
}

#[tauri::command]
async fn check_for_updates() -> Result<UpdateCheckResult, String> {
    let current_version = env!("CARGO_PKG_VERSION").to_string();
    let endpoint = format!("https://api.github.com/repos/{GITHUB_REPO}/releases/latest");

    let client = match reqwest::Client::builder()
        .user_agent(LAUNCHER_USER_AGENT)
        .redirect(reqwest::redirect::Policy::limited(10))
        .timeout(Duration::from_secs(5))
        .build()
    {
        Ok(c) => c,
        Err(e) => {
            return Ok(UpdateCheckResult {
                current_version: current_version.clone(),
                latest_version: current_version,
                update_available: false,
                release_name: String::new(),
                release_notes: String::new(),
                html_url: String::new(),
                asset_name: String::new(),
                download_url: String::new(),
                asset_size_bytes: 0,
                error_message: Some(format!("HTTP client error: {e}")),
            });
        }
    };

    let resp = match client
        .get(&endpoint)
        .header(reqwest::header::ACCEPT, "application/vnd.github+json")
        .send()
        .await
    {
        Ok(r) => r,
        Err(e) => {
            return Ok(UpdateCheckResult {
                current_version: current_version.clone(),
                latest_version: current_version,
                update_available: false,
                release_name: String::new(),
                release_notes: String::new(),
                html_url: String::new(),
                asset_name: String::new(),
                download_url: String::new(),
                asset_size_bytes: 0,
                error_message: Some(format!("Network error: {e}")),
            });
        }
    };

    if resp.status() == reqwest::StatusCode::NOT_FOUND {
        return Ok(UpdateCheckResult {
            current_version: current_version.clone(),
            latest_version: current_version,
            update_available: false,
            release_name: String::new(),
            release_notes: String::new(),
            html_url: String::new(),
            asset_name: String::new(),
            download_url: String::new(),
            asset_size_bytes: 0,
            error_message: None,
        });
    }

    if !resp.status().is_success() {
        return Ok(UpdateCheckResult {
            current_version: current_version.clone(),
            latest_version: current_version,
            update_available: false,
            release_name: String::new(),
            release_notes: String::new(),
            html_url: String::new(),
            asset_name: String::new(),
            download_url: String::new(),
            asset_size_bytes: 0,
            error_message: Some(format!("HTTP {} from update server", resp.status())),
        });
    }

    let json: serde_json::Value = match resp.json().await {
        Ok(v) => v,
        Err(e) => {
            return Ok(UpdateCheckResult {
                current_version: current_version.clone(),
                latest_version: current_version,
                update_available: false,
                release_name: String::new(),
                release_notes: String::new(),
                html_url: String::new(),
                asset_name: String::new(),
                download_url: String::new(),
                asset_size_bytes: 0,
                error_message: Some(format!("Invalid release JSON: {e}")),
            });
        }
    };

    let tag_raw = json
        .get("tag_name")
        .and_then(|v| v.as_str())
        .filter(|s| !s.trim().is_empty())
        .or_else(|| json.get("name").and_then(|v| v.as_str()))
        .unwrap_or(&current_version);
    let latest_version = tag_raw
        .trim()
        .trim_start_matches(['v', 'V'])
        .to_string();
    let release_name = json
        .get("name")
        .and_then(|v| v.as_str())
        .unwrap_or(tag_raw)
        .to_string();
    let release_notes = json
        .get("body")
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let html_url = json
        .get("html_url")
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();

    let mut matched_asset: Option<(String, String, u64)> = None;
    let mut fallback_asset: Option<(String, String, u64)> = None;
    if let Some(assets) = json.get("assets").and_then(|v| v.as_array()) {
        for asset in assets {
            let name = asset
                .get("name")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string();
            let url = asset
                .get("browser_download_url")
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .to_string();
            let size = asset.get("size").and_then(|v| v.as_u64()).unwrap_or(0);
            if url.is_empty() {
                continue;
            }
            let lower = name.to_lowercase();
            let is_win_ext = lower.ends_with(".exe") || lower.ends_with(".zip");
            if is_win_ext
                && (lower.contains("win") || lower.contains("windows") || lower.contains("pc"))
            {
                matched_asset = Some((name, url, size));
                break;
            }
            if is_win_ext && fallback_asset.is_none() {
                fallback_asset = Some((name, url, size));
            }
        }
    }

    let (asset_name, download_url, asset_size_bytes) =
        matched_asset.or(fallback_asset).unwrap_or_default();
    let update_available = parse_semver(&latest_version) > parse_semver(&current_version);

    Ok(UpdateCheckResult {
        current_version,
        latest_version,
        update_available,
        release_name,
        release_notes,
        html_url,
        asset_name,
        download_url,
        asset_size_bytes,
        error_message: None,
    })
}

#[tauri::command]
async fn download_update(
    app: AppHandle,
    download_url: String,
    file_name: String,
) -> Result<UpdateDownloadResult, String> {
    let updates_dir = app_data_root(&app)?.join("updates");
    tokio::fs::create_dir_all(&updates_dir)
        .await
        .map_err(|e| format!("Failed to create updates directory: {e}"))?;

    let safe_name: String = file_name
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == '.' || c == '-' || c == '_' {
                c
            } else {
                '_'
            }
        })
        .collect();
    let final_name = if safe_name.is_empty() {
        "SonicTheFighters-update.zip".to_string()
    } else {
        safe_name
    };
    let target_path = updates_dir.join(&final_name);
    let temp_path = updates_dir.join(format!("{final_name}.part"));

    let client = reqwest::Client::builder()
        .user_agent(LAUNCHER_USER_AGENT)
        .redirect(reqwest::redirect::Policy::limited(10))
        .timeout(Duration::from_secs(120))
        .build()
        .map_err(|e| format!("Failed to build HTTP client: {e}"))?;

    let resp = client
        .get(&download_url)
        .header(reqwest::header::ACCEPT, "application/octet-stream")
        .send()
        .await
        .map_err(|e| format!("Download request failed: {e}"))?;

    if !resp.status().is_success() {
        return Err(format!("Download failed with HTTP {}", resp.status()));
    }

    let total_bytes = resp.content_length().unwrap_or(0);
    let mut file = tokio::fs::File::create(&temp_path)
        .await
        .map_err(|e| format!("Failed to create {}: {e}", temp_path.display()))?;

    let mut downloaded_bytes: u64 = 0;
    let mut last_percent: u8 = 0;
    let mut stream = resp.bytes_stream();
    while let Some(chunk) = stream.next().await {
        let bytes = chunk.map_err(|e| format!("Stream read error: {e}"))?;
        file.write_all(&bytes)
            .await
            .map_err(|e| format!("File write error: {e}"))?;
        downloaded_bytes = downloaded_bytes.saturating_add(bytes.len() as u64);
        let pct = if total_bytes > 0 {
            ((downloaded_bytes * 100) / total_bytes).min(100) as u8
        } else {
            0
        };
        if pct != last_percent || total_bytes == 0 {
            last_percent = pct;
            let _ = app.emit(
                "update-progress",
                UpdateProgressEvent {
                    percent: pct,
                    downloaded_bytes,
                    total_bytes,
                },
            );
        }
    }
    file.flush()
        .await
        .map_err(|e| format!("Failed to flush update file: {e}"))?;
    drop(file);

    if downloaded_bytes == 0 {
        let _ = tokio::fs::remove_file(&temp_path).await;
        return Err("Downloaded update file is empty.".to_string());
    }

    if target_path.exists() {
        let _ = tokio::fs::remove_file(&target_path).await;
    }
    tokio::fs::rename(&temp_path, &target_path)
        .await
        .map_err(|e| format!("Failed to finalize {}: {e}", target_path.display()))?;

    let _ = app.emit(
        "update-progress",
        UpdateProgressEvent {
            percent: 100,
            downloaded_bytes,
            total_bytes: total_bytes.max(downloaded_bytes),
        },
    );

    Ok(UpdateDownloadResult {
        file_path: target_path.to_string_lossy().to_string(),
        file_name: final_name,
        bytes: downloaded_bytes,
    })
}

#[tauri::command]
async fn open_downloaded_update(file_path: String) -> Result<(), String> {
    let path = PathBuf::from(&file_path);
    if !path.is_file() {
        return Err(format!("Update file not found: {}", path.display()));
    }

    #[cfg(target_os = "windows")]
    {
        let is_exe = path
            .extension()
            .and_then(|e| e.to_str())
            .is_some_and(|e| e.eq_ignore_ascii_case("exe"));
        if is_exe {
            tokio::process::Command::new(&path)
                .spawn()
                .map_err(|e| format!("Failed to launch installer: {e}"))?;
        } else {
            tokio::process::Command::new("explorer")
                .arg(format!("/select,{}", path.display()))
                .spawn()
                .map_err(|e| format!("Failed to open Explorer: {e}"))?;
        }
    }
    #[cfg(target_os = "macos")]
    {
        tokio::process::Command::new("open")
            .arg("-R")
            .arg(&path)
            .spawn()
            .map_err(|e| format!("Failed to open Finder: {e}"))?;
    }
    #[cfg(all(unix, not(target_os = "macos")))]
    {
        if let Some(parent) = path.parent() {
            tokio::process::Command::new("xdg-open")
                .arg(parent)
                .spawn()
                .map_err(|e| format!("Failed to open file manager: {e}"))?;
        }
    }

    Ok(())
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .manage(LauncherState::default())
        .invoke_handler(tauri::generate_handler![
            load_settings,
            save_settings,
            validate_game_dir,
            import_game_dir,
            delete_game_data,
            clear_shader_cache,
            launch_game,
            get_game_status,
            list_mods,
            open_mods_folder,
            check_for_updates,
            download_update,
            open_downloaded_update,
        ])
        .run(tauri::generate_context!())
        .expect("error while running Sonic the Fighters PC Launcher");
}
