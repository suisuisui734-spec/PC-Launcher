#!/usr/bin/env python3
"""Validate the Android-installable Debian rootfs ZIP before CI upload."""
import json
import posixpath
import sys
import zipfile

def inside_root(link_path, target):
    combined = target.lstrip("/") if target.startswith("/") else posixpath.join(posixpath.dirname(link_path), target)
    normalized = posixpath.normpath(combined)
    return normalized not in ("..",) and not normalized.startswith("../") and not normalized.startswith("/")

def main():
    if len(sys.argv) != 2:
        raise SystemExit("usage: validate-rootfs-zip.py ROOTFS_INSTALLER_ZIP")
    path = sys.argv[1]
    with zipfile.ZipFile(path) as archive:
        bad = archive.testzip()
        if bad is not None:
            raise SystemExit(f"CRC validation failed at {bad}")
        names = [item.filename for item in archive.infolist()]
        if len(names) != len(set(names)):
            raise SystemExit("ZIP contains duplicate entry paths")
        if "runtime.json" not in names:
            raise SystemExit("ZIP is missing runtime.json")
        metadata = json.loads(archive.read("runtime.json"))
        if (metadata.get("id"), metadata.get("abi"), metadata.get("version")) != (
            "debian13-arm64-glibc", "arm64-v8a", metadata.get("rootfs", {}).get("snapshot")
        ):
            raise SystemExit("Rootfs runtime identity does not match build metadata")
        if metadata.get("rootfs", {}).get("architecture") != "arm64":
            raise SystemExit("Rootfs architecture metadata mismatch")
        for required in ("dev/", "proc/", "sys/", "tmp/"):
            if required not in names:
                raise SystemExit(f"Required mountpoint missing: {required}")
        for path_name in names:
            if path_name.startswith("/") or "\\" in path_name or "\x00" in path_name:
                raise SystemExit(f"Unsafe ZIP path: {path_name!r}")
            parts = path_name.rstrip("/").split("/")
            if any(part in ("", ".", "..") for part in parts):
                raise SystemExit(f"Unsafe ZIP path segment: {path_name!r}")
        for link in metadata.get("symlinks", []):
            rel = link["path"]
            target = link["target"]
            if not inside_root(rel, target):
                raise SystemExit(f"Symlink escapes rootfs: {rel} -> {target}")
            info = archive.getinfo(rel)
            if info.file_size != 0:
                raise SystemExit(f"Symlink placeholder must be empty: {rel}")
        for executable in metadata.get("executables", []):
            if executable not in names:
                raise SystemExit(f"Executable is missing from ZIP: {executable}")
        if any(name in names for name in ("dev/console", "dev/null", "dev/zero")):
            raise SystemExit("Device nodes must not be included in an Android rootfs archive")
        print(f"zip_crc=ok")
        print(f"entries={len(names)}")
        print(f"executables={len(metadata.get('executables', []))}")
        print(f"symlinks={len(metadata.get('symlinks', []))}")
        print(f"archive_bytes={__import__('os').path.getsize(path)}")

if __name__ == "__main__":
    main()
