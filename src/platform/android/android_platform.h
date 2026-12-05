#pragma once

#ifdef __ANDROID__

#include <filesystem>
#include <string_view>

#include <rex/app/app.h>
#include <rex/cli.h>
#include <rex/result.h>
#include <rex/settings_registry.h>

#include "stf_launch_overrides.h"

namespace stf::platform::android {

/// Android NDK (arm64-v8a + Vulkan) runtime bridge for SDL3 / GameActivity.
class AndroidPlatform {
 public:
  /// RAII guard for ReXGlue Android shared-memory and thread-naming hooks.
  class RuntimeScope {
   public:
    RuntimeScope();
    ~RuntimeScope();

    RuntimeScope(const RuntimeScope&) = delete;
    RuntimeScope& operator=(const RuntimeScope&) = delete;
  };

  using ScreenMode = stf::ScreenMode;
  using GuestRenderOverrides = stf::StfLaunchOverrides;

  /// Returns the active Android guest render overrides populated by BuildLaunchArgs().
  [[nodiscard]] static GuestRenderOverrides GetGuestRenderOverrides();

  /// Resolves the external `_unpacked` game data directory on Android storage.
  [[nodiscard]] static std::filesystem::path ResolveGameDataRoot();

  /// Builds launch arguments injecting `--title.game_root` and `--gpu.driver=vulkan`
  /// when not already provided on the command line.
  [[nodiscard]] static rex::CLIArgList BuildLaunchArgs(int argc, char** argv);

  /// Applies Android-specific input/graphics defaults at the `kTitle` layer.
  [[nodiscard]] static rex::Result<void> ConfigureInput(rex::SettingsRegistry& settings);

  /// Thread-safely appends a line to the active Android session log file with immediate flush.
  static void AppendSessionLog(std::string_view line);

  /// Executes a `rex::app::TitleApp` subclass under the Android runtime lifecycle.
  template <typename AppClass>
  static int RunTitleApp(int argc, char** argv) {
    return ::rex::app::detail::RunGuarded([&] {
      RuntimeScope scope;
      const rex::CLIArgList args = BuildLaunchArgs(argc, argv);
      AppClass app;
      if (app.Init(args) && app.LaunchTitle()) {
        app.Run();
      }
      return app.Shutdown();
    });
  }
};

}  // namespace stf::platform::android

#endif
