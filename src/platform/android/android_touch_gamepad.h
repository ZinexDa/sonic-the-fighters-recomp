#pragma once

#ifdef __ANDROID__

#include <cstdint>

namespace stf::platform::android {

/// Thread-safe SDL3 virtual gamepad bridge fed by Android touch overlay JNI calls.
class TouchGamepad {
 public:
  /// Attaches and opens the SDL3 virtual Xbox 360-compatible gamepad if SDL joystick
  /// initialization has completed. Returns true if ready to accept input.
  static bool EnsureAttached();

  /// Resets all controls to neutral and detaches the SDL3 virtual gamepad.
  static void Detach();

  /// Updates a virtual gamepad axis (`SDL_GamepadAxis` 0..5, signed 16-bit range).
  static void SetAxis(int axis, int16_t value);

  /// Updates a virtual gamepad button (`SDL_GamepadButton` 0..14).
  static void SetButton(int button, bool down);

  /// Updates hat 0 (`SDL_HAT_*` bitmask) and mirrors onto D-pad buttons 11..14.
  static void SetHat(uint8_t hat_value);

  /// Clears all axes, triggers, hat, and buttons to resting neutral values.
  static void ResetState();

  /// Returns true if at least one non-virtual hardware SDL gamepad is connected.
  static bool HasHardwareGamepad();
};

}  // namespace stf::platform::android

#endif
