# Runtime package format and installer (M2)

Runtime archives are delivered separately from the base APK. The first supported archive format is ZIP. Packages are architecture-specific and currently limited to `arm64-v8a`.

## Signed manifest

A manifest is UTF-8 JSON with these required fields:

```json
{
  "id": "wine-wow64",
  "version": "11.0.0",
  "url": "https://downloads.example.invalid/wine-wow64-11.0.0.zip",
  "archiveSha256": "<64 hexadecimal characters>",
  "archiveSize": 123456789,
  "abi": "arm64-v8a",
  "format": "zip",
  "signature": "<base64 ECDSA signature>"
}
```

The ECDSA signature uses SHA256withECDSA over the exact UTF-8 canonical payload, with fields joined by a single LF and no trailing LF:

`id\nversion\nurl\nlowercase(archiveSha256)\narchiveSize\nabi\nformat`

The public key is an X.509-encoded EC public key pinned in `RuntimeTrust.PUBLIC_KEY_X509_BASE64`. It is intentionally empty in this scaffold. **Installation fails closed until a real release key is provisioned.** Never ship a private signing key in the APK or repository.

## Archive layout

Each package must contain a root-level `runtime.json` file:

```json
{
  "id": "wine-wow64",
  "version": "11.0.0",
  "abi": "arm64-v8a",
  "executables": ["usr/local/bin/box64", "usr/local/bin/wine"]
}
```

Runtime files are extracted below the package version directory. The installer does not execute scripts during extraction.

## Installer safety

- HTTPS only; redirects are bounded and cannot downgrade to HTTP.
- Manifest size and archive size are bounded.
- Signature is checked before downloading the runtime archive.
- Archive SHA-256 and exact byte count are checked before extraction.
- ZIP permission bits are not relied upon. A bounded `executables` allowlist in `runtime.json` is path-validated; only declared regular files are made owner-readable and owner-executable.
- Optional `symlinks` metadata is fully validated before link creation; symlink targets that escape the runtime root or create symlink-parent collisions are rejected.
- ZIP paths are normalized and checked against the staging root.
- Absolute paths, drive prefixes, backslashes, NULs, dot segments, duplicate entries, and path traversal are rejected.
- Entry count, per-entry expanded bytes, and total expanded bytes are bounded.
- Extraction occurs in a private staging directory on the same app storage volume.
- Runtime activation uses a same-volume directory rename to a new immutable version directory, then persists the active-version pointer. Existing versions are never overwritten.
- Previous versions are retained and a rollback operation switches the active pointer back.
- Incomplete downloads and staging directories are cleaned up after failure. Extraction also stops before consuming the configured minimum free-space reserve.

Android's ZIP stream API exposes entries as files/directories, not Unix symlinks. Rootfs packages therefore store symlink placeholders and a signed `symlinks` table in `runtime.json`; the installer reconstructs links after all regular entries are safely extracted. Device nodes are never created by the app.

## Current limitations

- The release public key has not been provisioned, so downloads are deliberately locked.
- This is not a runtime payload. No Wine/Box64/DXVK archive is included.
- Rootfs ZIP creation and symlink reconstruction require CI and physical-device testing before release.
- Package metadata checks ABI and identity against the signed manifest. Declared executable paths are validated and permissioned, but actual `execve` success must still be tested on each Android storage/device configuration.
