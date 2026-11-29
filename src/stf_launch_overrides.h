#pragma once

#include <cstdint>
#include <string>
#include <string_view>
#include <vector>

#include <rex/cli.h>

namespace stf {

/// Screen framing mode for display + Model 2 arcade viewport.
enum class ScreenMode : uint8_t {
  kOriginal = 0,    // 4:3 arcade area + original XBLA borders
  kWide16_9 = 1,    // Fill 16:9 framebuffer (no inner dark-blue borders)
  kFullscreen = 2,  // Fill 16:9 framebuffer + stretch to display aspect
};

/// Cross-platform guest D3D9 resolution, MSAA, screen mode, and fast-boot overrides
/// parsed from launcher CLI arguments (shared by Android and Desktop PC).
struct StfLaunchOverrides {
  uint32_t width = 0;   // 0 = leave stock game resolution untouched
  uint32_t height = 0;  // 0 = leave stock game resolution untouched
  bool force_1x_msaa = false;
  bool skip_intro_logos = false;
  ScreenMode screen_mode = ScreenMode::kOriginal;
};

/// Returns the active process-wide launch overrides.
[[nodiscard]] StfLaunchOverrides GetLaunchOverrides();

/// Stores the active process-wide launch overrides.
void SetLaunchOverrides(const StfLaunchOverrides& overrides);

/// Parses a boolean string ("true"/"1"/"yes"/"on" vs "false"/"0"/"no"/"off").
[[nodiscard]] bool ParseBoolArg(std::string_view text, bool fallback);

/// Parses an unsigned 32-bit integer string.
[[nodiscard]] uint32_t ParseU32Arg(std::string_view text, uint32_t fallback);

/// Parses a screen mode string ("original" | "wide16_9" | "fullscreen").
[[nodiscard]] ScreenMode ParseScreenModeArg(std::string_view text, ScreenMode fallback);

/// Parses and strips `--stf.*` flags from Desktop PC CLI arguments, records
/// `StfLaunchOverrides` (including `--ui.video_mode_width`, `--ui.video_mode_height`,
/// and `--gpu.vulkan.force_1x_msaa`), and returns a clean `rex::CLIArgList` safe
/// to pass to `rex::app::TitleApp::Init()`.
[[nodiscard]] rex::CLIArgList FilterDesktopLaunchArgs(const rex::CLIArgList& incoming);

}  // namespace stf
