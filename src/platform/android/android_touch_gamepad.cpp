#ifdef __ANDROID__

#include "platform/android/android_touch_gamepad.h"

#include <mutex>

#include <SDL3/SDL_error.h>
#include <SDL3/SDL_gamepad.h>
#include <SDL3/SDL_init.h>
#include <SDL3/SDL_joystick.h>
#include <android/log.h>
#include <jni.h>

namespace stf::platform::android {

namespace {

constexpr const char* kLogTag = "stf_touch_pad";
constexpr int kNumAxes = 6;
constexpr int kNumButtons = 15;

std::mutex g_mutex;
SDL_JoystickID g_virtual_id = 0;
SDL_Joystick* g_virtual_joy = nullptr;

bool IsJoystickSubsystemReady() {
  return (SDL_WasInit(SDL_INIT_JOYSTICK) & SDL_INIT_JOYSTICK) != 0;
}

bool EnsureAttachedLocked() {
  if (g_virtual_joy != nullptr) {
    return true;
  }
  if (!IsJoystickSubsystemReady()) {
    return false;
  }

  SDL_VirtualJoystickDesc desc;
  SDL_INIT_INTERFACE(&desc);
  desc.type = SDL_JOYSTICK_TYPE_GAMEPAD;
  desc.vendor_id = 0x045E;
  desc.product_id = 0x028E;
  desc.naxes = kNumAxes;
  desc.nbuttons = kNumButtons;
  desc.nhats = 1;
  desc.button_mask = 0;  // Auto-maps 0..14 1:1 to SDL_GamepadButton
  desc.axis_mask = 0;    // Auto-maps 0..5 1:1 to SDL_GamepadAxis
  desc.name = "STF Touch Gamepad";

  const SDL_JoystickID id = SDL_AttachVirtualJoystick(&desc);
  if (id == 0) {
    static bool logged_attach_err = false;
    if (!logged_attach_err) {
      __android_log_print(ANDROID_LOG_WARN, kLogTag, "SDL_AttachVirtualJoystick failed: %s",
                          SDL_GetError());
      logged_attach_err = true;
    }
    return false;
  }

  SDL_Joystick* joy = SDL_OpenJoystick(id);
  if (joy == nullptr) {
    static bool logged_open_err = false;
    if (!logged_open_err) {
      __android_log_print(ANDROID_LOG_WARN, kLogTag, "SDL_OpenJoystick failed: %s", SDL_GetError());
      logged_open_err = true;
    }
    SDL_DetachVirtualJoystick(id);
    return false;
  }

  g_virtual_id = id;
  g_virtual_joy = joy;

  static bool logged_attached = false;
  if (!logged_attached) {
    __android_log_print(ANDROID_LOG_INFO, kLogTag,
                        "Attached SDL3 virtual gamepad (id=%u, axes=%d, buttons=%d)",
                        static_cast<unsigned int>(id), kNumAxes, kNumButtons);
    logged_attached = true;
  }
  return true;
}

void ResetStateLocked() {
  if (g_virtual_joy == nullptr) {
    return;
  }
  for (int axis = 0; axis < 4; ++axis) {
    SDL_SetJoystickVirtualAxis(g_virtual_joy, axis, 0);
  }
  SDL_SetJoystickVirtualAxis(g_virtual_joy, 4, SDL_JOYSTICK_AXIS_MIN);
  SDL_SetJoystickVirtualAxis(g_virtual_joy, 5, SDL_JOYSTICK_AXIS_MIN);
  for (int button = 0; button < kNumButtons; ++button) {
    SDL_SetJoystickVirtualButton(g_virtual_joy, button, false);
  }
  SDL_SetJoystickVirtualHat(g_virtual_joy, 0, SDL_HAT_CENTERED);
}

void DetachLocked() {
  if (!IsJoystickSubsystemReady()) {
    g_virtual_joy = nullptr;
    g_virtual_id = 0;
    return;
  }
  if (g_virtual_joy != nullptr) {
    ResetStateLocked();
    SDL_CloseJoystick(g_virtual_joy);
    g_virtual_joy = nullptr;
  }
  if (g_virtual_id != 0) {
    SDL_DetachVirtualJoystick(g_virtual_id);
    g_virtual_id = 0;
  }
}

}  // namespace

bool TouchGamepad::EnsureAttached() {
  std::lock_guard<std::mutex> lock(g_mutex);
  return EnsureAttachedLocked();
}

void TouchGamepad::Detach() {
  std::lock_guard<std::mutex> lock(g_mutex);
  DetachLocked();
}

void TouchGamepad::SetAxis(int axis, int16_t value) {
  if (axis < 0 || axis >= kNumAxes) {
    return;
  }
  std::lock_guard<std::mutex> lock(g_mutex);
  if (!EnsureAttachedLocked()) {
    return;
  }
  SDL_SetJoystickVirtualAxis(g_virtual_joy, axis, static_cast<Sint16>(value));
}

void TouchGamepad::SetButton(int button, bool down) {
  if (button < 0 || button >= kNumButtons) {
    return;
  }
  std::lock_guard<std::mutex> lock(g_mutex);
  if (!EnsureAttachedLocked()) {
    return;
  }
  SDL_SetJoystickVirtualButton(g_virtual_joy, button, down);
}

void TouchGamepad::SetHat(uint8_t hat_value) {
  std::lock_guard<std::mutex> lock(g_mutex);
  if (!EnsureAttachedLocked()) {
    return;
  }
  SDL_SetJoystickVirtualHat(g_virtual_joy, 0, static_cast<Uint8>(hat_value));
  SDL_SetJoystickVirtualButton(g_virtual_joy, SDL_GAMEPAD_BUTTON_DPAD_UP,
                               (hat_value & SDL_HAT_UP) != 0);
  SDL_SetJoystickVirtualButton(g_virtual_joy, SDL_GAMEPAD_BUTTON_DPAD_DOWN,
                               (hat_value & SDL_HAT_DOWN) != 0);
  SDL_SetJoystickVirtualButton(g_virtual_joy, SDL_GAMEPAD_BUTTON_DPAD_LEFT,
                               (hat_value & SDL_HAT_LEFT) != 0);
  SDL_SetJoystickVirtualButton(g_virtual_joy, SDL_GAMEPAD_BUTTON_DPAD_RIGHT,
                               (hat_value & SDL_HAT_RIGHT) != 0);
}

void TouchGamepad::ResetState() {
  std::lock_guard<std::mutex> lock(g_mutex);
  if (IsJoystickSubsystemReady()) {
    ResetStateLocked();
  }
}

bool TouchGamepad::HasHardwareGamepad() {
  if (!IsJoystickSubsystemReady()) {
    return false;
  }
  int count = 0;
  SDL_JoystickID* ids = SDL_GetJoysticks(&count);
  if (ids == nullptr) {
    return false;
  }
  bool found_hardware = false;
  for (int i = 0; i < count; ++i) {
    const SDL_JoystickID id = ids[i];
    if (!SDL_IsJoystickVirtual(id) && SDL_IsGamepad(id)) {
      found_hardware = true;
      break;
    }
  }
  SDL_free(ids);
  return found_hardware;
}

}  // namespace stf::platform::android

