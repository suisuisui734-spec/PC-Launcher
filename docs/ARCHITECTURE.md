# Architecture

## Current state

The first milestone is an Android application shell with a small C++ JNI library. This proves only that the Android/Kotlin-to-native boundary is in place. It does not execute Windows applications.

## Intended layers

1. **Android app** — launcher UI, permissions, storage access, lifecycle, logs.
2. **Core services** — process supervision, configuration, runtime registry, diagnostics.
3. **Linux environment** — ARM64 userspace, filesystem layout, mount/namespace strategy, and carefully validated execution environment.
4. **Windows compatibility** — Wine WoW64 and its required libraries/prefix lifecycle.
5. **CPU translation** — Box64 for x86_64-on-ARM64 and optional 32-bit support after ABI feasibility review.
6. **Graphics translation** — DXVK for supported D3D9/10/11 paths; VKD3D-Proton for supported D3D12 paths; wined3d fallback where appropriate.
7. **Host graphics** — Android Vulkan loader/driver integration. Qualcomm Turnip is not a Mali driver; Mali must be validated against the device's vendor Vulkan implementation and supported Mesa options.
8. **Input/audio** — touch/gamepad mapping, keyboard/mouse, audio routing, and latency diagnostics.

## Design constraints

- Keep upstream dependencies pinned and independently versioned.
- Do not combine arbitrary forks.
- Separate application code from runtime payloads.
- Verify archive entry types, paths, symlinks, permissions, checksums, and extraction rollback.
- Do not assume a driver or translation layer is universally compatible.
- Record device, Android build, driver version, game/API, settings, and logs for every benchmark.

## Runtime lifecycle (planned)

Download/import -> verify signature/hash -> inspect archive manifest -> extract to staging -> validate required files and executable permissions -> atomically activate -> create Wine prefix -> run diagnostics -> expose runtime to launcher.

A failed install must leave the previous working runtime untouched.
