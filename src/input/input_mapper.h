#pragma once

#include <rex/result.h>
#include <rex/settings_registry.h>

namespace stf::input {

/// Cross-platform entry point for configuring host input to Xbox 360 XInput
/// mapping before the title launches.
class InputMapper {
 public:
  /// Applies platform-appropriate XInput mapping defaults at the title layer.
  [[nodiscard]] static rex::Result<void> Configure(rex::SettingsRegistry& settings);
};

}  // namespace stf::input
