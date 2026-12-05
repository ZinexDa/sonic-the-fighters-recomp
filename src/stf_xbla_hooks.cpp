// stf_xbla - XAM/XKernel & cross-platform guest rendering/boot hooks

#include "generated/default/stf_xbla_init.h"
#include "stf_launch_overrides.h"

#include <algorithm>
#include <atomic>
#include <bit>
#include <chrono>
#include <thread>

#ifdef __ANDROID__
#include <sched.h>
#elif defined(_WIN32)
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#if defined(__x86_64__) || defined(_M_X64) || defined(__i386__) || defined(_M_IX86)
#include <immintrin.h>
#endif
#endif

REX_HOOK_RAW(__imp__XamUserCheckPrivilege) {
  static bool logged = false;
  if (!logged) {
    REXLOG_INFO("Intercepted XamUserCheckPrivilege! Spoofing full license...");
    logged = true;
  }

  // The game provides a pointer in r5. We need to write a bit of true there.
  REX_STORE_U32(ctx.r5.u32, 1);

  // Return 0 in r3 to tell the game the OS check completed successfully
  ctx.r3.u64 = 0;
}

// Override the ReXGlue kernel's default license check
REX_HOOK_RAW(__imp__XamContentGetLicenseMask) {
  static bool logged = false;
  if (!logged) {
    REXLOG_INFO("Intercepted XamContentGetLicenseMask! Spoofing full license...");
    logged = true;
  }

  // Grab the pointer from r3 BEFORE we overwrite the register
  uint32_t mask_ptr = ctx.r3.u32;

  // Write the "Full/Purchased" flag to that specific address
  REX_STORE_U32(mask_ptr, 0xFFFFFFFF);

  // Now it is safe to overwrite r3 with our Success return code
  ctx.r3.u64 = 0;
}

// Safe stubs for unimplemented Xbox Live dashboard UI calls (returning X_ERROR_FUNCTION_FAILED =
// 0x65B, matching ReXGlue's XamShowPartyUI/XamShowCommunitySessionsUI so the game cleanly dismisses
// the UI request in sub_821973E8 and returns control to the Main Menu instead of crashing).
namespace {
constexpr uint32_t kXErrorFunctionFailed = 0x0000065Bu;
}  // namespace

REX_HOOK_RAW(__imp__XamShowAchievementsUI) {
  static bool logged = false;
  if (!logged) {
    REXLOG_INFO("Intercepted XamShowAchievementsUI (offline recomp stub -> X_ERROR_FUNCTION_FAILED)");
    logged = true;
  }
  ctx.r3.u64 = kXErrorFunctionFailed;
}

REX_HOOK_RAW(__imp__XamShowFriendsUI) {
  static bool logged = false;
  if (!logged) {
    REXLOG_INFO("Intercepted XamShowFriendsUI (offline recomp stub -> X_ERROR_FUNCTION_FAILED)");
    logged = true;
  }
  ctx.r3.u64 = kXErrorFunctionFailed;
}

REX_HOOK_RAW(__imp__XamShowGamerCardUIForXUID) {
  static bool logged = false;
  if (!logged) {
    REXLOG_INFO("Intercepted XamShowGamerCardUIForXUID (offline recomp stub -> X_ERROR_FUNCTION_FAILED)");
    logged = true;
  }
  ctx.r3.u64 = kXErrorFunctionFailed;
}

REX_HOOK_RAW(__imp__XamShowPlayerReviewUI) {
  static bool logged = false;
  if (!logged) {
    REXLOG_INFO("Intercepted XamShowPlayerReviewUI (offline recomp stub -> X_ERROR_FUNCTION_FAILED)");
    logged = true;
  }
  ctx.r3.u64 = kXErrorFunctionFailed;
}

REX_HOOK_RAW(__imp__XamShowMarketplaceUI) {
  static bool logged = false;
  if (!logged) {
    REXLOG_INFO("Intercepted XamShowMarketplaceUI (offline recomp stub -> X_ERROR_FUNCTION_FAILED)");
    logged = true;
  }
  ctx.r3.u64 = kXErrorFunctionFailed;
}

