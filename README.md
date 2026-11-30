# Sonic the Fighters - PC and Android Static Recompilation (v1.0)

> [!IMPORTANT]
> **Legal Disclaimer:** This repository contains **zero** copyrighted SEGA assets, ROMs, or game data. To play or build from source, you must supply your own legally obtained Xbox 360 XBLA copy of *Sonic the Fighters* (Title ID `5841129E`) and unpack it into an `_unpacked/` folder containing `default.xex`.

A cross-platform static PowerPC-to-C++ recompilation of *Sonic the Fighters* (Xbox 360 XBLA / Model 2 Collection) for **Windows/Linux PC** and **Android (`arm64-v8a`)**, powered by **ReXGlue SDK `0.11.0`** and Vulkan hardware acceleration.

---

## Key Features (v1.0)

### Cross-Platform Support
- **Desktop PC (Windows / Linux):** Native `amd64` and `arm64` Vulkan builds (`stf_xbla.exe` / `stf_xbla`) with Windows `1 ms` scheduler timer resolution, `HIGH_PRIORITY_CLASS` frame-pacing, and `SwitchToThread()` GPU fence backoff for smooth performance even on 4-core CPUs.
- **Android (`arm64-v8a` + Vulkan):** Native `libstf_xbla.so` runtime packaged into a standalone APK (`com.stfxbla.app`) supporting both Qualcomm **Adreno** (including Adreno 610 & 750) and ARM **Mali** (including Mali-G57 MC2) GPUs.

### Custom COOOOL Launchers (Android & PC)
- **Android Launcher (`android/`):** Kotlin + Jetpack Compose landscape launcher featuring:
  - Storage Access Framework (SAF) one-tap `_unpacked/` folder importer.
  - Smart first-launch GPU auto defaults tailored to your device's Adreno and Mali GPU.
  - Customizable multi-touch fighting-game overlay (`TouchOverlayView`) with analog stick, `P` (`X`), `K` (`A`), `B` (`B`), combo macro pills (`P+K`, `P+B`, `K+B`, `P+K+B`) with per-macro visibility toggles, finger-slide chord detection (`P -> B`, `K -> B`, `P -> K`), touch pass-through for system dialogs, and System Back exit confirmation.
  - Built-in **"github Releases"** auto-updater (`Settings -> General`).
- **PC Desktop Launcher (`launcher-pc/`):** Rust + Tauri v2 + React/TypeScript launcher featuring:
  - One click `_unpacked/` folder validation and optional local import.
  - Video & General presets, single-instance launch guard, and Vulkan shader cache management.
  - Built-in **GitHub Releases** auto-updater (`Settings -> General`).

### Visual & Performance Enhancements
- **Native Guest Resolution Overrides:** `480p` (`800×480`), `720p` (`1280×720`), and `1080p` (`1920×1080`) mapped onto the engine's native resolution descriptor table so 2D HUD and 3D viewports scale cleanly.
- **Zero-Cost Widescreen / Edge-to-Edge Fullscreen:** `4:3 Original`, `16:9 Wide`, and `Fullscreen` modes that expand the Model 2 arcade viewport to eliminate dark-blue side borders without cropping XBLA menus.
- **GPU & Boot Optimizations:** `1x` / `4x` MSAA toggle, Xenos GPR-drain `PM4_TYPE2_NOP` bypass, **Fast Boot / Skip Intro Logos** (`~11s` cold boot straight to Title Screen), and mobile tiled GPU `60 Hz` simulation optimizations.

### Input Support
- **PC:** Full keyboard-to-XInput mapping (`WASD` / Arrow Keys + `J`/`K`/`L`/`I`/`U`/`O`/`Q`/`E` or `Z`/`Space`/`X`/`C`, `Enter` = Start, `Backspace`/`Tab` = Back) plus plug-and-play USB/Bluetooth controllers.
- **Android:** Plug-and-play USB/Bluetooth gamepads and an SDL3 virtual touch gamepad (`SDL_AttachVirtualJoystick`).

### Roadmap (`v1.1`)
- Online rollback / netplay multiplayer is planned for **`v1.1`** (see the `MULTIPLAYER` tab in the launchers).

---

## Quick Start (For Players)

1. **Unpack Your XBLA Copy:**
   - Extract your legally obtained *Sonic the Fighters* XBLA package (`5841129E`) using a tool such as `wxPirs` into a folder containing `default.xex` (typically named `_unpacked/`).
2. **Launch & Select Data:**
   - **PC:** Run `Sonic the Fighters` (`stf-xbla-launcher-pc.exe`), select your `_unpacked/` folder during onboarding (or in `Settings -> Data`), configure your preferred resolution/screen mode, and click **`PLAY`**.
   - **Android:** Install the APK, open **Sonic the Fighters**, tap **`DATA`** (or **`PLAY`**) to import your `_unpacked/` folder via the system file picker, and tap **`PLAY`**.

---

## Build From Source (For Developers)

> [!NOTE]
> The CMake presets expect **ReXGlue SDK `0.11.0`** in an adjacent directory (`../rexglue-sdk` for Desktop PC, `../rexglue-sdk-android-arm64` for Android `arm64-v8a`). Place your extracted `default.xex` in `_unpacked/` before running codegen.

### 1. Desktop PC (`win-amd64` / `linux-amd64`)
Requires **LLVM Clang** and **Ninja** (plus Visual Studio Build Tools on Windows):
```bash
# Configure and build the Release game binary (stf_xbla.exe / stf_xbla)
cmake --preset win-amd64
cmake --build --preset win-amd64-release
```

### 2. PC Launcher (`launcher-pc/`)
Requires **Node.js 22+** and **Rust / Cargo**:
```bash
cd launcher-pc
npm install
npm run build
npx tauri build --no-bundle
```
The standalone executable is output to `launcher-pc/src-tauri/target/release/stf-xbla-launcher-pc.exe`.

### 3. Android (`arm64-v8a` + Vulkan)
Requires **Android NDK `28.2.13676358`**, **Android SDK (API 29–35)**, and **JDK 17**:
```bash
# 1. Build libstf_xbla.so
cmake --preset android-arm64-release
cmake --build --preset android-arm64-release

# 2. Package the Android APK (automatically syncs native .so libraries)
cd android
./gradlew assembleDebug
```
The APK is output to `android/app/build/outputs/apk/debug/app-debug.apk`.

---

## Credits & Acknowledgments

- **[Player124413](https://github.com/player124413)** — Original upstream *Sonic the Fighters* static recompilation: **[player124413/fightersrecomp](https://github.com/player124413/fightersrecomp)**
- **Sparkos The Wolf** & the **ReXGlue SDK** team — PowerPC-to-C++ recompilation toolkit and Xbox 360 / Xenos runtime
- **Zinex ([ZinexDa](https://github.com/ZinexDa) - me lol)** — Android port (`arm64-v8a`), cross-platform hooks, Adreno/Mali Vulkan & `60 Hz` optimizations, custom-really-cool kotlin/tauri launchers, fighting-game touch controls, and GitHub Releases auto-updater wow
