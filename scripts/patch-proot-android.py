#!/usr/bin/env python3
"""Apply narrow Android NDK compatibility patches to pinned Termux PRoot."""
import pathlib
import sys

loader = pathlib.Path(sys.argv[1])
text = loader.read_text()
old_decl = "static inline word_t basename(word_t string_)"
old_call = "name = basename(stmt->start.at_execfn);"
if text.count(old_decl) != 1 or text.count(old_call) != 1:
    raise SystemExit("Expected unique PRoot loader basename helper and call")
loader.write_text(text.replace(old_decl, "static inline word_t proot_basename(word_t string_)", 1)
                    .replace(old_call, "name = proot_basename(stmt->start.at_execfn);", 1))

source_root = loader.parent.parent
ashmem = source_root / "extension" / "ashmem_memfd" / "ashmem_memfd.c"
ashmem_text = ashmem.read_text()
if "#include <string.h>" not in ashmem_text:
    ashmem.write_text("#include <string.h>\n" + ashmem_text)
