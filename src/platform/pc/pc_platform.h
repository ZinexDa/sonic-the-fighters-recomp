#pragma once

#include <rex/result.h>
#include <rex/settings_registry.h>

namespace stf::platform::pc {

/// Configures PC-specific ReXGlue settings (keyboard-to-XInput defaults at the
/// kTitle layer so user config files and CLI flags can still override them).
class PcPlatform {
 public:
  /// Enables ReXGlue's built-in keyboard/mouse-to-XInput emulation (`hid.mnk_mode`)
  /// and applies Sonic the Fighters keyboard bindings.
  [[nodiscard]] static rex::Result<void> ConfigureInput(rex::SettingsRegistry& settings);
};

}  // namespace stf::platform::pc
