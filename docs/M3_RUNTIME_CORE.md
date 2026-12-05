# M3 — Runtime core and upstream integration plan

## Goal

Prepare a reproducible ARM64 Linux/Wine runtime that is installed separately from the Android APK. M3 is an integration contract and validation milestone; it does not claim that Windows programs run yet.

## Selected upstreams

| Component | Primary upstream | Current decision |
|---|---|---|
| Box64 | https://github.com/ptitSeb/box64 | Use the official project as the only Box64 source. Pin an exact commit before building. |
| Wine | https://gitlab.winehq.org/wine/wine | Use WineHQ source, with Wine 11.0 as the initial stable-version target. Pin the exact source tag/commit and build configuration. |
| Android NDK / Vulkan | https://developer.android.com/ndk | Keep the Android host bridge Bionic-native; use the device Vulkan implementation as the initial Mali graphics path. |

No third-party runtime binary or fork is approved by this document. A source repository is not proof that a ready-to-run Android binary exists.

## Runtime boundary

The app and its JNI library run as Android ARM64/Bionic code. The Windows compatibility environment is a separate ARM64 Linux userspace with its own glibc loader and libraries.

Planned execution chain:

1. Android app selects a verified runtime package and container.
2. The runtime environment provides the ARM64 Linux userspace and loader.
3. Box64 translates x86_64 Linux-side code for ARM64.
4. Wine provides Windows API compatibility and the WoW64 path.
5. A later graphics milestone connects supported Direct3D translation layers to the host Vulkan driver.

Do not treat Bionic and glibc as interchangeable. Do not point a glibc-linked runtime executable directly at Android's Bionic libraries. The exact userspace distribution and process-launch mechanism remain open until they pass device tests.

## Box64 constraints

- Build from the official ptitSeb/box64 repository and record the exact commit.
- Evaluate the upstream ARM64 DynaRec build option.
- Upstream documentation distinguishes generic ARM64 Linux builds from Android and Termux configurations. Native Termux support is described as experimental and is not a substitute for a glibc Linux userspace.
- Box64 is for x86_64 Linux binaries; it does not by itself provide Windows APIs.
- Do not claim 32-bit x86 compatibility from Box64 alone. The 32-bit path requires a separate compatibility decision and tests.

## Wine constraints

- WineHQ 11.0 is the initial stable source target, not a ready-made Android runtime archive.
- Build and test Wine against the selected ARM64 Linux userspace and the intended WoW64 architecture layout.
- Record configure flags, toolchain, build dependencies, patches, license notices, and the exact source revision.
- Validate wineboot, prefix creation, a small Windows test program, repeat launch, and logs before calling the runtime usable.

## Runtime package metadata

A runtime archive must include runtime.json at its root. In addition to id, version, and abi, the metadata may declare an explicit executables array:

    {
      "id": "box64-arm64",
      "version": "PINNED_BUILD_VERSION",
      "abi": "arm64-v8a",
      "executables": ["usr/local/bin/box64"]
    }

The installer ignores ZIP permission bits. It validates every declared path and sets owner-readable and owner-executable permissions only for those regular files. The list is bounded and rejects traversal, duplicates, missing files, and directories.

A successful chmod check does not prove Android will permit execution from the chosen app-private storage mount. A device test must launch a harmless runtime self-test and capture the actual execve result. If the mount or platform policy blocks execution, the storage/execution design must change; do not bypass Android security controls.

## Release gates

- [ ] Select and pin an ARM64 glibc userspace source and version.
- [ ] Pin Box64 commit and build profile.
- [ ] Pin Wine 11.0 source tag/commit and build configuration.
- [ ] Produce reproducible archives and record exact byte sizes and SHA-256.
- [ ] Audit licenses and redistribution requirements.
- [ ] Provision the release signing key outside the repository; publish only its public key.
- [ ] Verify package signature, archive hash, metadata, and executable allowlist.
- [ ] Install on a physical ARM64 Android device and run a non-game smoke test.
- [ ] Confirm rollback and clean reinstall.

## Explicitly not done

No Box64 or Wine binary has been imported, compiled, or validated on the target phone. No runtime URL, checksum, release signature, or payload size is published. DXVK and VKD3D-Proton remain in the later graphics milestone.
