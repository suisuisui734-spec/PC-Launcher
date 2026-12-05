#!/usr/bin/env python3
"""Create an Android-installable ZIP from a Debian rootfs.

ZIP does not carry portable symlink semantics. Symlink paths are represented
by empty placeholders and reconstructed from runtime.json after verified
extraction. Device nodes are intentionally excluded and supplied through
PRoot bind mounts at runtime.
"""
import json
import os
import posixpath
import stat
import sys
import zipfile
from pathlib import Path

MAX_EXECUTABLES = 4096
MAX_SYMLINKS = 4096

def safe_relative(path: str) -> str:
    value = path.replace(os.sep, "/").strip("/")
    parts = value.split("/")
    if not value or any(p in ("", ".", "..") for p in parts):
        raise SystemExit(f"Unsafe rootfs path: {path!r}")
    return value

def safe_link_target(link_path: str, target: str) -> None:
    if not target or "\x00" in target or "\\" in target:
        raise SystemExit(f"Unsafe symlink target for {link_path}: {target!r}")
    if target.startswith("/"):
        resolved = posixpath.normpath(target.lstrip("/"))
    else:
        resolved = posixpath.normpath(posixpath.join(posixpath.dirname(link_path), target))
    if resolved == ".." or resolved.startswith("../") or resolved.startswith("/"):
        raise SystemExit(f"Symlink escapes rootfs: {link_path} -> {target}")

def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit("usage: package-rootfs-zip.py ROOTFS_DIR OUTPUT_ZIP")
    root = Path(sys.argv[1]).resolve()
    output = Path(sys.argv[2]).resolve()
    if not root.is_dir():
        raise SystemExit(f"Rootfs directory not found: {root}")
    output.parent.mkdir(parents=True, exist_ok=True)

    executables = []
    symlinks = []
    entries = []
    for current, dirnames, filenames in os.walk(root, topdown=True, followlinks=False):
        dirnames.sort()
        filenames.sort()
        current_path = Path(current)
        kept_dirs = []
        for name in dirnames:
            full = current_path / name
            rel = safe_relative(full.relative_to(root).as_posix())
            if full.is_symlink():
                target = os.readlink(full)
                safe_link_target(rel, target)
                symlinks.append({"path": rel, "target": target})
                entries.append(("symlink", rel, full, 0))
            else:
                kept_dirs.append(name)
                entries.append(("directory", rel, full, stat.S_IMODE(full.stat().st_mode)))
        dirnames[:] = kept_dirs

        for name in filenames:
            full = current_path / name
            rel = safe_relative(full.relative_to(root).as_posix())
            st = full.lstat()
            if stat.S_ISLNK(st.st_mode):
                target = os.readlink(full)
                safe_link_target(rel, target)
                symlinks.append({"path": rel, "target": target})
                entries.append(("symlink", rel, full, 0))
            elif stat.S_ISREG(st.st_mode):
                mode = stat.S_IMODE(st.st_mode)
                if mode & 0o111:
                    executables.append(rel)
                entries.append(("file", rel, full, mode))
            else:
                # Device nodes, sockets and FIFOs are not materialized in app storage.
                continue

    if len(executables) > MAX_EXECUTABLES:
        raise SystemExit(f"Too many executable files: {len(executables)}")
    if len(symlinks) > MAX_SYMLINKS:
        raise SystemExit(f"Too many symlinks: {len(symlinks)}")

    metadata = {
        "id": "debian13-arm64-glibc",
        "version": os.environ.get("DEBIAN_SNAPSHOT", "20261201T000000Z"),
        "abi": "arm64-v8a",
        "executables": sorted(set(executables)),
        "symlinks": sorted(symlinks, key=lambda item: item["path"]),
        "rootfs": {
            "distribution": "Debian",
            "suite": "trixie",
            "architecture": "arm64",
            "libc": "glibc",
            "snapshot": os.environ.get("DEBIAN_SNAPSHOT", "20261201T000000Z"),
            "bindMounts": ["/dev", "/proc", "/sys"]
        }
    }

    temp = output.with_suffix(output.suffix + ".tmp")
    try:
        with zipfile.ZipFile(temp, "w", compression=zipfile.ZIP_DEFLATED,
                             compresslevel=6, allowZip64=True) as archive:
            for kind, rel, full, mode in entries:
                if kind == "directory":
                    info = zipfile.ZipInfo(rel + "/")
                    info.external_attr = ((stat.S_IFDIR | mode) & 0xFFFF) << 16
                    archive.writestr(info, b"")
                elif kind == "symlink":
                    info = zipfile.ZipInfo(rel)
                    info.compress_type = zipfile.ZIP_DEFLATED
                    info.external_attr = (stat.S_IFREG | 0o600) << 16
                    archive.writestr(info, b"")
                else:
                    info = zipfile.ZipInfo(rel)
                    info.compress_type = zipfile.ZIP_DEFLATED
                    info.external_attr = ((stat.S_IFREG | mode) & 0xFFFF) << 16
                    with full.open("rb") as source, archive.open(info, "w", force_zip64=True) as target:
                        while True:
                            chunk = source.read(1024 * 1024)
                            if not chunk:
                                break
                            target.write(chunk)
            archive.writestr("runtime.json", json.dumps(metadata, separators=(",", ":")).encode())
        os.replace(temp, output)
    finally:
        if temp.exists():
            temp.unlink()

    print(f"zip={output}")
    print(f"bytes={output.stat().st_size}")
    print(f"executables={len(metadata['executables'])}")
    print(f"symlinks={len(metadata['symlinks'])}")

if __name__ == "__main__":
    main()