REX_HOOK_RAW(__imp__XamShowQuickChatUI) {
  static bool logged = false;
  if (!logged) {
    REXLOG_INFO("Intercepted XamShowQuickChatUI (offline recomp stub -> X_ERROR_FUNCTION_FAILED)");
    logged = true;
  }
  ctx.r3.u64 = kXErrorFunctionFailed;
}

REX_HOOK_RAW(__imp__XamShowGameInviteUI) {
  static bool logged = false;
  if (!logged) {
    REXLOG_INFO("Intercepted XamShowGameInviteUI (offline recomp stub -> X_ERROR_FUNCTION_FAILED)");
    logged = true;
  }
  ctx.r3.u64 = kXErrorFunctionFailed;
}

extern "C" void __imp__sub_821C3130(PPCContext& ctx, uint8_t* base);
extern "C" void __imp__sub_82106640(PPCContext& ctx, uint8_t* base);
extern "C" void __imp__sub_82156748(PPCContext& ctx, uint8_t* base);
extern "C" void __imp__sub_82152E98(PPCContext& ctx, uint8_t* base);
extern "C" void __imp__sub_820FB758(PPCContext& ctx, uint8_t* base);
extern "C" void __imp__sub_821BEBE0(PPCContext& ctx, uint8_t* base);
extern "C" void __imp__sub_82198590(PPCContext& ctx, uint8_t* base);
extern "C" void __imp__sub_821458E8(PPCContext& ctx, uint8_t* base);

namespace {

uint32_t ComputeMinEdramTileBands(uint32_t width, uint32_t height, uint32_t msaa_samples) {
  // Xbox 360 Xenos EDRAM has 2,048 tiles (10 MB; 5,120 bytes/tile).
  // 32bpp color + 32bpp D24S8 depth use 2x tile count per band:
  //   1x MSAA: 80x16 px/tile
  //   2x MSAA: 80x8  px/tile
  //   4x MSAA: 40x8  px/tile
  const uint32_t aligned_w = (width + 7u) & ~7u;
  const uint32_t aligned_h = (height + 7u) & ~7u;
  const uint32_t tile_w = (msaa_samples >= 4u) ? 40u : 80u;
  const uint32_t tile_h = (msaa_samples >= 2u) ? 8u : 16u;
  const uint32_t width_tiles = (aligned_w + tile_w - 1u) / tile_w;

  for (uint32_t bands = 1u; bands < 15u; ++bands) {
    // Match sub_820FACC0's exact 32-pixel-aligned horizontal band partitioning.
    uint32_t max_band_h = 0u;
    if (bands == 1u) {
      max_band_h = aligned_h;
    } else {
      uint32_t prev_y = 0u;
      for (uint32_t i = 0u; i < bands; ++i) {
        const uint32_t next_y =
            (i + 1u == bands) ? aligned_h : (((((i + 1u) * aligned_h) / bands) + 31u) & ~31u);
        if (next_y > prev_y) {
          max_band_h = std::max(max_band_h, next_y - prev_y);
        }
        prev_y = next_y;
      }
    }
    const uint32_t height_tiles = (max_band_h + tile_h - 1u) / tile_h;
    if (width_tiles * height_tiles * 2u <= 2048u) {
      return bands;
    }
  }
  return 15u;
}

std::atomic<bool> g_in_fast_boot{false};

}  // namespace

// Direct3D_CreateDevice: sub_82100E38 hardcodes 1920x1080 in D3DPRESENT_PARAMETERS
// whenever fIsInterlaced == 0, ignoring VdQueryVideoMode. When the launcher provides
// an explicit guest resolution (480p / 720p / 1080p), override BackBufferWidth and
// BackBufferHeight before device creation so frontbuffer/backbuffer honor it.
REX_HOOK_RAW(sub_821C3130) {
  const auto ov = stf::GetLaunchOverrides();
  const uint32_t pp_addr = ctx.r7.u32;
  if (pp_addr != 0u && ov.width >= 640u && ov.height >= 480u) {
    const uint32_t orig_w = REX_LOAD_U32(pp_addr + 0u);
    const uint32_t orig_h = REX_LOAD_U32(pp_addr + 4u);
    REX_STORE_U32(pp_addr + 0u, ov.width);
    REX_STORE_U32(pp_addr + 4u, ov.height);
    static bool logged = false;
    if (!logged) {
      logged = true;
      REXLOG_INFO("Guest D3DPRESENT_PARAMETERS override: {}x{} -> {}x{}", orig_w, orig_h, ov.width,
                  ov.height);
    }
  }
  __imp__sub_821C3130(ctx, base);
}

