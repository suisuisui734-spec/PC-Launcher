#!/usr/bin/env bash
set -euo pipefail

# Build Termux-maintained PRoot as a JNI-loadable ARM64 Android shared library.
# The main() entry point is renamed to proot_main(); the Android service process
# will isolate PRoot because upstream PRoot may call exit() on completion.

PROOT_VERSION="5.1.107.104"
PROOT_SHA256="7d4886c519b743afcdb30a0b796038c7bf58ecd3447e9edb517062ba3ca15de8"
TALLOC_VERSION="2.5.0"
TALLOC_SHA256="912afa237510ae542a7733998eb18a12bcda35ab6729c8e2ddb43e8d0ebab007"
SHMEM_VERSION="0.7"
SHMEM_SHA256="1e5ff8459bc0a8c229dd8a94b27d119987e09ef3414331c2b5ebfff20b98e867"
ANDROID_API="${ANDROID_API:-24}"

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="${ROOT}/.work/proot-android"
DOWNLOADS="${WORK}/downloads"
SRC="${WORK}/src"
DEPS="${WORK}/deps"
OUT="${ROOT}/runtime/artifacts/proot-android-arm64"
NDK="${ANDROID_NDK_HOME:-}"

if [[ -z "$NDK" || ! -d "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin" ]]; then
  echo "ANDROID_NDK_HOME must point to an installed Android NDK (linux-x86_64 host)." >&2
  exit 2
fi
if ! command -v curl >/dev/null || ! command -v unzip >/dev/null || ! command -v make >/dev/null; then
  echo "Missing curl, unzip, or make." >&2
  exit 2
fi

TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
CC="$TOOLCHAIN/aarch64-linux-android${ANDROID_API}-clang"
AR="$TOOLCHAIN/llvm-ar"
RANLIB="$TOOLCHAIN/llvm-ranlib"
STRIP="$TOOLCHAIN/llvm-strip"
OBJCOPY="$TOOLCHAIN/llvm-objcopy"
OBJDUMP="$TOOLCHAIN/llvm-objdump"
READELF="$TOOLCHAIN/llvm-readelf"
for tool in "$CC" "$AR" "$RANLIB" "$STRIP" "$OBJCOPY" "$OBJDUMP" "$READELF"; do
  [[ -x "$tool" ]] || { echo "NDK tool not found: $tool" >&2; exit 2; }
done

mkdir -p "$DOWNLOADS" "$SRC" "$DEPS/include" "$DEPS/lib" "$OUT"

fetch_verified() {
  local url="$1" target="$2" expected="$3"
  if [[ ! -f "$target" ]]; then
    curl --fail --location --retry 3 --output "$target" "$url"
  fi
  echo "$expected  $target" | sha256sum --check --status || {
    rm -f "$target"
    echo "SHA-256 mismatch for $target" >&2
    exit 3
  }
}

fetch_verified "https://github.com/termux/proot/archive/refs/tags/v${PROOT_VERSION}.zip" \
  "$DOWNLOADS/proot-${PROOT_VERSION}.zip" "$PROOT_SHA256"
fetch_verified "https://www.samba.org/ftp/talloc/talloc-${TALLOC_VERSION}.tar.gz" \
  "$DOWNLOADS/talloc-${TALLOC_VERSION}.tar.gz" "$TALLOC_SHA256"
fetch_verified "https://github.com/termux/libandroid-shmem/archive/refs/tags/v${SHMEM_VERSION}.tar.gz" \
  "$DOWNLOADS/libandroid-shmem-${SHMEM_VERSION}.tar.gz" "$SHMEM_SHA256"

rm -rf "$SRC/proot" "$SRC/talloc" "$SRC/libandroid-shmem"
mkdir -p "$SRC/proot" "$SRC/talloc" "$SRC/libandroid-shmem"
unzip -q "$DOWNLOADS/proot-${PROOT_VERSION}.zip" -d "$SRC/proot"
tar -xzf "$DOWNLOADS/talloc-${TALLOC_VERSION}.tar.gz" -C "$SRC/talloc" --strip-components=1
tar -xzf "$DOWNLOADS/libandroid-shmem-${SHMEM_VERSION}.tar.gz" -C "$SRC/libandroid-shmem" --strip-components=1
PROOT_SRC="$SRC/proot/proot-${PROOT_VERSION}"

python3 "$ROOT/scripts/patch-proot-android.py" "$PROOT_SRC/src/loader/loader.c"

# Termux's official cross-answers for talloc, adapted from its package recipe.
cat > "$SRC/talloc/cross-answers.txt" <<'ANSWERS'
Checking uname sysname type: "Linux"
Checking uname machine type: "dontcare"
Checking uname release type: "dontcare"
Checking uname version type: "dontcare"
Checking simple C program: OK
building library support: OK
Checking for large file support: OK
Checking for -D_FILE_OFFSET_BITS=64: OK
Checking for WORDS_BIGENDIAN: OK
Checking for C99 vsnprintf: OK
Checking for HAVE_SECURE_MKSTEMP: OK
rpath library support: OK
-Wl,--version-script support: FAIL
Checking correct behavior of strtoll: OK
Checking correct behavior of strptime: OK
Checking for HAVE_IFACE_GETIFADDRS: OK
Checking for HAVE_IFACE_IFCONF: OK
Checking for HAVE_IFACE_IFREQ: OK
Checking getconf LFS_CFLAGS: OK
Checking for large file support without additional flags: OK
Checking for working strptime: OK
Checking for HAVE_SHARED_MMAP: OK
Checking for HAVE_MREMAP: OK
Checking for HAVE_INCOHERENT_MMAP: OK
Checking getconf large file support flags work: OK
ANSWERS

