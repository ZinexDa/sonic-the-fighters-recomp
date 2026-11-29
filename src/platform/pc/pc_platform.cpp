#include "platform/pc/pc_platform.h"

#include <array>
#include <string_view>

#include <rex/logging/log_category.h>
#include <rex/setting.h>

namespace stf::platform::pc {

namespace {

struct KeybindDefault {
  std::string_view setting;
  std::string_view value;
};

// Default PC keyboard-to-XInput layout for Sonic the Fighters (User 0).
// Supports both WASD + J/K/L/I/U/O (arcade layout) and Arrow keys + Z/Space/X/C.
constexpr std::array<KeybindDefault, 19> kDefaultPcInputSettings = {{
    {"hid.mnk_mode", "true"},
    {"hid.keybind_lstick_up", "W, Up"},
    {"hid.keybind_lstick_down", "S, Down"},
    {"hid.keybind_lstick_left", "A, Left"},
    {"hid.keybind_lstick_right", "D, Right"},
    {"hid.keybind_dpad_up", "Shift+Up"},
    {"hid.keybind_dpad_down", "Shift+Down"},
    {"hid.keybind_dpad_left", "Shift+Left"},
    {"hid.keybind_dpad_right", "Shift+Right"},
    {"hid.keybind_x", "J, Z"},
    {"hid.keybind_a", "K, Space"},
    {"hid.keybind_b", "L, X"},
    {"hid.keybind_y", "I, C"},
    {"hid.keybind_left_shoulder", "U"},
    {"hid.keybind_right_shoulder", "O"},
    {"hid.keybind_left_trigger", "Q"},
    {"hid.keybind_right_trigger", "E"},
    {"hid.keybind_start", "Return"},
    {"hid.keybind_back", "Backspace, Tab"},
}};

}  // namespace

rex::Result<void> PcPlatform::ConfigureInput(rex::SettingsRegistry& settings) {
  static bool logged = false;
  for (const auto& entry : kDefaultPcInputSettings) {
    auto res = settings.SetText(rex::SettingLayer::kTitle, entry.setting, entry.value);
    if (!res) {
      REXHID_WARN("Failed to apply PC input default {}='{}': {}", entry.setting, entry.value,
                  res.error().GetDescription());
      return res;
    }
  }
  if (!logged) {
    REXHID_INFO("Configured PC keyboard-to-XInput mapping (WASD/Arrows + J/K/L/I or Z/Space/X/C)");
    logged = true;
  }
  return rex::Ok();
}

}  // namespace stf::platform::pc
