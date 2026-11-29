// stf_xbla - ReXGlue Recompiled Project

#include <rex/app/title_app.h>

#include "stf_launch_overrides.h"
#include "stf_xbla_app.h"

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <mmsystem.h>
#endif

#ifdef __ANDROID__
#include "platform/android/android_platform.h"

extern "C" __attribute__((visibility("default"))) int SDL_main(int argc, char* argv[]) {
  return stf::platform::android::AndroidPlatform::RunTitleApp<StfXblaApp>(argc, argv);
}
#else
#ifdef _WIN32
namespace {
class Win32FramePacingScope {
 public:
  Win32FramePacingScope() {
    timer_period_set_ = (timeBeginPeriod(1) == TIMERR_NOERROR);
    SetPriorityClass(GetCurrentProcess(), HIGH_PRIORITY_CLASS);
  }
  ~Win32FramePacingScope() {
    if (timer_period_set_) {
      timeEndPeriod(1);
    }
  }

 private:
  bool timer_period_set_ = false;
};
}  // namespace
#endif

static int StfDesktopMain(StfXblaApp& app, const rex::CLIArgList& args) {
#ifdef _WIN32
  Win32FramePacingScope win32_pacing;
#endif
  const rex::CLIArgList filtered = stf::FilterDesktopLaunchArgs(args);
  if (app.Init(filtered) && app.LaunchTitle()) {
    app.Run();
  }
  return app.Shutdown();
}

REX_TITLE_APP_MAIN(StfXblaApp, StfDesktopMain)
#endif
