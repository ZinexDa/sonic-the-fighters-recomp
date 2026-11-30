package com.stfxbla.app.input

/**
 * JNI bridge to the native SDL3 virtual gamepad (`src/platform/android/android_touch_gamepad.cpp`).
 * Axis and button indices map 1:1 to `SDL_GamepadAxis` and `SDL_GamepadButton` when attached with
 * `SDL_VirtualJoystickDesc` default masks.
 */
object NativeTouchGamepad {

    // SDL_GamepadAxis indices
    const val AXIS_LEFTX = 0
    const val AXIS_LEFTY = 1
    const val AXIS_RIGHTX = 2
    const val AXIS_RIGHTY = 3
    const val AXIS_LEFT_TRIGGER = 4
    const val AXIS_RIGHT_TRIGGER = 5

    // SDL_GamepadButton indices (Sonic the Fighters XBLA default layout)
    const val BUTTON_SOUTH = 0 // Xbox A -> P (Punch)
    const val BUTTON_EAST = 1  // Xbox B -> K (Kick)
    const val BUTTON_WEST = 2  // Xbox X -> B (Barrier)
    const val BUTTON_NORTH = 3 // Xbox Y
    const val BUTTON_BACK = 4
    const val BUTTON_GUIDE = 5
    const val BUTTON_START = 6
    const val BUTTON_DPAD_UP = 11
    const val BUTTON_DPAD_DOWN = 12
    const val BUTTON_DPAD_LEFT = 13
    const val BUTTON_DPAD_RIGHT = 14

    // SDL_HAT_* masks
    const val HAT_CENTERED = 0x00
    const val HAT_UP = 0x01
    const val HAT_RIGHT = 0x02
    const val HAT_DOWN = 0x04
    const val HAT_LEFT = 0x08

    @JvmStatic external fun nativeEnsureAttached(): Boolean
    @JvmStatic external fun nativeDetach()
    @JvmStatic external fun nativeSetAxis(axis: Int, value: Short)
    @JvmStatic external fun nativeSetButton(button: Int, down: Boolean)
    @JvmStatic external fun nativeSetHat(hat: Int)
    @JvmStatic external fun nativeResetState()
    @JvmStatic external fun nativeHasHardwareGamepad(): Boolean

    fun safeEnsureAttached(): Boolean =
        try {
            nativeEnsureAttached()
        } catch (_: UnsatisfiedLinkError) {
            false
        }

    fun safeDetach() {
        try {
            nativeDetach()
        } catch (_: UnsatisfiedLinkError) {
        }
    }

    fun safeSetAxis(axis: Int, value: Short) {
        try {
            nativeSetAxis(axis, value)
        } catch (_: UnsatisfiedLinkError) {
        }
    }

    fun safeSetButton(button: Int, down: Boolean) {
        try {
            nativeSetButton(button, down)
        } catch (_: UnsatisfiedLinkError) {
        }
    }

    fun safeSetHat(hat: Int) {
        try {
            nativeSetHat(hat)
        } catch (_: UnsatisfiedLinkError) {
        }
    }

    fun safeResetState() {
        try {
            nativeResetState()
        } catch (_: UnsatisfiedLinkError) {
        }
    }

    fun safeHasHardwareGamepad(): Boolean =
        try {
            nativeHasHardwareGamepad()
        } catch (_: UnsatisfiedLinkError) {
            false
        }
}
