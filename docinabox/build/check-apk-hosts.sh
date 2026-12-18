#!/usr/bin/env bash
# DocInABox Sugar: host scan of a built APK (SUGAR.md, "Host check").
#
# check-hosts.sh reads the sources the Sugar build compiles. This reads what ships: the strings in
# every dex file and every native library (lib/<abi>/*.so, prebuilt or built) of the APK, so Gradle
# dependencies (AndroidX, ZXing, ...) and prebuilt libraries are covered too, for every ABI packaged.
# Each string of 8 or more printable characters (`strings -a -n 8`) is scanned as one quoted literal by
# extract-hosts.pl, the same rules as the source check: URL hosts, and bare host names that make up a
# whole string. Shorter runs are left out: in binary files they are mostly noise ("2.sg", "b.fk"),
# and a URL is never that short; a bare host name under 8 characters is not seen.
#
# The hosts are compared with the same baseline, docinabox/build/hosts-baseline.txt:
#   - a host not in the baseline fails;
#   - a baseline line whose kind ends in "+apk" (found only in the built APK, e.g. a dependency's
#     licence link) whose host is gone from the APK fails, so those lines shrink too;
#   - other baseline lines may be missing from the APK (comments in strings, build-time hosts, code
#     R8 removed): the source check keeps those.
# A minified (release) APK loses dependency code R8 removes, so check it with --new-only: new hosts
# still fail, +apk lines may be gone. CI checks the debug APK in full.
#
#   docinabox/build/check-apk-hosts.sh <apk>              check against the baseline (CI, debug APK)
#   docinabox/build/check-apk-hosts.sh <apk> --new-only   only fail on new hosts (CI, release APK)
#   docinabox/build/check-apk-hosts.sh <apk> --report     list every host with the strings that name it, exit 0
#
# Exit 0: passed, 1: a host check failed, 2: an error (no APK, no strings tool, nothing scanned).
# Environment (for test-check-apk-hosts.sh): CHECK_HOSTS_BASELINE (baseline).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
BASELINE="${CHECK_HOSTS_BASELINE:-$here/hosts-baseline.txt}"

apk="${1:-}"
mode="${2:-}"
case "$mode" in ""|--report|--new-only) ;; *) echo "usage: $0 <apk> [--report|--new-only]" >&2; exit 2 ;; esac
[ -n "$apk" ] && [ -f "$apk" ] || { echo "usage: $0 <apk> [--report|--new-only]" >&2; exit 2; }
command -v strings > /dev/null || { echo "check-apk-hosts: needs strings (binutils)" >&2; exit 2; }
command -v unzip > /dev/null || { echo "check-apk-hosts: needs unzip" >&2; exit 2; }

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/apk" "$tmp/scan"
unzip -qq -o "$apk" -d "$tmp/apk" 'classes*.dex' 'lib/*' 2> /dev/null || true

files=()
while IFS= read -r -d '' f; do files+=("${f#"$tmp/apk/"}"); done \
  < <(find "$tmp/apk" -type f \( -name 'classes*.dex' -o -path '*/lib/*/*.so' \) -print0 | LC_ALL=C sort -z)
dex=$(printf '%s\n' "${files[@]}" | grep -c '\.dex$' || true)
[ "$dex" -gt 0 ] || { echo "check-apk-hosts: no classes*.dex in $apk" >&2; exit 2; }

# One file per APK entry, each string on its own line as a quoted literal, named after the entry so
# the report says where a host is.
for f in "${files[@]}"; do
  mkdir -p "$(dirname "$tmp/scan/$f")"
  strings -a -n 8 "$tmp/apk/$f" | sed 's/\\/\\\\/g; s/"/\\"/g; s/^/"/; s/$/"/' > "$tmp/scan/$f"
done
(cd "$tmp/scan" && printf '%s\n' "${files[@]}" | perl "$here/extract-hosts.pl") > "$tmp/hits"
hits=$(cat "$tmp/hits")
found=$(printf '%s\n' "$hits" | cut -f1 | grep . | LC_ALL=C sort -u || true)
libs=$(printf '%s\n' "${files[@]}" | grep '\.so$' | sed 's#^lib/\([^/]*\)/.*#\1#' | LC_ALL=C sort -u | paste -sd' ' -)
echo "Scanned $dex dex file(s) and $(printf '%s\n' "${files[@]}" | grep -c '\.so$' || true) native libraries (ABIs: ${libs:-none})."

# where <host>: up to 3 places it is found, each with the whole string (cut at 160 characters).
where() {
  printf '%s\n' "$hits" | awk -F'\t' -v h="$1" '$1==h {print $2}' | sort -u -t: -k1,1 | head -3 | while IFS= read -r at; do
    file="${at%:*}"; line="${at##*:}"
    printf '    %s: %s\n' "$file" "$(sed -n "${line}p" "$tmp/scan/$file" | cut -c1-160)"
  done
}
if [ "$mode" = "--report" ]; then
  printf '%s\n' "$found" | while read -r h; do
    [ -n "$h" ] || continue
    echo "  $h"; where "$h"
  done
  exit 0
fi

entries=$(grep -vE '^(#|$)' "$BASELINE" || true)
known=$(printf '%s\n' "$entries" | cut -f1 | grep . | LC_ALL=C sort -u || true)
apk_only=$(printf '%s\n' "$entries" | awk -F'\t' '$2 ~ /\+apk$/ {print $1}' | LC_ALL=C sort -u)
fail=0

new=$(LC_ALL=C comm -23 <(printf '%s\n' "$found" | grep . || true) <(printf '%s\n' "$known" | grep . || true))
gone=""
[ "$mode" = "--new-only" ] || gone=$(LC_ALL=C comm -13 <(printf '%s\n' "$found" | grep . || true) <(printf '%s\n' "$apk_only" | grep . || true))
if [ -n "$new" ]; then
  echo "New hosts in the APK, not in ${BASELINE##*/}:"
  printf '%s\n' "$new" | while read -r h; do echo "  $h"; where "$h"; done
  echo "A host that can receive data must not ship. A link, licence text or name found only in the APK"
  echo "(a dependency or prebuilt library) can be added to the baseline with kind <kind>+apk and a reason."
  fail=1
fi
if [ -n "$gone" ]; then
  echo "Baseline lines with kind +apk whose host is gone from the APK (remove them):"
  printf '%s\n' "$gone" | sed 's/^/  /'
  fail=1
fi
[ "$fail" = 0 ] || exit 1
echo "No hosts in the APK beyond the baseline: $(printf '%s\n' "$found" | grep -c . || true) hosts found."
