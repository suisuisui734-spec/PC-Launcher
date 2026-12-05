# Runtime payloads

Large binary runtime archives are intentionally not committed to this repository.

The Android runtime package manager accepts signed, versioned ZIP packages delivered over HTTPS. See [docs/RUNTIME_PACKAGES.md](../docs/RUNTIME_PACKAGES.md) for the manifest schema, signature format, archive layout, limits, and activation/rollback behavior.

Each runtime package must include a root-level `runtime.json` with its ID, version, and ABI. Each manifest must identify the exact upstream source and release, license, archive size, SHA-256, and signing signature.

No runtime payload or release-signing key is currently included. The installer intentionally refuses installation until the trusted public key is provisioned.


## Current build recipes

- Debian 13 ARM64 glibc rootfs: `scripts/build-debian-rootfs-arm64.sh`
- CI workflow: `.github/workflows/debian-rootfs-arm64.yml`
- Default snapshot: `20261201T000000Z`

The rootfs archive is generated as a temporary CI artifact, not committed to Git and not yet offered by the in-app installer. Its archive hash and package inventory are uploaded beside it. Do not treat a successful cloud build as proof of PRoot execution on Android.


## Android-installable rootfs package format

The Debian build now also emits `*-installer.zip`. It contains regular rootfs files and a root-level `runtime.json` with executable allowlist and symlink targets. Device nodes are omitted; PRoot must bind the Android host's `/dev`, `/proc`, and `/sys`. The Android package manager recreates validated symlinks after ZIP extraction.

The ZIP is not published as a downloadable runtime: the ECDSA release key remains unconfigured and PRoot execution is not yet integrated or device-tested.
