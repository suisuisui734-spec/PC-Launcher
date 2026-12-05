# Roadmap

## M0 — Repository and app scaffold
- [x] Create Android project layout
- [x] Add Kotlin launcher shell
- [x] Add C++ JNI bridge
- [x] Document architecture and dependency inventory
- [ ] Generate and commit Gradle wrapper
- [x] Build debug APK in CI (initial debug build passed; latest test-enabled CI pending)
- [ ] Install and launch on a physical ARM64 device

## M1 — Device capability and diagnostics
- [x] Read ABI, Android version, RAM, storage, Vulkan API/device/driver information
- [ ] Add structured log collection
- [ ] Add safe storage and runtime directory management
- [ ] Add device capability report export

## M2 — Runtime package manager
- [x] Define signed runtime manifest format
- [x] Verify SHA-256 before extraction
- [x] Reject path traversal, duplicate paths, and unsafe ZIP entry paths
- [x] Extract to staging and activate by same-volume directory rename
- [x] Support active-version rollback and cleanup of interrupted staging/download files

M2 implementation note: installer code is committed. It supports signed HTTPS ZIP manifests, bounded downloads and extraction, SHA-256 verification, staging, active-version switching, and rollback. The pinned release public key is intentionally blank, so installs fail closed until a real key is provisioned. CI and device validation remain pending.

## M3 — Runtime core and Linux/Wine foundation
- [x] Select official upstream sources for Box64 and WineHQ
- [x] Define explicit executable metadata and safe permission application
- [x] Select ARM64 glibc userspace baseline (Debian 13 arm64; exact snapshot still pending)
- [x] Build pinned Box64 ARM64 on native ARM64 CI; validate ELF, shared libraries, and version self-test
- [ ] Pin Wine 11.0 source revision and validate WoW64 build
- [ ] Verify runtime package signature, executable launch, and rollback on a physical device
- [x] Add isolated PRoot JNI/service scaffolding and a Linux smoke-test command
- [x] Pass pinned Termux PRoot Android shared-library build CI
- [x] Package PRoot into the debug APK and inspect ARM64 ELF/symbols/licenses
- [ ] Verify ptrace/rootfs execution on a physical device
- [ ] Implement prefix creation and health checks

M3 implementation note: Debian 13 arm64 is the selected glibc userspace baseline. Box64 is pinned to upstream commit `9c1404fc011a3d11100d7ca4ad752e457c4030b9`; ARM64 CI build, ELF/dependency checks, and version self-test passed. A Debian snapshot-pinned rootfs builder is committed. PRoot's Android shared library is now packaged in the debug APK and the packaged ELF, proot_main symbol, Android dependencies, and license assets were inspected successfully. Neither PRoot execution nor the Debian rootfs has been tested on the target phone. Executable permissions are applied only to explicit, validated files from hash-verified package metadata.

## M4 — CPU and graphics
- [ ] Package validated Box64 as a signed runtime component and test launch through the Android execution layer
- [ ] Validate Vulkan host capabilities
- [ ] Integrate DXVK and test supported D3D9/10/11 cases
- [ ] Evaluate VKD3D-Proton and D3D12 device requirements
- [ ] Add a documented fallback matrix

## M5 — User experience and game profiles
- [ ] Game library and executable picker
- [ ] Per-game profiles
- [ ] Touch/gamepad mapping
- [ ] Resolution and display controls
- [ ] Performance overlay and frame-time logging

## Release gate

A release is not considered functional until a clean install, runtime verification, prefix creation, test application launch, log capture, and repeat-launch test pass on the declared device matrix.


M3.4 implementation note: the Debian rootfs now has a ZIP installer format with executable and symlink metadata. The Android installer recreates validated symlinks after extraction; special device nodes are omitted for PRoot host bind mounts. A pinned Termux PRoot build pipeline and isolated JNI service have been added. The PRoot ARM64 Android shared-library build and debug APK packaging pass CI; the APK was inspected and contains the ARM64 library plus license assets. Physical-device ptrace/rootfs execution remains pending.