extern "C" {

__attribute__((visibility("default"))) JNIEXPORT jboolean JNICALL
Java_com_stfxbla_app_input_NativeTouchGamepad_nativeEnsureAttached(JNIEnv*, jclass) {
  return stf::platform::android::TouchGamepad::EnsureAttached() ? JNI_TRUE : JNI_FALSE;
}

__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_com_stfxbla_app_input_NativeTouchGamepad_nativeDetach(JNIEnv*, jclass) {
  stf::platform::android::TouchGamepad::Detach();
}

__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_com_stfxbla_app_input_NativeTouchGamepad_nativeSetAxis(JNIEnv*, jclass, jint axis,
                                                            jshort value) {
  stf::platform::android::TouchGamepad::SetAxis(static_cast<int>(axis),
                                                static_cast<int16_t>(value));
}

__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_com_stfxbla_app_input_NativeTouchGamepad_nativeSetButton(JNIEnv*, jclass, jint button,
                                                              jboolean down) {
  stf::platform::android::TouchGamepad::SetButton(static_cast<int>(button), down == JNI_TRUE);
}

__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_com_stfxbla_app_input_NativeTouchGamepad_nativeSetHat(JNIEnv*, jclass, jint hat) {
  stf::platform::android::TouchGamepad::SetHat(static_cast<uint8_t>(hat & 0xFF));
}

__attribute__((visibility("default"))) JNIEXPORT void JNICALL
Java_com_stfxbla_app_input_NativeTouchGamepad_nativeResetState(JNIEnv*, jclass) {
  stf::platform::android::TouchGamepad::ResetState();
}

__attribute__((visibility("default"))) JNIEXPORT jboolean JNICALL
Java_com_stfxbla_app_input_NativeTouchGamepad_nativeHasHardwareGamepad(JNIEnv*, jclass) {
  return stf::platform::android::TouchGamepad::HasHardwareGamepad() ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"

#endif
