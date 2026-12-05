# Component inventory and integration plan

Sizes are deliberately not specified here: archive sizes vary by release, ABI, build options, compression, and included dependencies. Measure exact upstream artifacts before setting download-size promises.

| Component | Purpose | Initial status |
|---|---|---|
| Android/Kotlin app | Launcher and lifecycle | Scaffold |
| C++ / JNI | Native integration boundary | Scaffold |
| Box64 | x86_64 instruction translation on ARM64 | Official upstream selected; commit-pinned build helper added; no binary integrated |
| Box86 / 32-bit path | Legacy x86 compatibility | Research required |
| Wine WoW64 | Windows API compatibility | WineHQ 11.0 selected as source target; Android runtime build not done |
| ARM64 Linux userspace | Runtime environment | Debian 13 (trixie) arm64 selected as baseline; exact snapshot/rootfs artifact not pinned |
| Vulkan loader | Vulkan dispatch | Device validation required |
| DXVK | D3D9/10/11 to Vulkan | Planned |
| VKD3D-Proton | D3D12 to Vulkan | Planned |
| D8VK | D3D8 translation | Optional / evaluate |
| wined3d | OpenGL-based Direct3D fallback | Evaluate |
| Mesa components | Graphics support where applicable | Per-GPU evaluation |
| FAudio / OpenAL | Audio compatibility | Planned |
| VC++ / DirectX redistributables | Application prerequisites | Optional runtime packages |
| Shader/pipeline cache | Reduce repeat compilation | Planned |
| Runtime manager | Install, verify, switch, rollback | Early implementation; CI/device validation pending |
| Container/prefix manager | Create and manage isolated prefixes | Planned |
| Diagnostics | Logs, crash reports, capability checks | Planned |

## MediaTek / Mali note

Do not package Turnip as the default driver for Mali. Turnip targets Qualcomm Adreno. Start with the device's supported Vulkan driver, collect Vulkan capabilities, and test translation-layer compatibility before considering alternate Mesa components.

## Supply-chain requirements

For each dependency, record upstream URL, exact release/tag/commit, license, artifact SHA-256, ABI, build flags, patches, and redistribution constraints. Never silently substitute a different fork.


## Primary upstream sources

- Box64: https://github.com/ptitSeb/box64 — use this upstream only; pin an exact commit and record build flags before producing a package.
- Wine: https://gitlab.winehq.org/wine/wine — WineHQ source; Wine 11.0 is the initial stable target, not an Android-ready binary.
- Android NDK: https://developer.android.com/ndk — native app/JNI host integration.
- Wine release information: https://www.winehq.org/ — verify release tags and notices before packaging.

The source selections are not binary integrations. No runtime payload, exact Box64 commit, Wine build artifact, or verified package size is currently published.