// Engine display/render resolution descriptor init (sub_82106640):
// The engine stores a 16-entry native resolution table at 0x82002430 (12 bytes/entry:
// u32 width, u32 height, u8 is_wide). sub_82106788 scales ALL 2D/UI/3D coordinates
// between source mode enum (e.g. 13 = 1920x1080) and disp->mode_enum (0x824A0498+0).
// Passing the native mode enum matching the target resolution aligns BOTH 2D UI and
// 3D viewports cleanly without stretching or bottom-right offset.
REX_HOOK_RAW(sub_82106640) {
  const auto ov = stf::GetLaunchOverrides();
  constexpr uint32_t kResTableAddr = 0x82002430u;
  const uint32_t orig_r3 = ctx.r3.u32;
  const uint32_t orig_r4 = ctx.r4.u32;
  uint32_t best_mode = orig_r3;
  bool found_exact = false;
  if (ov.width >= 640u && ov.height >= 480u) {
    int best_score = 0x7FFFFFFF;
    for (uint32_t i = 0; i < 16u; ++i) {
      const uint32_t w = REX_LOAD_U32(kResTableAddr + i * 12u + 0u);
      const uint32_t h = REX_LOAD_U32(kResTableAddr + i * 12u + 4u);
      const uint8_t wide = REX_LOAD_U8(kResTableAddr + i * 12u + 8u);
      if (w == 0u || h == 0u) continue;
      if (w == ov.width && h == ov.height) {
        best_mode = i;
        found_exact = true;
        break;
      }
      int dw = static_cast<int>(w) - static_cast<int>(ov.width);
      int dh = static_cast<int>(h) - static_cast<int>(ov.height);
      int score = (dw < 0 ? -dw : dw) + (dh < 0 ? -dh : dh) * 4 + (wide ? 0 : 200);
      if (score < best_score) {
        best_score = score;
        best_mode = i;
      }
    }
    ctx.r3.u64 = best_mode;
    ctx.r4.u64 = best_mode;
  }

  __imp__sub_82106640(ctx, base);

  if (ov.width >= 640u && ov.height >= 480u) {
    static bool logged = false;
    if (!logged) {
      logged = true;
      const uint32_t sel_w = REX_LOAD_U32(0x824A0498u + 4u);
      const uint32_t sel_h = REX_LOAD_U32(0x824A0498u + 8u);
      REXLOG_INFO(
          "Guest mode enum override (sub_82106640): ({},{}) -> ({},{}) [{}x{}, exact={}, "
          "target={}x{}]",
          orig_r3, orig_r4, best_mode, best_mode, sel_w, sel_h, found_exact ? 1 : 0, ov.width,
          ov.height);
    }
  }
}

// 3D scene RenderTarget + viewport initializer (sub_82156748):
// Once-guarded diagnostic log confirming active display & 3D RT dimensions.
REX_HOOK_RAW(sub_82156748) {
  static bool logged = false;
  if (!logged) {
    logged = true;
    REXLOG_INFO("sub_82156748 init: disp={}x{} rt={}x{}", ctx.r4.u32, ctx.r5.u32, ctx.r6.u32,
                ctx.r7.u32);
  }
  __imp__sub_82156748(ctx, base);
}

