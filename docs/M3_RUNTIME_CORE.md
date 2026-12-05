# M3 Runtime Core — baseline decision

Status: design decision recorded; no runtime binary is published yet.

## ARM64 Linux userspace baseline

Use **Debian 13 (trixie) arm64 minimal userspace** as the initial glibc environment for the Linux-side runtime.

Reasons:
- Debian 13 is the current stable Debian release and officially supports AArch64/arm64.
- It provides a conventional glibc-based Linux userspace for Box64 and Wine build/runtime dependencies.
- It avoids treating Android's Bionic/Termux environment as if it were a glibc Linux distribution.
- The base filesystem can be delivered separately from the APK and versioned independently.

This is a baseline selection, not a frozen artifact. Before publishing a rootfs package, pin the exact Debian snapshot/date, package versions, architecture, source metadata, archive byte size, SHA-256, and license notices. Do not use a moving mirror as the reproducibility identity.

References:
- Debian 13 release information: https://www.debian.org/releases/trixie/
- Debian 13 release notes: https://www.debian.org/releases/stable/release-notes/

## Execution model

- Android app remains an Android/Bionic application.
- Linux runtime files live under app-private storage.
- Linux processes are launched through a separately tested Linux userspace/PRoot integration layer; do not assume that chmod alone makes a file executable on every Android filesystem.
- The runtime installer must reject packages whose ABI, metadata, signature, or hashes do not match.
- Runtime activation must preserve the previous working version.
- The first smoke test is a harmless Linux ARM64 command and Box64's own diagnostic output; Wine prefix creation comes after that.

## Box64 build profile

Use only https://github.com/ptitSeb/box64.

For an ARM64 Linux environment hosted through chroot/PRoot, upstream's compile guide documents this profile:
- `ARM64=1`
- `BAD_SIGNAL=ON`
- `CMAKE_BUILD_TYPE=RelWithDebInfo`
- GCC toolchain inside the ARM64 Linux userspace

Do **not** use the native Termux `TERMUX=1` profile for this glibc runtime. Upstream explicitly says native Termux Box64 is experimental and will not run Linux binaries.

The helper script `scripts/build-box64-arm64.sh` defaults to reviewed upstream ARM64 DynaRec commit `9c1404fc011a3d11100d7ca4ad752e457c4030b9` (signal/x87 state restoration fix, 2026-12-03). It checks out a detached full SHA, not a moving branch or tag. An alternate full SHA may be supplied explicitly for a separately reviewed build.

Reference:
- Box64 compile guide: https://github.com/ptitSeb/box64/blob/main/docs/COMPILE.md

## Wine target

Wine 11.0 remains the first compatibility target, but the Android/PRoot runtime build is not yet pinned or integrated. Before building it:
1. Pin the exact Wine source tag/commit and source archive hash.
2. Record the WoW64 configuration and host/target architecture.
3. Confirm required 32-bit Windows support strategy; do not assume ARM64-only Wine automatically covers every legacy x86 application.
4. Build against the selected glibc userspace and record all configure flags and dependencies.
5. Validate a clean prefix and a small Windows test program before declaring support.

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

- [x] Select Debian 13 arm64 as the glibc userspace baseline.
- [x] Add a Box64 build helper that requires a full upstream commit SHA and uses the documented ARM64 Linux profile.
- [ ] Select and pin the exact Debian snapshot/rootfs package set.
- [x] Review and pin Box64 ARM64 DynaRec commit `9c1404fc011a3d11100d7ca4ad752e457c4030b9`; initial ARM64 CI build succeeded and artifact was uploaded.
- [ ] Add ELF architecture, dependency, and executable self-test results to the validated artifact (follow-up CI run).
- [ ] Pin Wine 11.0 source revision and build configuration.
- [ ] Produce reproducible archives and record exact byte sizes and SHA-256.
- [ ] Audit licenses and redistribution requirements.
- [ ] Provision the release signing key outside the repository; publish only its public key.
- [ ] Verify package signature, archive hash, metadata, and executable allowlist.
- [ ] Install on a physical ARM64 Android device and run a non-game smoke test.
- [ ] Confirm rollback and clean reinstall.

## Explicitly not done

Box64 has been compiled successfully on a GitHub-hosted ARM64 runner and uploaded as a temporary CI artifact. It has not yet passed the additional ELF/dependency checks or been validated on the target phone. Wine has not been built. No runtime URL, checksum, release signature, or payload size is published. DXVK and VKD3D-Proton remain in the later graphics milestone.
