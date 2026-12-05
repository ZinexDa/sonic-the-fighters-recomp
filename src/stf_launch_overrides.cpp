#include "stf_launch_overrides.h"

#include <atomic>
#include <charconv>
#include <cstdlib>
#include <string>
#include <string_view>
#include <vector>

namespace stf {

namespace {

std::atomic<uint32_t> g_width{0};
std::atomic<uint32_t> g_height{0};
std::atomic<bool> g_force_1x_msaa{false};
std::atomic<bool> g_skip_intro_logos{false};
std::atomic<uint8_t> g_screen_mode{static_cast<uint8_t>(ScreenMode::kOriginal)};

std::string_view ReadNonEmptyEnv(const char* name) {
  if (const char* val = std::getenv(name); val != nullptr && val[0] != '\0') {
    return std::string_view(val);
  }
  return {};
}

}  // namespace

StfLaunchOverrides GetLaunchOverrides() {
  StfLaunchOverrides overrides{
      .width = g_width.load(std::memory_order_relaxed),
      .height = g_height.load(std::memory_order_relaxed),
      .force_1x_msaa = g_force_1x_msaa.load(std::memory_order_relaxed),
      .skip_intro_logos = g_skip_intro_logos.load(std::memory_order_relaxed),
      .screen_mode = static_cast<ScreenMode>(g_screen_mode.load(std::memory_order_relaxed)),
  };

  if (const auto v = ReadNonEmptyEnv("STF_GUEST_WIDTH"); !v.empty()) {
    overrides.width = ParseU32Arg(v, overrides.width);
  }
  if (const auto v = ReadNonEmptyEnv("STF_GUEST_HEIGHT"); !v.empty()) {
    overrides.height = ParseU32Arg(v, overrides.height);
  }
  if (const auto v = ReadNonEmptyEnv("STF_FORCE_1X_MSAA"); !v.empty()) {
    overrides.force_1x_msaa = ParseBoolArg(v, overrides.force_1x_msaa);
  }
  if (const auto v = ReadNonEmptyEnv("STF_SKIP_INTRO_LOGOS"); !v.empty()) {
    overrides.skip_intro_logos = ParseBoolArg(v, overrides.skip_intro_logos);
  }
  if (const auto v = ReadNonEmptyEnv("STF_SCREEN_MODE"); !v.empty()) {
    overrides.screen_mode = ParseScreenModeArg(v, overrides.screen_mode);
  }

  return overrides;
}

void SetLaunchOverrides(const StfLaunchOverrides& overrides) {
  g_width.store(overrides.width, std::memory_order_relaxed);
  g_height.store(overrides.height, std::memory_order_relaxed);
  g_force_1x_msaa.store(overrides.force_1x_msaa, std::memory_order_relaxed);
  g_skip_intro_logos.store(overrides.skip_intro_logos, std::memory_order_relaxed);
  g_screen_mode.store(static_cast<uint8_t>(overrides.screen_mode), std::memory_order_relaxed);
}

bool ParseBoolArg(std::string_view text, bool fallback) {
  if (text == "true" || text == "1" || text == "yes" || text == "on") {
    return true;
  }
  if (text == "false" || text == "0" || text == "no" || text == "off") {
    return false;
  }
  return fallback;
}

uint32_t ParseU32Arg(std::string_view text, uint32_t fallback) {
  uint32_t val = 0;
  const auto res = std::from_chars(text.data(), text.data() + text.size(), val);
  return (res.ec == std::errc{} && res.ptr == text.data() + text.size()) ? val : fallback;
}

ScreenMode ParseScreenModeArg(std::string_view text, ScreenMode fallback) {
  if (text == "original") {
    return ScreenMode::kOriginal;
  }
  if (text == "wide16_9") {
    return ScreenMode::kWide16_9;
  }
  if (text == "fullscreen") {
    return ScreenMode::kFullscreen;
  }
  return fallback;
}

rex::CLIArgList FilterDesktopLaunchArgs(const rex::CLIArgList& incoming) {
  StfLaunchOverrides overrides{};
  std::vector<std::string> filtered;
  const auto all = incoming.GetAll();
  filtered.reserve(all.size());

  auto consume_next_value = [&](size_t& idx) -> std::string_view {
    if (idx + 1 < all.size() && !std::string_view(all[idx + 1]).starts_with("--")) {
      ++idx;
      return all[idx];
    }
    return {};
  };

  for (size_t i = 0; i < all.size(); ++i) {
    const std::string_view arg = all[i];

    // Strip custom --stf.* flags before ReXGlue validates CLI settings.
    constexpr std::string_view kSkipPrefix = "--stf.skip_intro_logos=";
    if (arg.starts_with(kSkipPrefix)) {
      overrides.skip_intro_logos = ParseBoolArg(arg.substr(kSkipPrefix.size()), true);
      continue;
    }
    if (arg == "--stf.skip_intro_logos") {
      const auto val = consume_next_value(i);
      overrides.skip_intro_logos = val.empty() ? true : ParseBoolArg(val, true);
      continue;
    }

    constexpr std::string_view kScreenModePrefix = "--stf.screen_mode=";
    if (arg.starts_with(kScreenModePrefix)) {
      overrides.screen_mode =
          ParseScreenModeArg(arg.substr(kScreenModePrefix.size()), ScreenMode::kOriginal);
      continue;
    }
    if (arg == "--stf.screen_mode") {
      const auto val = consume_next_value(i);
      overrides.screen_mode = ParseScreenModeArg(val, ScreenMode::kOriginal);
      continue;
    }

    // Intercept mobile-SDK-only Vulkan flags on stock desktop ReXGlue SDK 0.11.0
    // so the PC launcher can pass a unified CLI without causing unknown-setting errors.
    // `force_1x_msaa` is honored directly via the guest sub_820FB758 hook on all GPUs.
    constexpr std::string_view kForce1xPrefix = "--gpu.vulkan.force_1x_msaa=";
    if (arg.starts_with(kForce1xPrefix)) {
      overrides.force_1x_msaa = ParseBoolArg(arg.substr(kForce1xPrefix.size()), false);
      continue;
    }
    if (arg == "--gpu.vulkan.force_1x_msaa") {
      const auto val = consume_next_value(i);
      overrides.force_1x_msaa = val.empty() ? true : ParseBoolArg(val, false);
      continue;
    }
    if (arg.starts_with("--gpu.vulkan.offscreen_rt_scale=") ||
        arg.starts_with("--gpu.vulkan.frame_skip=") ||
        arg.starts_with("--gpu.vulkan.log_debug_messages=")) {
      continue;
    }
    if (arg == "--gpu.vulkan.offscreen_rt_scale" || arg == "--gpu.vulkan.frame_skip" ||
        arg == "--gpu.vulkan.log_debug_messages") {
      (void)consume_next_value(i);
      continue;
    }

    filtered.emplace_back(arg);
  }

  // Honor STF_WINDOW_FULLSCREEN env var (borderless fullscreen toggle from PC launcher).
  if (const auto v = ReadNonEmptyEnv("STF_WINDOW_FULLSCREEN"); !v.empty()) {
    const bool want_fs = ParseBoolArg(v, true);
    std::vector<std::string> without_fs;
    without_fs.reserve(filtered.size() + 2);
    for (size_t i = 0; i < filtered.size(); ++i) {
      const std::string_view a = filtered[i];
      if (a.starts_with("--ui.fullscreen=") || a.starts_with("--ui.fullscreen_exclusive=")) {
        continue;
      }
      if (a == "--ui.fullscreen" || a == "--ui.fullscreen_exclusive") {
        if (i + 1 < filtered.size() && !std::string_view(filtered[i + 1]).starts_with("--")) {
          ++i;
        }
        continue;
      }
      without_fs.emplace_back(a);
    }
    without_fs.emplace_back(want_fs ? "--ui.fullscreen=true" : "--ui.fullscreen=false");
    without_fs.emplace_back("--ui.fullscreen_exclusive=false");
    filtered = std::move(without_fs);
  }

  // Apply low-overhead stock ReXGlue 0.11.0 desktop defaults when not explicitly
  // specified on the command line: keeps guest VBlank locked to 60 Hz (`gpu.vsync=true`),
  // keeps async shader compilation + disk shader cache enabled, and disables unused
  // CPU/GPU readback sync paths that cause periodic stalls on 4-core CPUs.
  const rex::CLIArgList pre_parsed = rex::CLIArgList::Parse(filtered);
  auto ensure_default = [&](std::string_view key, std::string_view flag) {
    if (!pre_parsed.Has(key)) {
      filtered.emplace_back(flag);
    }
  };
  ensure_default("gpu.vsync", "--gpu.vsync=true");
  ensure_default("gpu.xenos.async_shader_compilation", "--gpu.xenos.async_shader_compilation=true");
  ensure_default("gpu.xenos.store_shaders", "--gpu.xenos.store_shaders=true");
  ensure_default("gpu.xenos.readback_memexport", "--gpu.xenos.readback_memexport=false");
  ensure_default("gpu.xenos.occlusion_query_enable", "--gpu.xenos.occlusion_query_enable=false");
  ensure_default("gpu.xenos.clear_memory_page_state", "--gpu.xenos.clear_memory_page_state=false");
  ensure_default("gpu.xenos.execute_unclipped_draw_vs_on_cpu",
                 "--gpu.xenos.execute_unclipped_draw_vs_on_cpu=true");

  const rex::CLIArgList parsed = rex::CLIArgList::Parse(filtered);
  if (auto w = parsed.Get("ui.video_mode_width"); w.has_value()) {
    overrides.width = ParseU32Arg(*w, 0u);
  }
  if (auto h = parsed.Get("ui.video_mode_height"); h.has_value()) {
    overrides.height = ParseU32Arg(*h, 0u);
  }
  SetLaunchOverrides(overrides);
  return parsed;
}

}  // namespace stf
