#!/usr/bin/env python3
"""Apply narrowly scoped Android NDK namespace compatibility patch to PRoot."""
import pathlib
import sys

path = pathlib.Path(sys.argv[1])
text = path.read_text()
old_decl = "static inline word_t basename(word_t string_)"
old_call = "name = basename(stmt->start.at_execfn);"
if text.count(old_decl) != 1 or text.count(old_call) != 1:
    raise SystemExit("Expected unique PRoot loader basename helper and call")
text = text.replace(old_decl, "static inline word_t proot_basename(word_t string_)", 1)
text = text.replace(old_call, "name = proot_basename(stmt->start.at_execfn);", 1)
path.write_text(text)
