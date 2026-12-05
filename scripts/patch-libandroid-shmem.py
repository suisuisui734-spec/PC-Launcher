#!/usr/bin/env python3
"""Apply the app-private TMPDIR patch to the pinned Termux libandroid-shmem source."""
import pathlib
import sys

path = pathlib.Path(sys.argv[1])
text = path.read_text()
text = text.replace("#include <paths.h>\n", "")
text = text.replace('#define ASHV_KEY_SYMLINK_PATH _PATH_TMP "ashv_key_%d"\n', "")
old = "sprintf(symlink_path, ASHV_KEY_SYMLINK_PATH, key);"
new = """const char *tmpdir = getenv("TMPDIR");
        if (tmpdir == NULL || tmpdir[0] == '\\0') tmpdir = "/tmp";
        size_t tmp_len = strlen(tmpdir);
        snprintf(symlink_path, sizeof(symlink_path), "%s%sashv_key_%d",
                 tmpdir, (tmp_len > 0 && tmpdir[tmp_len - 1] == '/') ? "" : "/", key);"""
if text.count(old) != 1:
    raise SystemExit("Could not locate unique ashmem key path construction")
path.write_text(text.replace(old, new, 1))