// Model 2 arcade screen-size & viewport setup (sub_82152E98):
// Computes scale_x (+260), scale_y (+264), offset_x (+280), offset_y (+284),
// viewport_w (+288), and viewport_h (+292) for the 496x384 Model 2 gameplay
// area (used by both the 3D viewport in sub_82151590 and the 2D HUD layers in
// sub_821516D8 / sub_82151770 -> sub_821514C0). Full-16:9 XBLA menus
// (Title/Pause/Options) do not use this path. When screen_mode is WIDE_16_9
// or FULLSCREEN, expand the Model 2 viewport to fill 100% of the guest
// framebuffer edge-to-edge, removing the inner dark-blue XBLA borders and
// top/bottom overscan margin with zero GPU cost.
REX_HOOK_RAW(sub_82152E98) {
  const uint32_t m2_ctx = ctx.r3.u32;
  __imp__sub_82152E98(ctx, base);

  const auto ov = stf::GetLaunchOverrides();
  if (m2_ctx != 0u && ov.screen_mode != stf::ScreenMode::kOriginal) {
    const float m2_w = std::bit_cast<float>(REX_LOAD_U32(m2_ctx + 244u));
    const float m2_h = std::bit_cast<float>(REX_LOAD_U32(m2_ctx + 248u));
    const float disp_w = std::bit_cast<float>(REX_LOAD_U32(m2_ctx + 272u));
    const float disp_h = std::bit_cast<float>(REX_LOAD_U32(m2_ctx + 276u));
    if (m2_w > 0.0f && m2_h > 0.0f && disp_w > 0.0f && disp_h > 0.0f) {
      const float scale_x = disp_w / m2_w;
      const float scale_y = disp_h / m2_h;
      REX_STORE_U32(m2_ctx + 260u, std::bit_cast<uint32_t>(scale_x));
      REX_STORE_U32(m2_ctx + 264u, std::bit_cast<uint32_t>(scale_y));
      REX_STORE_U32(m2_ctx + 268u, std::bit_cast<uint32_t>(1.0f));
      REX_STORE_U32(m2_ctx + 280u, std::bit_cast<uint32_t>(0.0f));
      REX_STORE_U32(m2_ctx + 284u, std::bit_cast<uint32_t>(0.0f));
      REX_STORE_U32(m2_ctx + 288u, std::bit_cast<uint32_t>(disp_w));
      REX_STORE_U32(m2_ctx + 292u, std::bit_cast<uint32_t>(disp_h));
      static bool logged = false;
      if (!logged) {
        logged = true;
        REXLOG_INFO(
            "Expanded M2 viewport (sub_82152E98): {:.0f}x{:.0f} -> {:.0f}x{:.0f} "
            "(scale={:.3f}x{:.3f}, mode={})",
            m2_w, m2_h, disp_w, disp_h, scale_x, scale_y, static_cast<unsigned>(ov.screen_mode));
      }
    }
  }
}

// D3D9 Xenos GPR-reallocation workaround table builder (sub_821BEBE0):
// On real Xbox 360 silicon, SetShaderGPRCounts (sub_821BD848) emits an indirect
// buffer (+14188/+14192) loading a dummy VS/PS and a second indirect buffer
// (+15220/+15224) containing 24x PM4_DRAW_INDX_2(PointList, 1) draws to drain
// Xenos ALU threads. Sonic the Fighters calls SetShaderGPRCounts ~446-845 times
// per frame, causing 10,700-20,280 dummy Vulkan/D3D12 draw calls per frame.
// Replacing both workaround indirect buffers with a 1-dword PM4_TYPE2_NOP
// (0x80000000) cleanly eliminates all dummy draws and shader clobbers while
// keeping ExecuteIndirectBuffer's ring buffer valid (capacity=4).
REX_HOOK_RAW(sub_821BEBE0) {
  const uint32_t device = ctx.r3.u32;
  __imp__sub_821BEBE0(ctx, base);
  if (ctx.r3.u32 != 0u && device != 0u) {
    const uint32_t buf1_va = REX_LOAD_U32(device + 14184u);
    const uint32_t buf1_gpu = REX_LOAD_U32(device + 14192u);
    const uint32_t dummy_sh_len = REX_LOAD_U32(device + 14188u);
    const uint32_t dummy_draw_len = REX_LOAD_U32(device + 15220u);
    if (buf1_va != 0u && buf1_gpu != 0u) {
      constexpr uint32_t kPm4Type2Nop = 0x80000000u;
      REX_STORE_U32(buf1_va, kPm4Type2Nop);
      REX_STORE_U32(device + 14188u, (dummy_sh_len & 0xFF000000u) | 1u);
      REX_STORE_U32(device + 15220u, (dummy_draw_len & 0xFF000000u) | 1u);
      REX_STORE_U32(device + 15224u, buf1_gpu);
      static bool logged = false;
      if (!logged) {
        logged = true;
        REXLOG_INFO(
            "Bypassed Xenos GPR-drain workaround indirect buffers with PM4_TYPE2_NOP "
            "(dummy_shader_words={}->1, dummy_24x_pointlist_words={}->1)",
            dummy_sh_len & 0xFFFFFFu, dummy_draw_len & 0xFFFFFFu);
      }
    }
  }
}

