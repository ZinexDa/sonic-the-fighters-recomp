# stf_xbla - ReXGlue Recompiled Project
#
# The SDK package provides rexglue_project and the rexglue_setup_* functions.

cmake_minimum_required(VERSION 3.25)
project(stf_xbla LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if (REXSDK_DIR)
  add_subdirectory("${REXSDK_DIR}" rexglue-sdk)
else ()
  find_package(rexglue 0.11.0 REQUIRED CONFIG)
endif ()
rexglue_project(stf_xbla OUTPUT_DIR generated/default)

# Host sources. src/main.cpp stays on the executable/shared library.
set(STFXBLA_HOST_SOURCES
  src/stf_launch_overrides.cpp
  src/stf_xbla_hooks.cpp
  src/input/input_mapper.cpp
)

if (ANDROID)
  list(APPEND STFXBLA_HOST_SOURCES
    src/platform/android/android_platform.cpp
    src/platform/android/android_touch_gamepad.cpp
  )
else ()
  list(APPEND STFXBLA_HOST_SOURCES
    src/platform/pc/pc_platform.cpp
  )
endif ()

# OBJECT and never STATIC, an archive drops the REX_EXPORT symbols.
add_library(stf_xbla_common OBJECT ${STFXBLA_HOST_SOURCES})
rexglue_setup_host_library(stf_xbla_common)
if (ANDROID)
  target_link_libraries(stf_xbla_common PRIVATE SDL3::SDL3)
endif ()

if (ANDROID)
  add_library(stf_xbla SHARED src/main.cpp)
elseif (WIN32)
  add_executable(stf_xbla WIN32 src/main.cpp)
else ()
  add_executable(stf_xbla src/main.cpp)
endif ()

rexglue_setup_target(stf_xbla)
target_link_libraries(stf_xbla PRIVATE stf_xbla_common)
if (WIN32)
  target_link_libraries(stf_xbla PRIVATE winmm)
endif ()
if (ANDROID)
  target_link_libraries(stf_xbla PRIVATE SDL3::SDL3 android log)

  # Aggressive ARM64 Release optimizations compatible with Snapdragon 685 (ARMv8.0-A + ASIMD/CRC/Crypto)
  # through Snapdragon 8 Gen 3, applied to host code and all recompiled PPC translation units.
  set(STFXBLA_ANDROID_RELEASE_COMPILE_FLAGS
    $<$<CONFIG:Release>:-O3>
    $<$<CONFIG:Release>:-march=armv8-a+simd+crc+crypto>
    $<$<CONFIG:Release>:-fomit-frame-pointer>
    $<$<CONFIG:Release>:-fno-semantic-interposition>
    $<$<CONFIG:Release>:-flto=thin>
  )
  set(STFXBLA_ANDROID_RELEASE_LINK_FLAGS
    $<$<CONFIG:Release>:-flto=thin>
    $<$<CONFIG:Release>:-Wl,-Bsymbolic-functions>
  )
  target_compile_options(stf_xbla_common PRIVATE ${STFXBLA_ANDROID_RELEASE_COMPILE_FLAGS})
  target_compile_options(stf_xbla PRIVATE ${STFXBLA_ANDROID_RELEASE_COMPILE_FLAGS})
  target_link_options(stf_xbla PRIVATE ${STFXBLA_ANDROID_RELEASE_LINK_FLAGS})
  if (TARGET stf_xbla_recompiled)
    target_compile_options(stf_xbla_recompiled PRIVATE ${STFXBLA_ANDROID_RELEASE_COMPILE_FLAGS})
  endif ()
endif ()
