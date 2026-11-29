import React, { useCallback, useEffect, useRef, useState } from "react";
import launcherBg from "./assets/launcher_bg.jpg";
import launcherLogo from "./assets/launcher_logo.png";
import {
  checkForUpdates,
  clearShaderCache,
  confirmAction,
  deleteGameData,
  downloadUpdate,
  formatBytes,
  getGameStatus,
  importGameDir,
  launchGame,
  listMods,
  loadSettings,
  onGameStatus,
  onUpdateProgress,
  openDownloadedUpdate,
  openModsFolder,
  pickGameFolder,
  saveSettings,
  validateGameDir,
} from "./api";
import {
  FolderIcon,
  HomeIcon,
  ModsIcon,
  MultiplayerIcon,
  PlayTriangleIcon,
  SettingsIcon,
} from "./components/Icons";
import {
  DEFAULT_SETTINGS,
  type AppSettings,
  type GameDirValidation,
  type GameStatusEvent,
  type GuestResolution,
  type ModsListing,
  type MsaaMode,
  type PageId,
  type ScreenMode,
  type SettingsTabId,
  type UpdateCheckResult,
  type UpdateDownloadResult,
} from "./types";

const SCREEN_MODE_OPTIONS: { value: ScreenMode; label: string; sub: string }[] = [
  { value: "original", label: "4:3 ORIGINAL", sub: "Original 4:3 + borders" },
  { value: "wide16_9", label: "16:9 WIDE", sub: "No blue borders" },
  { value: "fullscreen", label: "FULLSCREEN", sub: "Edge-to-edge display" },
];

const RESOLUTION_OPTIONS: { value: GuestResolution; label: string; sub: string }[] = [
  { value: "480p", label: "480p FAST", sub: "800×480 (1–2 Bands)" },
  { value: "720p", label: "720p BALANCED", sub: "1280×720 (1–3 Bands)" },
  { value: "1080p", label: "1080p ULTRA", sub: "1920×1080 (2–7 Bands)" },
];

const MSAA_OPTIONS: { value: MsaaMode; label: string; sub: string }[] = [
  { value: "game", label: "GAME DEFAULT (4x)", sub: "Crisp arcade anti-aliasing" },
  { value: "1x", label: "1x OFF (FAST)", sub: "Best for older / iGPU PCs" },
];