// Engine RenderTarget configuration (sub_820FB758):
// Stock game passes flags=0x00070110 (7 predicated-tiling bands + 4x MSAA) for the
// main 3D scene RT, causing 7x draw call replays (~7,541 draws/frame). Adjust MSAA
// when 1x MSAA is selected and compute the minimum EDRAM-safe band count (1 band
// untiled at 480p/720p 1x MSAA, 2 bands at 480p 4x or 1080p 1x, 3 bands at 720p 4x).
REX_HOOK_RAW(sub_820FB758) {
  const uint32_t rt_mgr = ctx.r3.u32;
  const uint32_t rt_id = ctx.r4.u32;
  uint32_t width = ctx.r5.u32;
  uint32_t height = ctx.r6.u32;
  const uint32_t orig_flags = ctx.r7.u32;
  const uint32_t orig_tiles = (orig_flags >> 16) & 0xFu;
  const uint32_t orig_msaa_bits = orig_flags & 0x1Cu;

  if (rt_id != 0u && (orig_tiles > 1u || (orig_msaa_bits & 0x18u) != 0u)) {
    const uint32_t entry_addr = rt_mgr + (rt_id - 1u) * 420u;
    if (width == 0u) {
      width = REX_LOAD_U32(entry_addr + 20u);
    }
    if (height == 0u) {
      height = REX_LOAD_U32(entry_addr + 24u);
    }

    const auto ov = stf::GetLaunchOverrides();
    uint32_t new_flags = orig_flags;
    const uint32_t orig_msaa_x =
        (orig_msaa_bits & 0x10u) ? 4u : ((orig_msaa_bits & 0x08u) ? 2u : 1u);
    uint32_t new_msaa_x = orig_msaa_x;

    if (ov.force_1x_msaa) {
      new_flags = (new_flags & ~0x1Cu) | 0x04u;  // D3DMULTISAMPLE_NONE (1x)
      new_msaa_x = 1u;
    }

    const uint32_t new_tiles =
        (width > 0u && height > 0u) ? ComputeMinEdramTileBands(width, height, new_msaa_x) : orig_tiles;
    new_flags = (new_flags & ~0x000F0000u) | ((new_tiles & 0xFu) << 16);
    ctx.r7.u64 = new_flags;

    static uint32_t logged_mask = 0u;
    const uint32_t rt_bit = (rt_id < 32u) ? (1u << rt_id) : (1u << 31);
    if ((logged_mask & rt_bit) == 0u) {
      logged_mask |= rt_bit;
      REXLOG_INFO(
          "Guest 3D RT[{}] {}x{}: MSAA {}x -> {}x, tiling {} -> {} band(s) "
          "(flags 0x{:08X} -> 0x{:08X})",
          rt_id, width, height, orig_msaa_x, new_msaa_x, orig_tiles, new_tiles, orig_flags,
          new_flags);
    }
  }

  __imp__sub_820FB758(ctx, base);
}

