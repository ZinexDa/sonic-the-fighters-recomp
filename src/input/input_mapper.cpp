#include "input/input_mapper.h"

#ifdef __ANDROID__
#include "platform/android/android_platform.h"
#else
#include "platform/pc/pc_platform.h"
#endif

namespace stf::input {

rex::Result<void> InputMapper::Configure(rex::SettingsRegistry& settings) {
#ifdef __ANDROID__
  return stf::platform::android::AndroidPlatform::ConfigureInput(settings);
#else
  return stf::platform::pc::PcPlatform::ConfigureInput(settings);
#endif
}

}  // namespace stf::input
