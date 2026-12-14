#!/usr/bin/env bash
# Tests for check-actions.sh: each case is one workflow file that must pass or fail the guard.
set -euo pipefail
guard="$(cd "$(dirname "$0")" && pwd)/check-actions.sh"
sha=3d3c42e5aac5ba805825da76410c181273ba90b1
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
fails=0
case_() {   # case_ pass|fail <name> <workflow text>
  mkdir -p "$tmp/$2"; printf '%s\n' "$3" > "$tmp/$2/w.yml"
  if "$guard" "$tmp/$2" > /dev/null 2>&1; then got=pass; else got=fail; fi
  if [ "$got" = "$1" ]; then echo "ok    $1: $2"; else echo "FAIL  expected $1, got $got: $2"; fails=$((fails + 1)); fi
}
case_ pass "block style, pinned, version comment" "      - uses: actions/checkout@$sha # v7.0.1"
case_ pass "sub-path action"                       "      - uses: actions/cache/restore@$sha"
case_ pass "double-quoted value"                   "      - uses: \"actions/checkout@$sha\""
case_ pass "single-quoted value"                   "        uses: 'actions/checkout@$sha'"
case_ pass "flow style"                            "    steps: [{uses: actions/checkout@$sha}, {run: make}]"
case_ pass "comment mentioning a tag is ignored"   "      # uses: actions/checkout@v7
      - uses: actions/checkout@$sha"
case_ fail "tag"                                   "      - uses: actions/checkout@v7"
case_ fail "short SHA"                             "      - uses: actions/checkout@${sha:0:7}"
case_ fail "SHA plus extra characters"             "      - uses: actions/checkout@${sha}0"
case_ fail "uppercase SHA"                         "      - uses: actions/checkout@${sha^^}"
case_ fail "third-party action, pinned"            "      - uses: gradle/actions/setup-gradle@$sha"
case_ fail "prefix trick"                          "      - uses: evil/actions/checkout@$sha"
case_ fail "docker action"                         "      - uses: docker://alpine:3.20"
case_ fail "local action"                          "      - uses: ./.github/actions/thing"
case_ fail "flow style with a tag"                 "    steps: [{uses: actions/checkout@$sha}, {uses: actions/setup-java@v6}]"
case_ fail "flow style, no space after brace"      "    - {uses: actions/checkout@v7, with: {fetch-depth: 1}}"
case_ fail "quoted key"                            "      - \"uses\": actions/checkout@v7"
case_ fail "quoted value with a tag"               "      - uses: \"actions/checkout@v7\""
case_ fail "mismatched quotes"                     "      - uses: \"actions/checkout@$sha'"
case_ fail "value on the next line"                "      - uses:
          actions/checkout@v7"
case_ fail "no actions at all"                     "      - run: make"
case_ fail "escaped key (\\x73)"                   "      - uses: actions/checkout@$sha
      - \"u\\x73es\": actions/checkout@v7"
case_ fail "escaped key (\\u0075)"                 "      - uses: actions/checkout@$sha
      - \"\\u0075ses\": actions/checkout@v7"
case_ fail "single-quoted key"                     "      - 'uses': actions/checkout@v7"
case_ fail "explicit key"                          "      - uses: actions/checkout@$sha
      - ? uses
        : actions/checkout@v7"
case_ fail "explicit quoted key, pinned elsewhere" "      - uses: actions/checkout@$sha
      - ? \"uses\"
        : evil/action@$sha"
case_ fail "folded value"                          "      - uses: >-
          actions/checkout@v7"
case_ fail "value from an alias"                   "x: &a actions/checkout@v7
y:
  - uses: *a"
case_ fail "key given twice"                       "      - uses: actions/checkout@$sha
        uses: actions/setup-java@$sha"
case_ fail "SHA with a trailing newline escape"    "      - uses: \"actions/checkout@$sha\\n\""
case_ fail "not valid YAML"                        "      - uses: actions/checkout@$sha
     bad: [indent"
case_ pass "a pinned action in a nested mapping"   "jobs:
  a:
    steps:
      - name: x
        uses: actions/checkout@$sha
        with: {fetch-depth: 1}"
if [ "$fails" -gt 0 ]; then echo "$fails case(s) failed"; exit 1; fi
echo "All guard cases passed."
