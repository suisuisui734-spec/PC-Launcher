#!/usr/bin/env bash
set -euo pipefail

# Build Box64 for an ARM64 Debian/glibc userspace.
# Run inside the selected Debian 13 arm64 build environment.
# Pin an exact reviewed upstream commit; moving branches/tags are rejected.

BOX64_COMMIT="${BOX64_COMMIT:-9c1404fc011a3d11100d7ca4ad752e457c4030b9}"
if [[ ! "${BOX64_COMMIT}" =~ ^[0-9a-fA-F]{40}$ ]]; then
  echo "BOX64_COMMIT must be a full 40-character commit SHA" >&2
  exit 2
fi

if [[ "$(uname -m)" != "aarch64" ]]; then
  echo "This build profile must run inside an AArch64 build environment (uname -m = aarch64)." >&2
  exit 2
fi

if ! command -v cmake >/dev/null || ! command -v gcc >/dev/null || ! command -v git >/dev/null; then
  echo "Missing build tools. Install git, cmake, build-essential, and required Box64 dependencies first." >&2
  exit 2
fi

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="${ROOT}/.work/box64"
SOURCE="${WORK}/src"
BUILD="${WORK}/build"
OUT="${ROOT}/runtime/artifacts/box64-arm64-glibc"

mkdir -p "${WORK}" "${OUT}"

if [[ ! -d "${SOURCE}/.git" ]]; then
  git clone --filter=blob:none https://github.com/ptitSeb/box64.git "${SOURCE}"
fi

git -C "${SOURCE}" fetch --no-tags origin "${BOX64_COMMIT}"
git -C "${SOURCE}" checkout --detach "${BOX64_COMMIT}"
ACTUAL="$(git -C "${SOURCE}" rev-parse HEAD)"
if [[ "${ACTUAL}" != "${BOX64_COMMIT}" ]]; then
  echo "Checked-out Box64 commit does not match requested commit" >&2
  exit 3
fi

cmake -S "${SOURCE}" -B "${BUILD}" \
  -D ARM64=1 \
  -D BAD_SIGNAL=ON \
  -D CMAKE_BUILD_TYPE=RelWithDebInfo \
  -D CMAKE_C_COMPILER=gcc

cmake --build "${BUILD}" --parallel "${BUILD_JOBS:-2}"

BOX64_BIN="$(find "${BUILD}" -type f -name box64 -perm -u+x -print -quit)"
if [[ -z "${BOX64_BIN}" ]]; then
  echo "Build completed but executable box64 was not found" >&2
  exit 4
fi

install -m 0755 "${BOX64_BIN}" "${OUT}/box64"
sha256sum "${OUT}/box64" > "${OUT}/box64.sha256"
{
  printf 'upstream=https://github.com/ptitSeb/box64\n'
  printf 'commit=%s\n' "${ACTUAL}"
  printf 'architecture=aarch64\n'
  printf 'userspace=debian13-glibc\n'
  printf 'cmake_profile=ARM64=1;BAD_SIGNAL=ON;RelWithDebInfo;gcc\n'
  printf 'built_at_utc=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  printf 'sha256=%s\n' "$(cut -d' ' -f1 "${OUT}/box64.sha256")"
} > "${OUT}/build-info.txt"

echo "Box64 build artifact: ${OUT}/box64"
echo "Pinned upstream commit: ${ACTUAL}"
echo "This is a build artifact only; it has not been validated on Android/PRoot."
