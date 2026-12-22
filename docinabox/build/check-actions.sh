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
# the workflows directory. Key forms a line scan cannot read are refused outright: YAML explicit keys
# (`? uses`) and quoted keys with a backslash escape ("\x75ses":).
#
# This is the text pass. check-actions.py is the second pass: it parses the workflows as YAML, so it
# also sees anchors, aliases and merge keys. CI runs both, and check-actions-test.sh checks both.
set -euo pipefail
dir="${1:-.github/workflows}"
key="(^|[[:space:]{,-])[\"']?uses[\"']?[[:space:]]*:"
ok='^actions/[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)*@[0-9a-f]{40}$'
bad=0
found=0
# Explicit keys and escaped quoted keys: the line scan below cannot tell what they spell.
explicit='^[[:space:]-]*\?([[:space:]]|$)'
escaped="(^|[[:space:]{,-])(\"[^\"]*\\\\[^\"]*\"|'[^']*\\\\[^']*')[[:space:]]*:"
while IFS= read -r hit; do
  file="${hit%%:*}"; rest="${hit#*:}"; line="${rest%%:*}"
  echo "$file:$line: explicit key (? ...) or escaped quoted key: write keys plainly"
  bad=1
done < <(grep -rnE --include='*.yml' --include='*.yaml' -e "$explicit" -e "$escaped" "$dir" | grep -vE '^[^:]+:[0-9]+:[[:space:]]*#' || true)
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
if [ "$bad" -ne 0 ]; then echo "::error::Use only actions/* pinned to a full 40-character commit SHA"; exit 1; fi
echo "All $found actions are GitHub-made and pinned to a commit SHA."
