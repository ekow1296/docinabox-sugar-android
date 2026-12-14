#!/usr/bin/env python3
# DocInABox Sugar: helper for docinabox/build/check-hosts.sh (see there).
#
#   native-sources.py ROOT OUTDIR compile_commands.json...
#
# Runs every compile command of CMake's compile_commands.json through the preprocessor (-E) with the
# build's own flags (-DDOCINABOX=1, -DCLARITY=OFF's defines, ...), so only the code that is compiled
# into Sugar is left: `#ifndef DOCINABOX` blocks, other platforms' branches and comments are gone,
# headers are included as the build includes them. For each file under ROOT that the build reads
# (sources and headers alike), writes OUTDIR/<path relative to ROOT> holding its compiled lines at
# their own line numbers (other lines blank), and prints that path, one per line. Files outside ROOT
# (the NDK) are not written. A line that preprocesses differently in two translation units keeps
# both texts, joined by a space. Any failing command is an error, never a skipped file.
# Also writes OUTDIR/.cmake-files: the CMake files the configure step read (CMake's own
# build_file_index.txt next to each compile_commands.json), those under ROOT, relative to it.
import json
import os
import re
import shlex
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor


def die(message):   # exit 2: an error, as in check-hosts.sh (1 means a host check failed)
    print(message, file=sys.stderr)
    sys.exit(2)


if len(sys.argv) < 4:
    die("usage: native-sources.py ROOT OUTDIR compile_commands.json...")
root = os.path.realpath(sys.argv[1])
outdir = sys.argv[2]

# Options that write files or name the output: dropped, so -E prints to stdout and writes nothing.
DROP_WITH_ARG = {"-o", "-MF", "-MT", "-MQ"}
DROP = {"-c", "-MD", "-MMD", "-M", "-MM", "-MP"}


def preprocess_args(entry):
    args = entry.get("arguments") or shlex.split(entry["command"])
    out, skip = [], False
    for a in args:
        if skip:
            skip = False
            continue
        if a in DROP_WITH_ARG:
            skip = True
            continue
        if a in DROP or a.startswith("-o") and len(a) > 2 or a.startswith(("-MF", "-MT", "-MQ")):
            continue
        out.append(a)
    return out + ["-E"]


def run(entry):
    args = preprocess_args(entry)
    p = subprocess.run(args, cwd=entry["directory"], capture_output=True, text=True, errors="replace")
    if p.returncode != 0:
        die(f"native-sources: preprocessing failed ({p.returncode}): {entry['file']}\n{p.stderr[-2000:]}")
    return entry["directory"], p.stdout


MARKER = re.compile(r'^#(?:line)? (\d+) "((?:[^"\\]|\\.)*)"')
lines = {}   # path relative to root -> {line number: [texts]}


def collect(directory, text):
    path, n = None, 0
    for line in text.split("\n"):
        m = MARKER.match(line)
        if m:
            n = int(m.group(1))
            name = m.group(2).encode().decode("unicode_escape")
            if name.startswith("<"):
                path = None
                continue
            full = os.path.realpath(os.path.join(directory, name))
            path = os.path.relpath(full, root) if full.startswith(root + os.sep) else None
            continue
        if path is not None and line.strip():
            texts = lines.setdefault(path, {}).setdefault(n, [])
            if line not in texts:
                texts.append(line)
        n += 1


entries = []
for cc in sys.argv[3:]:
    with open(cc) as f:
        entries += json.load(f)
if not entries:
    die("native-sources: no compile commands")
with ThreadPoolExecutor(max_workers=os.cpu_count() or 2) as pool:
    for directory, text in pool.map(run, entries):
        collect(directory, text)

for path in sorted(lines):
    dest = os.path.join(outdir, path)
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    numbered = lines[path]
    with open(dest, "w") as f:
        f.write("\n".join(" ".join(numbered.get(i, [])) for i in range(1, max(numbered) + 1)) + "\n")
    print(path)

cmake_files = set()
for directory in {e["directory"] for e in entries}:
    index = os.path.join(directory, "build_file_index.txt")
    if not os.path.isfile(index):
        die(f"native-sources: no {index} (CMake's list of the files it read)")
    with open(index) as f:
        for name in f.read().split("\n"):
            full = os.path.realpath(os.path.join(directory, name)) if name else ""
            if full.startswith(root + os.sep):
                cmake_files.add(os.path.relpath(full, root))
with open(os.path.join(outdir, ".cmake-files"), "w") as f:
    f.write("".join(p + "\n" for p in sorted(cmake_files)))
