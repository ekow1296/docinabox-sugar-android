#!/usr/bin/env bash
# Supply-chain rule: every action a workflow uses is GitHub-made (actions/*) and pinned to a full
# 40-character commit SHA, e.g.  uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1
#
#   check-actions.sh [workflows dir]        # default: .github/workflows
#
# Fails safe: every `uses` key, in block style, flow style ({uses: ...}) or quoted ("uses": '...'),
# must have a value that is exactly actions/<name>[/<path>]@<40 hex>. A value on the next line,
# a tag, a short SHA, a branch, a local or docker action, or anything else fails. Comment lines are
# skipped; text in a run: block that looks like a `uses` key fails too, so keep this script outside
# the workflows directory.
#
# A second pass reads the workflows as YAML (PyYAML, which the runners have; missing PyYAML fails),
# so a key that is `uses` only once YAML decodes it is checked too: escaped ("u\x73es", "\u0075ses"),
# an explicit key (`? uses` with `: value` on the next line), a multi-line or aliased value. A
# workflow that is not valid YAML, or a mapping with the same key twice, fails.
set -euo pipefail
dir="${1:-.github/workflows}"
key="(^|[[:space:]{,-])[\"']?uses[\"']?[[:space:]]*:"
ok='^actions/[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)*@[0-9a-f]{40}$'
bad=0
found=0
while IFS= read -r hit; do
  file="${hit%%:*}"; rest="${hit#*:}"; line="${rest%%:*}"; text="${rest#*:}"
  [[ "$text" =~ ^[[:space:]]*# ]] && continue
  while IFS= read -r pair; do
    [ -n "$pair" ] || continue
    found=$((found + 1))
    value="$(sed -E "s/^[\"']?uses[\"']?[[:space:]]*:[[:space:]]*//" <<<"$pair")"
    if [[ "$value" =~ ^\"(.*)\"$ || "$value" =~ ^\'(.*)\'$ ]]; then value="${BASH_REMATCH[1]}"; fi
    if ! [[ "$value" =~ $ok ]]; then
      echo "$file:$line: ${value:-<empty>}"
      bad=1
    fi
  done < <(grep -oE "[\"']?uses[\"']?[[:space:]]*:[[:space:]]*[^[:space:],}]*" <<<"$text" || true)
done < <(grep -rnE --include='*.yml' --include='*.yaml' "$key" "$dir" || true)
if [ "$found" -eq 0 ]; then echo "::error::no actions found in $dir: is the guard looking in the right place?"; exit 1; fi

# Pass 2: as YAML sees it.
python3 -I - "$dir" "$ok" <<'EOF' || bad=1
import os, re, sys
try:
    import yaml
except ImportError:
    print("::error::check-actions.sh needs PyYAML (python3-yaml) to read the workflows as YAML")
    sys.exit(1)

directory, ok = sys.argv[1], re.compile(sys.argv[2].replace("[0-9a-f]{40}$", "[0-9a-f]{40}\\Z"))

class Loader(yaml.SafeLoader):
    pass

def no_duplicates(loader, node, deep=False):
    loader.flatten_mapping(node)
    seen = set()
    for key_node, _ in node.value:
        key = loader.construct_object(key_node, deep=True)
        try:
            dup = key in seen
            seen.add(key)
        except TypeError:   # an unhashable key: GitHub would not read it either
            raise yaml.constructor.ConstructorError(None, None, "a key that is not text", key_node.start_mark)
        if dup:
            raise yaml.constructor.ConstructorError(None, None, f"key {key!r} given twice", key_node.start_mark)
    return yaml.SafeLoader.construct_mapping(loader, node, deep)

Loader.add_constructor(yaml.resolver.BaseResolver.DEFAULT_MAPPING_TAG, no_duplicates)

bad, found = 0, 0

def walk(node, where):
    global bad, found
    if isinstance(node, dict):
        for k, v in node.items():
            if k == "uses":
                found += 1
                if not (isinstance(v, str) and ok.match(v)):
                    print(f"{where}: uses: {v!r} (as YAML reads it)")
                    bad = 1
            walk(v, where)
    elif isinstance(node, list):
        for v in node:
            walk(v, where)

for base, _, names in os.walk(directory):
    for name in sorted(names):
        if not name.endswith((".yml", ".yaml")):
            continue
        path = os.path.join(base, name)
        try:
            with open(path, encoding="utf-8") as f:
                for doc in yaml.load_all(f, Loader=Loader):
                    walk(doc, path)
        except (yaml.YAMLError, UnicodeDecodeError) as e:
            print(f"{path}: not valid YAML: {str(e).splitlines()[0]}")
            bad = 1
if found == 0:
    print(f"no `uses` keys in {directory} as YAML reads it")
    bad = 1
sys.exit(bad)
EOF
if [ "$bad" -ne 0 ]; then echo "::error::Use only actions/* pinned to a full 40-character commit SHA"; exit 1; fi
echo "All $found actions are GitHub-made and pinned to a commit SHA."
