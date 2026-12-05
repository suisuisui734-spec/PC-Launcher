# Android PRoot integration

## Selected upstream inputs

This integration uses the Android-maintained Termux PRoot source, not an unrelated emulator fork.

| Component | Pin | Source archive SHA-256 | License |
|---|---|---|---|
| PRoot | 5.1.107.104 (termux/proot tag v5.1.107.104) | 7d4886c519b743afcdb30a0b796038c7bf58ecd3447e9edb517062ba3ca15de8 | GPL-2.0 |
| talloc | 2.5.0 | 912afa237510ae542a7733998eb18a12bcda35ab6729c8e2ddb43e8d0ebab007 | GPL-3.0 |
| libandroid-shmem | 0.7 | 1e5ff8459bc0a8c229dd8a94b27d119987e09ef3414331c2b5ebfff20b98e867 | BSD-3-Clause |

Build helper: scripts/build-proot-android-arm64.sh  
Source compatibility patch: scripts/patch-libandroid-shmem.py  
CI: .github/workflows/proot-android-arm64.yml

The helper cross-compiles an ARM64 Android shared library with NDK 28.2.13676358, Android API 24, and statically links talloc and libandroid-shmem. PRoot's CLI entry is renamed from main to proot_main so an Android JNI bridge can invoke it without calling execve() on an app-private executable.

## Process isolation

Upstream PRoot can call exit() when its traced command completes. Therefore, the JNI call is designed to run only in the dedicated Android service process :proot, never inside the launcher UI process.

The native bridge loads libproot.so with dlopen, resolves proot_main, redirects output to an app-private log, and sets TMPDIR to an app-private directory. The Termux shared-memory source patch uses this TMPDIR for its ashmem key-link bookkeeping instead of assuming a global /tmp directory.

## Rootfs contract

The Debian 13 rootfs is installed below app-private storage. The Android installer reconstructs validated symlinks from runtime.json; it does not create device nodes. PRoot must bind the Android host's /dev, /proc, and /sys into the guest rootfs.

The first diagnostic command is intentionally small:

- /bin/sh
- uname -m
- getconf GNU_LIBC_VERSION

A successful cloud compilation is not proof that ptrace is permitted on a particular Android kernel or that the guest loader works on a phone.

## Release and validation gates

- [x] Pin official Termux PRoot and dependency source archives with SHA-256.
- [x] Add Android NDK build helper and CI workflow.
- [x] Add isolated service and JNI bridge scaffolding.
- [x] Add safe rootfs ZIP symlink reconstruction and a smoke-test command.
- [x] Pass PRoot Android shared-library build CI (run #12; artifact uploaded).
- [x] Package the built libproot.so into the debug APK and verify its ARM64 ELF, proot_main symbol, Android system dependencies, and license assets (Android CI run #116; artifact inspected).
- [ ] Run the Linux smoke test on a physical ARM64 Android device.
- [ ] Verify ptrace, /dev/shm, /proc, /sys, and app-private TMPDIR behavior.
- [ ] Run Box64 from inside the rootfs through PRoot.
- [ ] Only then proceed to Wine prefix creation.

## Licensing note

Before redistributing a combined APK, review the GPL obligations for PRoot and talloc and include the corresponding license texts and the exact corresponding source (including local patches and build scripts). Do not treat the build artifact as ready for public release until this audit is complete.

## Current limitation

The PRoot build pipeline exposed Android NDK compatibility issues: a local loader helper collided with the NDK basename declaration, and an upstream ashmem extension omitted its string header. The loader helper is renamed in a narrow source patch, and the missing header is added only to the affected C file (not globally, because PRoot also assembles a freestanding loader). The PRoot shared library and debug APK packaging now pass CI. The APK was inspected: lib/arm64-v8a/libproot.so is ARM64, exports proot_main, and depends only on Android system libraries. License texts are present in assets/licenses/proot. This is still a debug artifact, not a device-validated release. Physical-device ptrace/rootfs execution remains the next gate.