export default function App() {
  const [settings, setSettings] = useState<AppSettings>(DEFAULT_SETTINGS);
  const [ready, setReady] = useState(false);
  const [activePage, setActivePage] = useState<PageId>("home");
  const [settingsTab, setSettingsTab] = useState<SettingsTabId>("video");

  const [gameValidation, setGameValidation] = useState<GameDirValidation | null>(null);
  const [gameStatus, setGameStatus] = useState<GameStatusEvent>({
    running: false,
    pid: null,
    exitCode: null,
    message: "",
  });
  const [modsListing, setModsListing] = useState<ModsListing | null>(null);

  const [busyMessage, setBusyMessage] = useState<string | null>(null);
  const [toast, setToast] = useState<{ text: string; isError: boolean } | null>(null);
  const [launchingGame, setLaunchingGame] = useState(false);
  const launchingRef = useRef(false);
  const [updateCheck, setUpdateCheck] = useState<UpdateCheckResult | null>(null);
  const [checkingUpdate, setCheckingUpdate] = useState(false);
  const [downloadingUpdate, setDownloadingUpdate] = useState(false);
  const [downloadProgress, setDownloadProgress] = useState(0);
  const [downloadedUpdate, setDownloadedUpdate] = useState<UpdateDownloadResult | null>(null);

  const showToast = useCallback((text: string, isError = false) => {
    setToast({ text, isError });
  }, []);

  const refreshValidation = useCallback(async (path: string) => {
    try {
      const res = await validateGameDir(path);
      setGameValidation(res);
      return res;
    } catch {
      setGameValidation(null);
      return null;
    }
  }, []);

  const refreshMods = useCallback(async () => {
    try {
      const listing = await listMods();
      setModsListing(listing);
    } catch {
      // Ignore outside Tauri runtime
    }
  }, []);

  useEffect(() => {
    let active = true;
    let unlisten: (() => void) | undefined;
    let unlistenProgress: (() => void) | undefined;

    (async () => {
      try {
        const [loaded, status] = await Promise.all([loadSettings(), getGameStatus()]);
        if (!active) return;
        setSettings(loaded);
        setGameStatus(status);
        await refreshValidation(loaded.gameDataPath);

        // Silent startup update check (5s timeout, never surfaces offline errors)
        void checkForUpdates().then((res) => {
          if (!active || res.errorMessage) return;
          setUpdateCheck(res);
        });
      } catch {
        // Browser preview fallback
      } finally {
        if (active) setReady(true);
      }

      try {
        unlistenProgress = await onUpdateProgress((ev) => {
          if (!active) return;
          setDownloadProgress(ev.percent);
        });
      } catch {
        // Ignore outside Tauri runtime
      }

      try {
        unlisten = await onGameStatus((ev) => {
          if (!active) return;
          setGameStatus(ev);
          if (!ev.running) {
            launchingRef.current = false;
            setLaunchingGame(false);
          }
          if (!ev.running && ev.exitCode && ev.exitCode !== 0) {
            showToast(ev.message, true);
          }
        });
      } catch {
        // Ignore outside Tauri runtime
      }
    })();

    return () => {
      active = false;
      if (unlisten) unlisten();
      if (unlistenProgress) unlistenProgress();
    };
  }, [refreshValidation, showToast]);

  useEffect(() => {
    if (activePage === "mods") {
      void refreshMods();
    }
  }, [activePage, refreshMods]);

  const updateSettings = useCallback(
    async (patch: Partial<AppSettings>) => {
      const next = { ...settings, ...patch };
      setSettings(next);
      try {
        await saveSettings(next);
      } catch (e) {
        showToast(`Failed to save settings: ${String(e)}`, true);
      }
    },
    [settings, showToast]
  );

  const handleSelectGameFolder = useCallback(
    async (copyIntoAppData: boolean) => {
      try {
        const picked = await pickGameFolder();
        if (!picked) return;
        setToast(null);

        if (copyIntoAppData) {
          setBusyMessage("Copying Sonic the Fighters game files...");
          const imported = await importGameDir(picked);
          const refreshed = await loadSettings();
          setSettings(refreshed);
          setGameValidation(imported);
          showToast(imported.message);
        } else {
          setBusyMessage("Validating selected folder...");
          const validated = await validateGameDir(picked);
          setGameValidation(validated);
          if (!validated.valid) {
            showToast(validated.message, true);
            return;
          }
          await updateSettings({
            gameDataPath: validated.resolvedPath,
            onboardingCompleted: true,
          });
          showToast(`Game folder ready (${validated.fileCount} files).`);
        }
      } catch (e) {
        showToast(String(e), true);
      } finally {
        setBusyMessage(null);
      }
    },
    [showToast, updateSettings]
  );

  const handleSkipOnboarding = useCallback(async () => {
    setToast(null);
    await updateSettings({ onboardingCompleted: true });
  }, [updateSettings]);

  const handlePlay = useCallback(async () => {
    if (launchingRef.current || launchingGame || gameStatus.running) {
      return;
    }
    setToast(null);
    if (!gameValidation?.valid) {
      setActivePage("settings");
      setSettingsTab("data");
      showToast("Select your _unpacked game folder containing default.xex to play.", true);
      return;
    }

    launchingRef.current = true;
    setLaunchingGame(true);
    try {
      const status = await launchGame();
      setGameStatus(status);
    } catch (e) {
      launchingRef.current = false;
      setLaunchingGame(false);
      showToast(String(e), true);
    }
  }, [gameStatus.running, gameValidation, launchingGame, showToast]);

  const handleClearCache = useCallback(async () => {
    try {
      setBusyMessage("Clearing Vulkan shader cache...");
      const res = await clearShaderCache();
      showToast(
        res.deletedFiles > 0
          ? `Cleared ${res.deletedFiles} cached file(s) (${formatBytes(res.freedBytes)}).`
          : "Shader cache is already clean."
      );
    } catch (e) {
      showToast(String(e), true);
    } finally {
      setBusyMessage(null);
    }
  }, [showToast]);

  const handleDeleteGameData = useCallback(async () => {
    const ok = await confirmAction(
      "Delete Game Data",
      "Remove the configured game data path and delete any launcher-imported _unpacked files?"
    );
    if (!ok) return;
    try {
      setBusyMessage("Removing game data...");
      const updated = await deleteGameData();
      setSettings(updated);
      await refreshValidation("");
      showToast("Game data removed.");
    } catch (e) {
      showToast(String(e), true);
    } finally {
      setBusyMessage(null);
    }
  }, [refreshValidation, showToast]);

  const handleResetDefaults = useCallback(async () => {
    const preservedPath = settings.gameDataPath;
    const preservedOnboarding = settings.onboardingCompleted;
    await updateSettings({
      ...DEFAULT_SETTINGS,
      gameDataPath: preservedPath,
      onboardingCompleted: preservedOnboarding,
    });
    showToast("Video and general settings reset to defaults.");
  }, [settings.gameDataPath, settings.onboardingCompleted, showToast, updateSettings]);

  const handleOpenModsFolder = useCallback(async () => {
    try {
      await openModsFolder();
      await refreshMods();
    } catch (e) {
      showToast(String(e), true);
    }
  }, [refreshMods, showToast]);

  const showOnboarding = ready && !settings.onboardingCompleted && !gameValidation?.valid;

  const topNavItems: { id: PageId; label: string; icon: React.ReactNode }[] = [
    { id: "home", label: "Home", icon: <HomeIcon size={23} /> },
    { id: "mods", label: "Mods", icon: <ModsIcon size={23} /> },
    { id: "multiplayer", label: "Multiplayer", icon: <MultiplayerIcon size={23} /> },
  ];

  return (
    <div className="app-root">
      {/* SEGA Y2K × Frutiger Aero Layered Backdrop */}
      <div className="backdrop-image" style={{ backgroundImage: `url(${launcherBg})` }} />
      <div className="backdrop-cobalt-vignette" />
      <div className="backdrop-wii-scanlines" />
      <div className="backdrop-sega-grid" />

      {/* Curved Metallic Silver-Blue SEGA Y2K Swoosh / Arc Framing */}
      <svg
        className="y2k-swoosh-svg"
        viewBox="0 0 1080 640"
        preserveAspectRatio="none"
        aria-hidden="true"
      >
        <defs>
          <linearGradient id="segaArcStroke" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="#ffffff" stopOpacity="0.62" />
            <stop offset="42%" stopColor="#5ee8ff" stopOpacity="0.52" />
            <stop offset="100%" stopColor="#0d58d4" stopOpacity="0.18" />
          </linearGradient>
          <linearGradient id="segaArcFill" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="#1b74ff" stopOpacity="0.24" />
            <stop offset="55%" stopColor="#083284" stopOpacity="0.44" />
            <stop offset="100%" stopColor="#04184a" stopOpacity="0.68" />
          </linearGradient>
          <linearGradient id="segaQuillGloss" x1="0%" y1="0%" x2="100%" y2="0%">
            <stop offset="0%" stopColor="#ffffff" stopOpacity="0.48" />
            <stop offset="50%" stopColor="#48e8ff" stopOpacity="0.28" />
            <stop offset="100%" stopColor="#0e56c4" stopOpacity="0" />
          </linearGradient>
        </defs>

        {/* Sweeping right hero metallic-cobalt glass panel arc */}
        <path
          d="M 628 0 C 556 175, 548 455, 650 640 L 1080 640 L 1080 0 Z"
          fill="url(#segaArcFill)"
        />
        <path
          d="M 628 0 C 556 175, 548 455, 650 640"
          fill="none"
          stroke="url(#segaArcStroke)"
          strokeWidth="2.4"
        />
        {/* Secondary Sonic-quill metallic highlight swoosh */}
        <path
          d="M 652 0 C 584 178, 578 452, 678 640"
          fill="none"
          stroke="rgba(168, 238, 255, 0.22)"
          strokeWidth="1.2"
        />
        {/* Top chrome horizon swoosh */}
        <path
          d="M 72 0 L 1080 0 L 1080 14 C 820 34, 420 26, 72 8 Z"
          fill="url(#segaQuillGloss)"
          opacity="0.45"
        />
      </svg>

      {/* Left Icon-Only Aqua-Glass Sidebar Rail (Top: Home/Mods/Multiplayer, Bottom: Settings) */}
      <nav className="sidebar-rail" aria-label="Launcher navigation">
        <div className="rail-top-group">
          {topNavItems.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`rail-btn ${activePage === item.id ? "active" : ""}`}
              aria-label={item.label}
              onClick={() => {
                setToast(null);
                setActivePage(item.id);
              }}
            >
              {item.icon}
              <span className="rail-tooltip">{item.label}</span>
            </button>
          ))}
        </div>

        <div className="rail-bottom-group">
          <button
            type="button"
            className={`rail-btn ${activePage === "settings" ? "active" : ""}`}
            aria-label="Settings"
            onClick={() => {
              setToast(null);
              setActivePage("settings");
            }}
          >
            <SettingsIcon size={23} />
            <span className="rail-tooltip">Settings</span>
          </button>
        </div>
      </nav>

      {/* Main Content Area */}
      <main className="main-stage">
        {activePage === "home" && (
          <>
            <section className="home-stage">
              {/* Left 52%: Open unobstructed Sonic character collage artwork */}
              <div className="home-art-window" />

              {/* Right 48%: Hero Logo + Glossy Amber-Gold PLAY Button */}
              <div className="home-hero-right">
                <div className="logo-wrap">
                  <img
                    src={launcherLogo}
                    alt="Sonic the Fighters"
                    className="hero-logo"
                    draggable={false}
                  />
                </div>

                <div className="play-cta-wrap">
                  <button
                    type="button"
                    className="btn-play-gold"
                    disabled={launchingGame || gameStatus.running || Boolean(busyMessage)}
                    onClick={() => void handlePlay()}
                  >
                    <PlayTriangleIcon size={21} />
                    <span>
                      {gameStatus.running
                        ? "RUNNING..."
                        : launchingGame
                          ? "LAUNCHING..."
                          : "PLAY"}
                    </span>
                  </button>

                  {(toast || gameStatus.running) && (
                    <div
                      className={`home-status-line ${toast?.isError ? "error" : ""}`}
                      role="status"
                    >
                      {toast ? toast.text : gameStatus.message}
                    </div>
                  )}
                </div>
              </div>
            </section>

            {/* Bottom Centered Floating Version Label */}
            <div className="bottom-version-bar">
              <div className="version-footer">v1.0 • Sonic the Fighters</div>
            </div>
          </>
        )}

        {/* FULL-SCREEN FROSTED COBALT-GLASS WORKSPACE: MODS */}
        {activePage === "mods" && (
          <section className="workspace-shell">
            <div className="workspace-frame">
              <header className="workspace-header">
                <div className="workspace-title-group">
                  <div>
                    <h1 className="workspace-title">MODS</h1>
                    <p className="workspace-subtitle">Community Add-Ons &amp; VFS Asset Overrides</p>
                  </div>
                </div>
                <div className="workspace-header-right">
                  <span className="status-badge soon">MOD LOADER COMING SOON</span>
                  <button
                    type="button"
                    className="btn-aqua-primary"
                    onClick={() => void handleOpenModsFolder()}
                  >
                    <FolderIcon size={16} />
                    <span>OPEN MODS FOLDER</span>
                  </button>
                </div>
              </header>

              <div className="workspace-body">
                {toast && (
                  <div className={`toast-banner ${toast.isError ? "error" : ""}`}>{toast.text}</div>
                )}

                <div className="aero-card">
                  <div className="aero-card-header">
                    <span className="aero-section-title">
                      <span>MODS DIRECTORY</span>
                    </span>
                    <span className="chip-sub">
                      {modsListing ? `${modsListing.mods.length} folder(s) detected` : "Scanning..."}
                    </span>
                  </div>
                  <div className="mono-path">{modsListing?.modsDir || "Loading..."}</div>
                </div>

                <div className="workspace-grid-2">
                  <div className="aero-card">
                    <div className="aero-card-header">
                      <span className="aero-section-title">
                        <span>MOD.JSON MANIFEST FORMAT</span>
                      </span>
                      <span className="chip-sub">VFS v1 Spec</span>
                    </div>
                    <p className="body-copy">
                      Drop unpacked mod folders containing a <code>mod.json</code> manifest into the
                      directory above. Each package declares its ID, author, version, and asset
                      override paths without modifying original <code>_unpacked/</code> files.
                    </p>
                    <div className="feature-pills">
                      <span className="feature-pill">Non-Destructive Overlays</span>
                      <span className="feature-pill">Texture &amp; Stage Swaps</span>
                      <span className="feature-pill">Sound Bank Patches</span>
                    </div>
                  </div>

                  <div className="aero-card">
                    <div className="aero-card-header">
                      <span className="aero-section-title">
                        <span>LOAD ORDER &amp; HOT TOGGLE</span>
                      </span>
                      <span className="chip-sub">Planned</span>
                    </div>
                    <p className="body-copy">
                      Upcoming ReXGlue VFS integration will allow enabling, disabling, and
                      reordering community mods directly from this workspace before launching{" "}
                      <code>stf_xbla.exe</code>.
                    </p>
                    <div className="feature-pills">
                      <span className="feature-pill">Priority Load Order</span>
                      <span className="feature-pill">Conflict Detection</span>
                      <span className="feature-pill">Profile Presets</span>
                    </div>
                  </div>
                </div>

                {modsListing && modsListing.mods.length > 0 && (
                  <div className="aero-card">
                    <div className="aero-card-header">
                      <span className="aero-section-title">
                        <span>INSTALLED MOD FOLDERS ({modsListing.mods.length})</span>
                      </span>
                    </div>
                    <div className="mod-list">
                      {modsListing.mods.map((mod) => (
                        <div key={mod.path} className="mod-item">
                          <div>
                            <div className="chip-title">{mod.name}</div>
                            <div className="chip-sub">
                              {mod.author} • {mod.description || "Ready for VFS loader"}
                            </div>
                          </div>
                          <span className="status-badge soon">v{mod.version}</span>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            </div>
          </section>
        )}

        {/* FULL-SCREEN FROSTED COBALT-GLASS WORKSPACE: MULTIPLAYER (SEGANET) */}
        {activePage === "multiplayer" && (
          <section className="workspace-shell">
            <div className="workspace-frame">
              <header className="workspace-header">
                <div className="workspace-title-group">
                  <div>
                    <h1 className="workspace-title">MULTIPLAYER</h1>
                    <p className="workspace-subtitle">
                      SEGANET Online Versus &amp; Arcade Crossplay
                    </p>
                  </div>
                </div>
                <div className="workspace-header-right">
                  <span className="status-badge soon">COMING SOON</span>
                </div>
              </header>

              <div className="workspace-body">
                <div className="seganet-hero-banner">
                  <div>
                    <div className="seganet-wordmark">
                      SEGA<span>NET</span> ONLINE
                    </div>
                    <p className="body-copy" style={{ marginTop: 6 }}>
                      Online Crossplay powered by <strong>Rust GGRS Rollback Netcode</strong> &amp;
                      a cross-platform <strong>XNet Transport Bridge</strong> for arcade-accurate
                      60 Hz matches between PC and Android fighters.
                    </p>
                  </div>
                  <span className="status-badge soon">ROADMAP</span>
                </div>

                <div className="workspace-grid-2">
                  <div className="aero-card">
                    <div className="aero-card-header">
                      <span className="aero-section-title">
                        <span>GGRS ROLLBACK NETCODE</span>
                      </span>
                    </div>
                    <p className="body-copy">
                      Deterministic frame-state snapshots and instant input prediction keep combos,
                      barriers, and throws responsive even across long-distance connections.
                    </p>
                    <div className="feature-pills">
                      <span className="feature-pill">Locked 60 Hz Simulation</span>
                      <span className="feature-pill">Configurable Input Delay</span>
                      <span className="feature-pill">Live Ping &amp; Jitter HUD</span>
                    </div>
                  </div>

                  <div className="aero-card">
                    <div className="aero-card-header">
                      <span className="aero-section-title">
                        <span>PC ↔ ANDROID CROSSPLAY LOBBIES</span>
                      </span>
                    </div>
                    <p className="body-copy">
                      Host private rooms with short invite codes, join via Direct IP, or spectate
                      tournament sets from desktop and mobile devices on the same protocol.
                    </p>
                    <div className="feature-pills">
                      <span className="feature-pill">Room Codes &amp; Direct IP</span>
                      <span className="feature-pill">Spectator Mode</span>
                      <span className="feature-pill">NAT Hole Punching</span>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </section>
        )}

        {/* FULL-SCREEN FROSTED COBALT-GLASS WORKSPACE: SETTINGS */}
        {activePage === "settings" && (
          <section className="workspace-shell">
            <div className="workspace-frame">
              <header className="workspace-header">
                <div className="workspace-title-group">
                  <div>
                    <h1 className="workspace-title">SETTINGS</h1>
                    <p className="workspace-subtitle">
                      Video, Boot Preferences &amp; Game Data Management
                    </p>
                  </div>
                </div>

                <div className="workspace-header-right">
                  <div className="header-tabs" role="tablist">
                    {(
                      [
                        { id: "video", label: "VIDEO" },
                        { id: "general", label: "GENERAL" },
                        { id: "data", label: "DATA" },
                      ] as { id: SettingsTabId; label: string }[]
                    ).map((tab) => (
                      <button
                        key={tab.id}
                        type="button"
                        role="tab"
                        aria-selected={settingsTab === tab.id}
                        className={`tab-pill ${settingsTab === tab.id ? "active" : ""}`}
                        onClick={() => setSettingsTab(tab.id)}
                      >
                        {tab.label}
                      </button>
                    ))}
                  </div>

                  <span
                    className={`status-badge ${gameValidation?.valid ? "ready" : "missing"}`}
                  >
                    {gameValidation?.valid ? "DATA READY" : "NO DATA"}
                  </span>
                </div>
              </header>

              <div className="workspace-body">
                {busyMessage && <div className="toast-banner">{busyMessage}</div>}
                {toast && (
                  <div className={`toast-banner ${toast.isError ? "error" : ""}`}>{toast.text}</div>
                )}

                {settingsTab === "video" && (
                  <div className="workspace-grid-2">
                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>SCREEN MODE</span>
                        </span>
                      </div>
                      <div className="chips-row cols-3">
                        {SCREEN_MODE_OPTIONS.map((opt) => (
                          <button
                            key={opt.value}
                            type="button"
                            className={`option-chip ${settings.screenMode === opt.value ? "selected" : ""}`}
                            onClick={() => void updateSettings({ screenMode: opt.value })}
                          >
                            <span className="chip-title">{opt.label}</span>
                            <span className="chip-sub">{opt.sub}</span>
                          </button>
                        ))}
                      </div>
                    </div>

                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>GUEST GAME RESOLUTION</span>
                        </span>
                      </div>
                      <div className="chips-row cols-3">
                        {RESOLUTION_OPTIONS.map((opt) => (
                          <button
                            key={opt.value}
                            type="button"
                            className={`option-chip ${settings.guestResolution === opt.value ? "selected" : ""}`}
                            onClick={() => void updateSettings({ guestResolution: opt.value })}
                          >
                            <span className="chip-title">{opt.label}</span>
                            <span className="chip-sub">{opt.sub}</span>
                          </button>
                        ))}
                      </div>
                    </div>

                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>ANTI-ALIASING (MSAA)</span>
                        </span>
                      </div>
                      <div className="chips-row cols-2">
                        {MSAA_OPTIONS.map((opt) => (
                          <button
                            key={opt.value}
                            type="button"
                            className={`option-chip ${settings.msaaMode === opt.value ? "selected" : ""}`}
                            onClick={() => void updateSettings({ msaaMode: opt.value })}
                          >
                            <span className="chip-title">{opt.label}</span>
                            <span className="chip-sub">{opt.sub}</span>
                          </button>
                        ))}
                      </div>
                    </div>

                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>OFFSCREEN EFFECTS (RTT)</span>
                        </span>
                      </div>
                      <div className="chips-row cols-2">
                        <button
                          type="button"
                          className={`option-chip ${!settings.offscreenRtHalfRes ? "selected" : ""}`}
                          onClick={() => void updateSettings({ offscreenRtHalfRes: false })}
                        >
                          <span className="chip-title">FULL (1.0x)</span>
                          <span className="chip-sub">Original offscreen resolution</span>
                        </button>
                        <button
                          type="button"
                          className={`option-chip ${settings.offscreenRtHalfRes ? "selected" : ""}`}
                          onClick={() => void updateSettings({ offscreenRtHalfRes: true })}
                        >
                          <span className="chip-title">HALF (0.5x)</span>
                          <span className="chip-sub">Lower GPU fillrate load</span>
                        </button>
                      </div>
                    </div>

                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>30 FPS FRAME SKIP</span>
                        </span>
                      </div>
                      <div className="chips-row cols-2">
                        <button
                          type="button"
                          className={`option-chip ${!settings.frameSkip30Fps ? "selected" : ""}`}
                          onClick={() => void updateSettings({ frameSkip30Fps: false })}
                        >
                          <span className="chip-title">OFF</span>
                          <span className="chip-sub">Full 60 FPS presentation</span>
                        </button>
                        <button
                          type="button"
                          className={`option-chip ${settings.frameSkip30Fps ? "selected" : ""}`}
                          onClick={() => void updateSettings({ frameSkip30Fps: true })}
                        >
                          <span className="chip-title">ON</span>
                          <span className="chip-sub">30 FPS display / 60 Hz sim</span>
                        </button>
                      </div>
                    </div>

                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>WINDOW MODE</span>
                        </span>
                      </div>
                      <div className="chips-row cols-2">
                        <button
                          type="button"
                          className={`option-chip ${!settings.windowFullscreen ? "selected" : ""}`}
                          onClick={() => void updateSettings({ windowFullscreen: false })}
                        >
                          <span className="chip-title">WINDOWED</span>
                          <span className="chip-sub">Standard desktop window</span>
                        </button>
                        <button
                          type="button"
                          className={`option-chip ${settings.windowFullscreen ? "selected" : ""}`}
                          onClick={() => void updateSettings({ windowFullscreen: true })}
                        >
                          <span className="chip-title">BORDERLESS FULLSCREEN</span>
                          <span className="chip-sub">Instant Alt+Tab fullscreen</span>
                        </button>
                      </div>
                    </div>
                  </div>
                )}

                {settingsTab === "general" && (
                  <div className="workspace-grid-2">
                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>SKIP INTRO LOGOS</span>
                        </span>
                      </div>
                      <div className="chips-row cols-2">
                        <button
                          type="button"
                          className={`option-chip ${settings.skipIntroLogos ? "selected" : ""}`}
                          onClick={() => void updateSettings({ skipIntroLogos: true })}
                        >
                          <span className="chip-title">ON (FAST BOOT)</span>
                          <span className="chip-sub">Jump straight to Title Screen</span>
                        </button>
                        <button
                          type="button"
                          className={`option-chip ${!settings.skipIntroLogos ? "selected" : ""}`}
                          onClick={() => void updateSettings({ skipIntroLogos: false })}
                        >
                          <span className="chip-title">OFF (ORIGINAL)</span>
                          <span className="chip-sub">Play SEGA &amp; warning screens</span>
                        </button>
                      </div>
                    </div>

                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>RESET PREFERENCES</span>
                        </span>
                      </div>
                      <p className="body-copy">
                        Restore all Video and General settings back to recommended defaults while
                        keeping your configured game data folder intact.
                      </p>
                      <button
                        type="button"
                        className="btn-aqua-secondary"
                        onClick={() => void handleResetDefaults()}
                      >
                        RESET DEFAULTS
                      </button>
                    </div>

                    <div className="aero-card grid-span-2">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>UPDATES (GITHUB RELEASES)</span>
                        </span>
                        <span
                          className={`status-badge ${updateCheck?.updateAvailable ? "ready" : ""}`}
                        >
                          {updateCheck?.updateAvailable
                            ? `v${updateCheck.latestVersion} AVAILABLE`
                            : `v${updateCheck?.currentVersion ?? "1.0"}`}
                        </span>
                      </div>

                      <div className="chips-row cols-2" style={{ alignItems: "center" }}>
                        <div>
                          <div className="chip-title">
                            Current: v{updateCheck?.currentVersion ?? "1.0"}
                            {updateCheck?.latestVersion
                              ? ` • Latest: v${updateCheck.latestVersion}`
                              : ""}
                          </div>
                          <div className="chip-sub">
                            {updateCheck?.errorMessage
                              ? updateCheck.errorMessage
                              : updateCheck?.updateAvailable
                                ? `${updateCheck.releaseName || "New release"} ready to download`
                                : updateCheck
                                  ? "You are on the latest release."
                                  : "Check GitHub Releases for updates."}
                          </div>
                        </div>

                        <div style={{ display: "flex", gap: "8px", justifyContent: "flex-end", flexWrap: "wrap" }}>
                          <button
                            type="button"
                            className="btn-aqua-secondary"
                            disabled={checkingUpdate || downloadingUpdate}
                            onClick={() => {
                              setCheckingUpdate(true);
                              setDownloadedUpdate(null);
                              void checkForUpdates()
                                .then((res) => {
                                  setUpdateCheck(res);
                                  if (res.errorMessage) {
                                    showToast(res.errorMessage, true);
                                  } else if (res.updateAvailable) {
                                    showToast(`Update v${res.latestVersion} available!`);
                                  } else {
                                    showToast(`Up to date (v${res.currentVersion}).`);
                                  }
                                })
                                .catch((e) => showToast(String(e), true))
                                .finally(() => setCheckingUpdate(false));
                            }}
                          >
                            {checkingUpdate ? "CHECKING..." : "CHECK FOR UPDATES"}
                          </button>

                          {updateCheck?.updateAvailable && updateCheck.downloadUrl && !downloadedUpdate && (
                            <button
                              type="button"
                              className="btn-aqua-secondary"
                              disabled={downloadingUpdate}
                              onClick={() => {
                                setDownloadingUpdate(true);
                                setDownloadProgress(0);
                                void downloadUpdate(
                                  updateCheck.downloadUrl,
                                  updateCheck.assetName || "SonicTheFighters-win-update.zip",
                                )
                                  .then((res) => {
                                    setDownloadedUpdate(res);
                                    showToast(`Downloaded ${res.fileName} (${formatBytes(res.bytes)}).`);
                                  })
                                  .catch((e) => showToast(String(e), true))
                                  .finally(() => setDownloadingUpdate(false));
                              }}
                            >
                              {downloadingUpdate
                                ? `DOWNLOADING ${downloadProgress}%`
                                : `DOWNLOAD v${updateCheck.latestVersion}`}
                            </button>
                          )}

                          {downloadedUpdate && (
                            <button
                              type="button"
                              className="btn-aqua-secondary"
                              onClick={() => {
                                void openDownloadedUpdate(downloadedUpdate.filePath).catch((e) =>
                                  showToast(String(e), true),
                                );
                              }}
                            >
                              OPEN / INSTALL UPDATE
                            </button>
                          )}
                        </div>
                      </div>

                      {updateCheck?.releaseNotes && (
                        <p className="body-copy" style={{ marginTop: "8px", whiteSpace: "pre-wrap" }}>
                          {updateCheck.releaseNotes.slice(0, 260)}
                        </p>
                      )}

                      {downloadingUpdate && (
                        <div className="update-progress-track">
                          <div
                            className="update-progress-fill"
                            style={{ width: `${downloadProgress}%` }}
                          />
                        </div>
                      )}
                    </div>
                  </div>
                )}

                {settingsTab === "data" && (
                  <div className="workspace-grid-2">
                    <div className="aero-card grid-span-2">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>GAME DATA FOLDER (_unpacked)</span>
                        </span>
                        <span
                          className={`status-badge ${gameValidation?.valid ? "ready" : "missing"}`}
                        >
                          {gameValidation?.valid ? "DATA READY" : "NOT CONFIGURED"}
                        </span>
                      </div>
                      <div className="mono-path">
                        {settings.gameDataPath || "No folder selected yet."}
                      </div>
                      {gameValidation && (
                        <div className="chip-sub">
                          {gameValidation.valid
                            ? `${gameValidation.fileCount} files • ${formatBytes(gameValidation.totalBytes)}`
                            : gameValidation.message}
                        </div>
                      )}
                    </div>

                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>GAME FILES</span>
                        </span>
                      </div>
                      <button
                        type="button"
                        className="btn-aqua-primary"
                        disabled={Boolean(busyMessage)}
                        onClick={() => void handleSelectGameFolder(false)}
                      >
                        <FolderIcon size={16} />
                        <span>SELECT / CHANGE GAME FOLDER</span>
                      </button>
                      <button
                        type="button"
                        className="btn-aqua-secondary"
                        disabled={Boolean(busyMessage)}
                        onClick={() => void handleSelectGameFolder(true)}
                      >
                        <span>RE-IMPORT / COPY GAME FILES</span>
                      </button>
                    </div>

                    <div className="aero-card">
                      <div className="aero-card-header">
                        <span className="aero-section-title">
                          <span>MAINTENANCE</span>
                        </span>
                      </div>
                      <button
                        type="button"
                        className="btn-aqua-secondary"
                        disabled={Boolean(busyMessage)}
                        onClick={() => void handleClearCache()}
                      >
                        <span>CLEAR SHADER CACHE</span>
                      </button>
                      <button
                        type="button"
                        className="btn-aqua-danger"
                        disabled={Boolean(busyMessage)}
                        onClick={() => void handleDeleteGameData()}
                      >
                        <span>DELETE GAME DATA</span>
                      </button>
                    </div>
                  </div>
                )}
              </div>
            </div>
          </section>
        )}
      </main>

      {/* First-Run Onboarding Overlay (Glossy SEGA Cobalt-Glass) */}
      {showOnboarding && (
        <div className="onboarding-overlay" role="dialog" aria-modal="true">
          <div className="onboarding-card">
            <img
              src={launcherLogo}
              alt="Sonic the Fighters"
              className="onboarding-logo"
              draggable={false}
            />
            <h2 className="onboarding-title">SELECT GAME DATA FOLDER</h2>
            <p className="body-copy">
              Point the launcher to your extracted <strong>Sonic the Fighters XBLA</strong>{" "}
              <code>_unpacked/</code> directory containing <code>default.xex</code> to get started.
            </p>

            {toast && (
              <div
                className={`toast-banner ${toast.isError ? "error" : ""}`}
                style={{ width: "100%" }}
              >
                {toast.text}
              </div>
            )}

            <div className="onboarding-actions">
              <button
                type="button"
                className="btn-onboarding-primary"
                disabled={Boolean(busyMessage)}
                onClick={() => void handleSelectGameFolder(false)}
              >
                <FolderIcon size={18} />
                <span>{busyMessage ? busyMessage.toUpperCase() : "SELECT GAME FOLDER"}</span>
              </button>

              <button
                type="button"
                className="btn-onboarding-skip"
                disabled={Boolean(busyMessage)}
                onClick={() => void handleSkipOnboarding()}
              >
                SKIP
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