(
  cd "$SRC/talloc"
  CC="$CC" AR="$AR" RANLIB="$RANLIB" ./configure \
    --prefix="$DEPS" --disable-rpath --disable-python \
    --cross-compile --cross-answers=cross-answers.txt
  CFLAGS="-fPIC -O2" make --jobs="${BUILD_JOBS:-2}"
  make install
  rm -f "$DEPS/lib/libtalloc.so" "$DEPS/lib/libtalloc.so."*
  (cd bin/default && "$AR" rcs "$DEPS/lib/libtalloc.a" talloc*.o)
)

(
  cd "$SRC/libandroid-shmem"
  python3 "$ROOT/scripts/patch-libandroid-shmem.py" shmem.c
  make clean
  make CC="$CC" AR="$AR" CFLAGS="-fPIC -std=c11 -Wall -Wextra -include fcntl.h"
  install -m 0644 libandroid-shmem.a "$DEPS/lib/libandroid-shmem.a"
  install -Dm 0644 shm.h "$DEPS/include/sys/shm.h"
)

# Expose the upstream CLI entry as a callable symbol for the JNI bridge.
python3 - "$PROOT_SRC/src/cli/cli.c" <<'PY'
import pathlib, sys
path = pathlib.Path(sys.argv[1])
text = path.read_text()
old = "int main(int argc, char *const argv[])"
new = "int proot_main(int argc, char *const argv[])"
if text.count(old) != 1:
    raise SystemExit("Expected exactly one upstream PRoot main() entry point")
path.write_text(text.replace(old, new, 1))
PY

make -C "$PROOT_SRC/src" clean
make -C "$PROOT_SRC/src" --jobs="${BUILD_JOBS:-2}" \
  CC="$CC" AR="$AR" RANLIB="$RANLIB" STRIP="$STRIP" \
  OBJCOPY="$OBJCOPY" OBJDUMP="$OBJDUMP" \
  CPPFLAGS="-D_FILE_OFFSET_BITS=64 -D_GNU_SOURCE -DARG_MAX=131072 -DVERSION=\\\"$PROOT_VERSION\\\" -I. -I$DEPS/include" \
  CFLAGS="-fPIC -O2 -Wall -Wextra -DWITH_LIBANDROID_SHMEM" \
  LDFLAGS="-shared -L$DEPS/lib -ltalloc -landroid-shmem -llog -landroid -Wl,-z,noexecstack" \
  PROOT_WITH_LIBANDROID_SHMEM=true

install -m 0755 "$PROOT_SRC/src/proot" "$OUT/libproot.so"
"$READELF" -h "$OUT/libproot.so" > "$OUT/elf-header.txt"
grep -q "AArch64" "$OUT/elf-header.txt" || {
  echo "PRoot library is not AArch64" >&2
  exit 4
}
grep -q "DYN" "$OUT/elf-header.txt" || {
  echo "PRoot output is not a shared ELF object" >&2
  exit 4
}
"$READELF" --dyn-syms "$OUT/libproot.so" > "$OUT/dynamic-symbols.txt"
grep -q "proot_main" "$OUT/dynamic-symbols.txt" || {
  echo "Exported proot_main symbol was not found" >&2
  exit 5
}
"$READELF" -d "$OUT/libproot.so" > "$OUT/dynamic-dependencies.txt"
(cd "$OUT" && sha256sum libproot.so > libproot.so.sha256)
cp "$PROOT_SRC/COPYING" "$OUT/PRoot-COPYING"
cp "$SRC/libandroid-shmem/LICENSE" "$OUT/libandroid-shmem-LICENSE"
if [[ -f "$SRC/talloc/COPYING" ]]; then
  cp "$SRC/talloc/COPYING" "$OUT/talloc-COPYING"
elif [[ -f /usr/share/common-licenses/LGPL-3 ]]; then
  cp /usr/share/common-licenses/LGPL-3 "$OUT/talloc-COPYING"
else
  echo "LGPL-3 license text for talloc is missing from the build host" >&2
  exit 6
fi
cat > "$OUT/talloc-LICENSE-NOTICE.txt" <<'NOTICE'
talloc 2.5.0
Copyright (C) Andrew Tridgell and the Samba Team.
The talloc library is licensed under the GNU Lesser General Public License,
version 3 or (at your option) any later version (LGPL-3.0-or-later).
See talloc-COPYING for the complete license text.
Source: https://www.samba.org/ftp/talloc/talloc-2.5.0.tar.gz
NOTICE
{
  printf 'proot_source=https://github.com/termux/proot\n'
  printf 'proot_version=%s\n' "$PROOT_VERSION"
  printf 'proot_source_sha256=%s\n' "$PROOT_SHA256"
  printf 'talloc_version=%s\n' "$TALLOC_VERSION"
  printf 'talloc_source_sha256=%s\n' "$TALLOC_SHA256"
  printf 'libandroid_shmem_version=%s\n' "$SHMEM_VERSION"
  printf 'libandroid_shmem_source_sha256=%s\n' "$SHMEM_SHA256"
  printf 'android_api=%s\n' "$ANDROID_API"
  printf 'architecture=arm64-v8a\n'
  printf 'output_type=JNI-loadable shared library; entry=proot_main\n'
  printf 'sha256=%s\n' "$(cut -d' ' -f1 "$OUT/libproot.so.sha256")"
} > "$OUT/build-info.txt"

echo "PRoot Android ARM64 shared library built: $OUT/libproot.so"
echo "This artifact still requires Android JNI/service integration and a physical-device ptrace test."
