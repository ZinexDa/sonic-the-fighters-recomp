#ifdef __ANDROID__

#include "platform/android/android_platform.h"
#include "platform/android/android_touch_gamepad.h"

#include <atomic>
#include <charconv>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <mutex>
#include <string>
#include <string_view>
#include <vector>

#include <unistd.h>

#include <SDL3/SDL_hints.h>
#include <SDL3/SDL_system.h>
#include <android/log.h>

#include <rex/logging/log_category.h>
#include <rex/memory/virtual_memory.h>
#include <rex/platform/thread.h>
#include <rex/setting.h>

namespace stf::platform::android {

namespace {

constexpr const char* kLogTag = "stf_xbla";
constexpr const char* kFallbackAppRoot = "/sdcard/Android/data/com.stfxbla.app/files";
constexpr const char* kFallbackExternalGameRoot =
    "/sdcard/Android/data/com.stfxbla.app/files/_unpacked";

std::string JoinUnixPath(std::string_view base, std::string_view child) {
  std::string joined;
  joined.reserve(base.size() + child.size() + 1);
  joined.assign(base);
  while (!joined.empty() && joined.back() == '/') {
    joined.pop_back();
  }
  if (!joined.empty() && !child.empty() && child.front() != '/') {
    joined.push_back('/');
  }
  joined.append(child);
  return joined;
}

std::string ResolveWritableBaseDir() {
  // SDL_GetAndroidExternalStoragePath returns an SDL-owned static string (do not free).
  if (const char* ext_path = SDL_GetAndroidExternalStoragePath(); ext_path && ext_path[0] != '\0') {
    return std::string(ext_path);
  }
  // SDL_GetAndroidInternalStoragePath returns an SDL-owned static string (do not free).
  if (const char* int_path = SDL_GetAndroidInternalStoragePath(); int_path && int_path[0] != '\0') {
    return std::string(int_path);
  }
  return std::string(kFallbackAppRoot);
}

void EnsureDirectoryExists(std::string_view dir_path) {
  if (dir_path.empty()) {
    return;
  }
  std::error_code ec;
  std::filesystem::create_directories(std::filesystem::path(dir_path), ec);
}

bool HasDirectory(const std::filesystem::path& path) {
  std::error_code ec;
  return !path.empty() && std::filesystem::exists(path, ec) && !ec &&
         std::filesystem::is_directory(path, ec) && !ec;
}

bool HasDefaultXex(const std::filesystem::path& dir) {
  if (!HasDirectory(dir)) {
    return false;
  }
  const std::filesystem::path xex(JoinUnixPath(dir.native(), "default.xex"));
  std::error_code ec;
  return std::filesystem::exists(xex, ec) && !ec && std::filesystem::is_regular_file(xex, ec) &&
         !ec;
}

std::mutex g_session_log_mutex;
std::string g_session_log_path;

}  // namespace

AndroidPlatform::RuntimeScope::RuntimeScope() {
  // Change working directory into writable app storage so any relative log files land there
  // instead of read-only `/`.
  const std::string base_dir = ResolveWritableBaseDir();
  EnsureDirectoryExists(base_dir);
  (void)::chdir(base_dir.c_str());

  // Ensure finger taps forwarded through SDLSurface always synthesize SDL mouse events
  // for ReXGlue's ImGui system dialogs (XamShowMessageBoxUIEx) without echo loops.
  SDL_SetHint(SDL_HINT_TOUCH_MOUSE_EVENTS, "1");
  SDL_SetHint(SDL_HINT_MOUSE_TOUCH_EVENTS, "0");
  rex::memory::AndroidInitialize();
  rex::platform::AndroidInitialize();
}

void AndroidPlatform::AppendSessionLog(std::string_view line) {
  std::lock_guard<std::mutex> lock(g_session_log_mutex);
  std::string path = g_session_log_path;
  if (path.empty()) {
    if (const char* env_path = std::getenv("STF_SESSION_LOG_PATH");
        env_path && env_path[0] != '\0') {
      path = env_path;
    } else {
      return;
    }
  }
  if (std::FILE* f = std::fopen(path.c_str(), "a")) {
    if (!line.empty()) {
      (void)std::fwrite(line.data(), 1, line.size(), f);
    }
    if (line.empty() || line.back() != '\n') {
      (void)std::fputc('\n', f);
    }
    (void)std::fflush(f);
    (void)std::fclose(f);
  }
}

AndroidPlatform::RuntimeScope::~RuntimeScope() {
  TouchGamepad::Detach();
  rex::platform::AndroidShutdown();
  rex::memory::AndroidShutdown();
}

AndroidPlatform::GuestRenderOverrides AndroidPlatform::GetGuestRenderOverrides() {
  return stf::GetLaunchOverrides();
}

std::filesystem::path AndroidPlatform::ResolveGameDataRoot() {
  if (const char* env_root = std::getenv("STF_GAME_ROOT"); env_root && env_root[0] != '\0') {
    std::filesystem::path env_path(env_root);
    if (HasDefaultXex(env_path) || HasDirectory(env_path)) {
      return env_path;
    }
    return env_path;
  }

  std::string preferred_external;
  // SDL_GetAndroidExternalStoragePath returns an SDL-owned static string (do not free).
  if (const char* ext_path = SDL_GetAndroidExternalStoragePath(); ext_path && ext_path[0] != '\0') {
    preferred_external = JoinUnixPath(ext_path, "_unpacked");
    const std::filesystem::path ext_candidate(preferred_external);
    if (HasDefaultXex(ext_candidate) || HasDirectory(ext_candidate)) {
      return ext_candidate;
    }
  }

  // SDL_GetAndroidInternalStoragePath returns an SDL-owned static string (do not free).
  if (const char* int_path = SDL_GetAndroidInternalStoragePath(); int_path && int_path[0] != '\0') {
    const std::string internal_str = JoinUnixPath(int_path, "_unpacked");
    const std::filesystem::path internal_candidate(internal_str);
    if (HasDefaultXex(internal_candidate) || HasDirectory(internal_candidate)) {
      return internal_candidate;
    }
    if (preferred_external.empty()) {
      preferred_external = internal_str;
    }
  }

  if (!preferred_external.empty()) {
    return std::filesystem::path(preferred_external);
  }

  return std::filesystem::path(kFallbackExternalGameRoot);
}

rex::CLIArgList AndroidPlatform::BuildLaunchArgs(int argc, char** argv) {
  std::vector<std::string> raw_args;
  bool skip_intro = true;
  ScreenMode screen_mode = ScreenMode::kFullscreen;
  if (argc > 1 && argv != nullptr) {
    raw_args.reserve(static_cast<size_t>(argc - 1) + 2);
    for (int i = 1; i < argc; ++i) {
      if (argv[i] == nullptr || argv[i][0] == '\0') {
        continue;
      }
      std::string_view arg(argv[i]);
      constexpr std::string_view kSkipPrefix = "--stf.skip_intro_logos=";
      if (arg.starts_with(kSkipPrefix)) {
        skip_intro = stf::ParseBoolArg(arg.substr(kSkipPrefix.size()), true);
        continue;
      }
      if (arg == "--stf.skip_intro_logos") {
        skip_intro = true;
        continue;
      }
      constexpr std::string_view kScreenModePrefix = "--stf.screen_mode=";
      if (arg.starts_with(kScreenModePrefix)) {
        screen_mode = stf::ParseScreenModeArg(arg.substr(kScreenModePrefix.size()),
                                              ScreenMode::kFullscreen);
        continue;
      }
      raw_args.emplace_back(arg);
    }
  }

  const rex::CLIArgList incoming = rex::CLIArgList::Parse(raw_args);
  const std::string base_dir = ResolveWritableBaseDir();

  if (!incoming.Has("title.game_root")) {
    const std::filesystem::path game_root = ResolveGameDataRoot();
    const std::string game_root_str = game_root.string();
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Resolved Android game_root: %s",
                        game_root_str.c_str());
    raw_args.push_back("--title.game_root=" + game_root_str);
  } else if (auto provided = incoming.Get("title.game_root"); provided.has_value()) {
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "Using launcher Android game_root: %.*s",
                        static_cast<int>(provided->size()), provided->data());
  }

  if (!incoming.Has("app.root")) {
    EnsureDirectoryExists(base_dir);
    raw_args.push_back("--app.root=" + base_dir);
  }
  if (!incoming.Has("app.user_root")) {
    const std::string user_root = JoinUnixPath(base_dir, "user");
    EnsureDirectoryExists(user_root);
    raw_args.push_back("--app.user_root=" + user_root);
  } else if (auto provided_user = incoming.Get("app.user_root"); provided_user.has_value()) {
    EnsureDirectoryExists(*provided_user);
  }

  if (!incoming.Has("app.cache_root")) {
    const std::string cache_root = JoinUnixPath(base_dir, "cache");
    EnsureDirectoryExists(cache_root);
    raw_args.push_back("--app.cache_root=" + cache_root);
  } else if (auto provided_cache = incoming.Get("app.cache_root"); provided_cache.has_value()) {
    EnsureDirectoryExists(*provided_cache);
  }

  if (!incoming.Has("gpu.driver")) {
    raw_args.emplace_back("--gpu.driver=vulkan");
  }
  if (!incoming.Has("gpu.anisotropic_override")) {
    raw_args.emplace_back("--gpu.anisotropic_override=0");
  }
  if (!incoming.Has("gpu.xenos.gamma_render_target_as_unorm16")) {
    raw_args.emplace_back("--gpu.xenos.gamma_render_target_as_unorm16=false");
  }
  if (!incoming.Has("gpu.xenos.readback_memexport")) {
    raw_args.emplace_back("--gpu.xenos.readback_memexport=false");
  }
  if (!incoming.Has("gpu.xenos.occlusion_query_enable")) {
    raw_args.emplace_back("--gpu.xenos.occlusion_query_enable=false");
  }
  if (!incoming.Has("gpu.xenos.clear_memory_page_state")) {
    raw_args.emplace_back("--gpu.xenos.clear_memory_page_state=false");
  }
  if (!incoming.Has("gpu.vulkan.log_debug_messages")) {
    raw_args.emplace_back("--gpu.vulkan.log_debug_messages=false");
  }
  if (!incoming.Has("gpu.vulkan.dynamic_rendering")) {
    raw_args.emplace_back("--gpu.vulkan.dynamic_rendering=false");
  }
  if (!incoming.Has("ui.video_mode_width")) {
    raw_args.emplace_back("--ui.video_mode_width=1280");
  }
  if (!incoming.Has("ui.video_mode_height")) {
    raw_args.emplace_back("--ui.video_mode_height=720");
  }
  if (!incoming.Has("gpu.vulkan.force_1x_msaa")) {
    raw_args.emplace_back("--gpu.vulkan.force_1x_msaa=false");
  }
  if (!incoming.Has("gpu.vulkan.host_draw_scale")) {
    raw_args.emplace_back("--gpu.vulkan.host_draw_scale=1.0");
  }
  if (!incoming.Has("gpu.vulkan.frame_skip")) {
    raw_args.emplace_back("--gpu.vulkan.frame_skip=false");
  }
  if (!incoming.Has("gpu.vulkan.direct_rt_copy")) {
    raw_args.emplace_back("--gpu.vulkan.direct_rt_copy=true");
  }
  // ReXGlue 0.11.0 uses `--log.file=true` (bool) and `--log.file_name=<abs_path>` (string).
  // Normalize any legacy `--log.file=/path/...` argument into both settings.
  std::string session_log_path;
  if (auto provided_name = incoming.Get("log.file_name");
      provided_name.has_value() && !provided_name->empty()) {
    session_log_path.assign(*provided_name);
  } else if (auto provided_file = incoming.Get("log.file");
             provided_file.has_value() && provided_file->find('/') != std::string_view::npos) {
    session_log_path.assign(*provided_file);
    for (auto it = raw_args.begin(); it != raw_args.end();) {
      if (it->starts_with("--log.file=")) {
        it = raw_args.erase(it);
      } else {
        ++it;
      }
    }
  } else {
    EnsureDirectoryExists(base_dir);
    session_log_path = JoinUnixPath(base_dir, "stf_log.txt");
  }
  EnsureDirectoryExists(std::filesystem::path(session_log_path).parent_path().string());
  {
    std::lock_guard<std::mutex> lock(g_session_log_mutex);
    g_session_log_path = session_log_path;
  }
  (void)::setenv("STF_SESSION_LOG_PATH", session_log_path.c_str(), 1);
  if (!incoming.Has("log.file") ||
      (incoming.Get("log.file").has_value() &&
       incoming.Get("log.file")->find('/') != std::string_view::npos)) {
    raw_args.emplace_back("--log.file=true");
  }
  if (!incoming.Has("log.file_name")) {
    raw_args.push_back("--log.file_name=" + session_log_path);
  }
  if (!incoming.Has("log.flush_level")) {
    raw_args.emplace_back("--log.flush_level=warn");
  }
