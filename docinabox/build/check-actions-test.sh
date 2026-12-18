#!/usr/bin/env bash
# Tests for check-actions.sh (text pass) and check-actions.py (YAML pass): each case is one workflow
# file; "pass" means both passes accept it, "fail" means at least one refuses it. Each pass is also
# run alone on the forms only it can see. Needs PyYAML (actions-guard-requirements.txt).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
guard="$here/check-actions.sh"
yguard="$here/check-actions.py"
sha=3d3c42e5aac5ba805825da76410c181273ba90b1
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
fails=0
case_() {   # case_ pass|fail <name> <workflow text>
  mkdir -p "$tmp/$2"; printf '%s\n' "$3" > "$tmp/$2/w.yml"
  if "$guard" "$tmp/$2" > /dev/null 2>&1 && python3 "$yguard" "$tmp/$2" > /dev/null 2>&1; then got=pass; else got=fail; fi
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
case_ fail "single-quoted key"                     "      - 'uses': actions/checkout@v7"
case_ fail "escaped key"                           "      - \"\\x75ses\": actions/checkout@v7"
case_ fail "escaped key, unicode"                  "      - \"u\\u0073es\": actions/checkout@v7"
case_ fail "explicit key"                          "      - ? uses
        : actions/checkout@v7"
case_ fail "explicit key, pinned value"            "      - ? uses
        : actions/checkout@$sha"
case_ fail "merge key from an anchor"              "x: &step {uses: actions/checkout@$sha}
steps:
  - <<: *step
    uses: actions/setup-java@v6"
case_ fail "alias to a tagged step"                "a: &s {uses: actions/setup-java@v6}
steps: [*s]"
case_ fail "duplicate uses key"                    "      - uses: actions/checkout@$sha
        uses: actions/setup-java@v6"
case_ fail "key in another case"                   "      - Uses: actions/checkout@v7"
case_ fail "second YAML document"                  "      - uses: actions/checkout@$sha
---
- uses: actions/checkout@v7"
case_ fail "not YAML at all"                       "      - uses: [actions/checkout@$sha"
case_ pass "anchor and alias of a pinned step"     "a: &s {uses: actions/checkout@$sha}
steps: [*s, {run: make}]"

# Each pass alone, on the forms only it can see.
solo() {   # solo text|yaml <name> <workflow text>: that pass alone must refuse it
  mkdir -p "$tmp/solo-$2"; printf '%s\n' "$3" > "$tmp/solo-$2/w.yml"
  if [ "$1" = text ]; then cmd=("$guard"); else cmd=(python3 "$yguard"); fi
  if "${cmd[@]}" "$tmp/solo-$2" > /dev/null 2>&1; then echo "FAIL  $1 pass alone accepted: $2"; fails=$((fails + 1))
  else echo "ok    $1 pass alone refuses: $2"; fi
}
solo text "explicit key"  "      - ? uses
        : actions/checkout@$sha"
solo text "escaped key"   "      - \"\\x75ses\": actions/checkout@$sha"
solo yaml "explicit key"  "      - ? uses
        : actions/checkout@v7"
solo yaml "escaped key"   "      - \"\\x75ses\": actions/checkout@v7"
solo yaml "merge key"     "x: &step {uses: actions/setup-java@v6}
steps:
  - <<: *step
    run: make"
if [ "$fails" -gt 0 ]; then echo "$fails case(s) failed"; exit 1; fi
echo "All guard cases passed."
