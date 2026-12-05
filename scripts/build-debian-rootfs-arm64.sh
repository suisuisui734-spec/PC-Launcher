#!/usr/bin/env bash
set -euo pipefail

# Create a minimal Debian 13 ARM64 glibc userspace on a native ARM64 Linux runner.
# This is a build artifact only; it is not yet an Android-installable runtime.

SNAPSHOT="${DEBIAN_SNAPSHOT:-20261201T000000Z}"
SUITE="trixie"
ARCH="arm64"
MIRROR="https://snapshot.debian.org/archive/debian/${SNAPSHOT}"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="${ROOT}/.work/debian-rootfs"
TARGET="${WORK}/rootfs"
OUT="${ROOT}/runtime/artifacts/debian13-arm64-glibc"
ARCHIVE="${OUT}/debian13-arm64-glibc-${SNAPSHOT}.tar.zst"
INSTALLER_ZIP="${OUT}/debian13-arm64-glibc-${SNAPSHOT}-installer.zip"

if [[ "$(uname -m)" != "aarch64" ]]; then
  echo "A native AArch64 Linux runner is required; refusing cross-architecture rootfs build." >&2
  exit 2
fi
if [[ "$(id -u)" -ne 0 ]]; then
  echo "Run this script as root (for CI: sudo bash scripts/build-debian-rootfs-arm64.sh)." >&2
  exit 2
fi
for tool in debootstrap tar zstd sha256sum dpkg-query; do
  command -v "$tool" >/dev/null || { echo "Missing required tool: $tool" >&2; exit 2; }
done
if [[ ! "$SNAPSHOT" =~ ^[0-9]{8}T[0-9]{6}Z$ ]]; then
  echo "DEBIAN_SNAPSHOT must be a timestamp like 20261201T000000Z" >&2
  exit 2
fi

mkdir -p "$WORK" "$OUT"
if [[ -e "$TARGET" ]]; then
  echo "Refusing to reuse existing target: $TARGET (remove it explicitly first)" >&2
  exit 3
fi
mkdir -p "$TARGET"

cleanup() {
  if [[ "${KEEP_ROOTFS:-0}" != "1" ]]; then rm -rf "$TARGET"; fi
}
trap cleanup EXIT

# Keep the first userspace small. Graphics, Wine and Box64 are separate versioned packages.
debootstrap \
  --arch="$ARCH" \
  --variant=minbase \
  --include=ca-certificates,locales,libstdc++6,zlib1g,libgcc-s1,libunwind8,libzstd1 \
  "$SUITE" "$TARGET" "$MIRROR"

# Device nodes are omitted; PRoot binds the Android host /dev, /proc and /sys.
find "$TARGET/dev" -mindepth 1 -maxdepth 1 -exec rm -rf -- {} +
install -d -m 0755 "$TARGET/dev/pts" "$TARGET/dev/shm"
install -d -m 1777 "$TARGET/tmp"

install -d "$TARGET/usr/share/pcgame"
cat > "$TARGET/usr/share/pcgame/rootfs-build-info.txt" <<INFO
distribution=Debian
suite=$SUITE
architecture=$ARCH
libc=glibc
snapshot=$SNAPSHOT
mirror=$MIRROR
created_utc=$(date -u +%Y-%m-%dT%H:%M:%SZ)
INFO

chroot "$TARGET" dpkg-query -W -f='${binary:Package}\t${Version}\n' | sort > "$OUT/packages.tsv"
cp "$TARGET/usr/share/pcgame/rootfs-build-info.txt" "$OUT/build-info.txt"

# Normalize filesystem mtimes to make archive metadata stable. Package payloads remain untouched.
find "$TARGET" -xdev -exec touch -h -d '@0' {} +
tar --sort=name --format=posix --mtime='@0' --owner=0 --group=0 --numeric-owner \
  --pax-option=delete=atime,delete=ctime -C "$TARGET" -cf - . | zstd -19 -T0 -o "$ARCHIVE"

sha256sum "$ARCHIVE" > "$ARCHIVE.sha256"
DEBIAN_SNAPSHOT="$SNAPSHOT" python3 "$ROOT/scripts/package-rootfs-zip.py" "$TARGET" "$INSTALLER_ZIP"
python3 "$ROOT/scripts/validate-rootfs-zip.py" "$INSTALLER_ZIP"
sha256sum "$INSTALLER_ZIP" > "$INSTALLER_ZIP.sha256"
printf 'archive=%s\n' "$ARCHIVE"
printf 'bytes=%s\n' "$(stat -c '%s' "$ARCHIVE")"
printf 'sha256=%s\n' "$(cut -d' ' -f1 "$ARCHIVE.sha256")"
echo "Debian rootfs archive created. Android/PRoot execution has not been validated."