#ifdef NDEBUG
  if (!incoming.Has("log.level")) {
    raw_args.emplace_back("--log.level=warn");
  }
#endif

  const rex::CLIArgList parsed = rex::CLIArgList::Parse(raw_args);
  const uint32_t guest_w =
      parsed.Get("ui.video_mode_width").has_value()
          ? stf::ParseU32Arg(*parsed.Get("ui.video_mode_width"), 1280u)
          : 1280u;
  const uint32_t guest_h =
      parsed.Get("ui.video_mode_height").has_value()
          ? stf::ParseU32Arg(*parsed.Get("ui.video_mode_height"), 720u)
          : 720u;
  const bool force_1x =
      parsed.Get("gpu.vulkan.force_1x_msaa").has_value()
          ? stf::ParseBoolArg(*parsed.Get("gpu.vulkan.force_1x_msaa"), false)
          : false;
  stf::SetLaunchOverrides(stf::StfLaunchOverrides{
      .width = guest_w,
      .height = guest_h,
      .force_1x_msaa = force_1x,
      .skip_intro_logos = skip_intro,
      .screen_mode = screen_mode,
  });

  // Immediately create/truncate stf_log.txt and flush the session header to disk so diagnostics
  // survive Process.killProcess() on Back -> EXIT even if zero WARN messages occur.
  if (std::FILE* f = std::fopen(session_log_path.c_str(), "w")) {
    const std::string game_root_val =
        parsed.Get("title.game_root").has_value() ? std::string(*parsed.Get("title.game_root"))
                                                  : std::string("(unset)");
    const char* screen_str = (screen_mode == ScreenMode::kOriginal)
                                 ? "original"
                                 : (screen_mode == ScreenMode::kWide16_9 ? "wide16_9" : "fullscreen");
    std::fprintf(f,
                 "[session] start game_root=%s guest_res=%ux%u screen_mode=%s force_1x_msaa=%d "
                 "skip_intro_logos=%d\n",
                 game_root_val.c_str(), guest_w, guest_h, screen_str, force_1x ? 1 : 0,
                 skip_intro ? 1 : 0);
    std::fprintf(f, "[session] args:");
    for (const std::string& a : raw_args) {
      std::fprintf(f, " %s", a.c_str());
    }
    std::fprintf(f, "\n");
    (void)std::fflush(f);
    (void)std::fclose(f);
  }

  return parsed;
}

rex::Result<void> AndroidPlatform::ConfigureInput(rex::SettingsRegistry& settings) {
  static bool logged = false;
  auto res = settings.SetText(rex::SettingLayer::kTitle, "hid.mnk_mode", "false");
  if (!res) {
    REXHID_WARN("Failed to configure Android hid.mnk_mode: {}", res.error().GetDescription());
    return res;
  }
  if (!logged) {
    REXHID_INFO("Configured Android HID defaults (SDL3 gamepad + touch overlay ready)");
    logged = true;
  }
  return rex::Ok();
}

}  // namespace stf::platform::android

#endif