// Boot loader + SEGA/Seizure logo state machine (sub_82198590, 23 states 0..22):
// States 0..3 solely load archive 7/8 and spawn the SEGA/Seizure slideshow at r3+84.
// States 4..21 perform all real boot initialization (archives, sound banks, Model 2
// ROMs, UI asset table, shader/save init) driven by the main update tick sub_821458E8.
// State 22 solely waits on sub_820F3628(r3+84) for the logo slideshow timer.
// When --stf.skip_intro_logos=true, we skip states 0..3 -> 4, enable g_in_fast_boot
// so sub_821458E8 pumps the ~190 loader ticks without per-tick VSync/Present stalls,
// and return 1 as soon as state == 22.
REX_HOOK_RAW(sub_82198590) {
  static auto boot_t0 = std::chrono::steady_clock::now();
  static bool started = false;
  static bool logged = false;

  const auto ov = stf::GetLaunchOverrides();
  const uint32_t obj = ctx.r3.u32;
  if (ov.skip_intro_logos) {
    uint32_t st = REX_LOAD_U32(obj + 76u);
    if (st == 0u) {
      REX_STORE_U32(obj + 76u, 4u);
      st = 4u;
      static bool skip_logged = false;
      if (!skip_logged) {
        skip_logged = true;
        REXLOG_INFO(
            "Fast boot active: skipping SEGA/Seizure intro logos (sub_82198590 state 0 -> 4)");
      }
    }
    if (!started) {
      started = true;
      boot_t0 = std::chrono::steady_clock::now();
      if (st < 18u) {
        g_in_fast_boot.store(true, std::memory_order_relaxed);
      }
    }
    // Stop multi-tick pumping before async XAM save-data open/close states (18..21)
    // so sub_821458E8 never pumps 64 ticks/frame across concurrent XAM content I/O.
    if (st >= 18u) {
      g_in_fast_boot.store(false, std::memory_order_relaxed);
    }
    if (st == 22u) {
      g_in_fast_boot.store(false, std::memory_order_relaxed);
      if (!logged) {
        logged = true;
        const auto total_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                                  std::chrono::steady_clock::now() - boot_t0)
                                  .count();
        REXLOG_INFO("Fast boot complete in {} ms (sub_82198590 state=22 -> Title Screen)",
                    total_ms);
      }
      ctx.r3.u64 = 1;
      return;
    }
  }
  __imp__sub_82198590(ctx, base);
  const uint32_t post_st = REX_LOAD_U32(obj + 76u);
  if (post_st >= 18u || ctx.r3.u32 != 0u) {
    g_in_fast_boot.store(false, std::memory_order_relaxed);
  }
  if (ctx.r3.u32 != 0u || post_st >= 22u) {
    if (ov.skip_intro_logos && !logged) {
      logged = true;
      const auto total_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                                std::chrono::steady_clock::now() - boot_t0)
                                .count();
      REXLOG_INFO("Fast boot complete in {} ms (sub_82198590 done -> Title Screen)", total_ms);
    }
  }
}

// Main update tick (sub_821458E8): during fast-boot asset loading (g_in_fast_boot),
// pump multiple update ticks per render frame (capped at 64 ticks / 32ms) so the
// ~190 boot-loader steps finish in ~1-5s instead of stalling on VdSwap per step.
REX_HOOK_RAW(sub_821458E8) {
  const uint64_t saved_lr = ctx.lr;
  __imp__sub_821458E8(ctx, base);
  if (g_in_fast_boot.load(std::memory_order_relaxed)) {
    const auto pump_t0 = std::chrono::steady_clock::now();
    for (int i = 0; i < 64 && g_in_fast_boot.load(std::memory_order_relaxed); ++i) {
      std::this_thread::yield();
      __imp__sub_821458E8(ctx, base);
      const auto elapsed_ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                                  std::chrono::steady_clock::now() - pump_t0)
                                  .count();
      if (elapsed_ms >= 32) {
        break;
      }
    }
  }
  ctx.lr = saved_lr;
}

#if defined(__ANDROID__) || defined(_WIN32)
extern "C" void __imp__sub_821C2900(PPCContext& ctx, uint8_t* base);

// D3D9 GPU fence busy-wait poll (cctpl + 32x db16cyc + cctpm). Yield briefly when
// the fence has not retired yet so Main XThread doesn't starve Vulkan worker/shader-
// compiler threads on 4-core CPUs (Windows) or thermally throttle mobile SoCs (Android).
REX_HOOK_RAW(sub_821C2900) {
  __imp__sub_821C2900(ctx, base);
  if (ctx.r3.u32 != 0) {
    static thread_local uint32_t spin_count = 0;
#ifdef __ANDROID__
    if ((++spin_count & 0x7u) == 0u) {
      std::this_thread::sleep_for(std::chrono::microseconds(200));
    } else {
      sched_yield();
    }
#elif defined(_WIN32)
    if ((++spin_count & 0x3u) == 0u) {
      SwitchToThread();
    } else {
#if defined(__x86_64__) || defined(_M_X64) || defined(__i386__) || defined(_M_IX86)
      _mm_pause();
#else
      std::this_thread::yield();
#endif
    }
#endif
  }
}
#endif
