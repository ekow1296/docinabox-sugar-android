#!/usr/bin/env bash
# DocInABox Sugar: self-test for docinabox/build/check-apk-hosts.sh, on a small fake APK (a zip with
# binary dex and .so files). Proves a host is found in each dex file and in each ABI's native
# library, in a URL or as a whole string; that a host not in the baseline fails, a "+apk" line whose
# host is gone fails, and other lines may be missing; and that a bad APK is an error, never a pass.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
check="$here/check-apk-hosts.sh"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
failures=0

expect() {   # expect <exit code> <description> <args...> (env first, as VAR=value)
  local want=$1 what=$2; shift 2
  local got=0
  env "$@" > "$tmp/out" 2>&1 || got=$?
  if [ "$got" = "$want" ]; then echo "ok   $what"; else
    echo "FAIL $what (exit $got, wanted $want):"; sed 's/^/     /' "$tmp/out"; failures=$((failures + 1)); fi
}
expect_output() {
  if grep -qF -- "$1" "$tmp/out"; then echo "ok   $2"; else
    echo "FAIL $2 (no \"$1\" in output):"; sed 's/^/     /' "$tmp/out"; failures=$((failures + 1)); fi
}

# The fake APK: strings among binary bytes, as in real dex and ELF files.
python3 -I - "$tmp/app.apk" <<'EOF'
import sys, zipfile
def blob(*strings):
    noise = bytes([0x00, 0x13, 0xff, 0x02, 0x9c, 0x00])
    return noise + b"".join(s.encode() + noise for s in strings)
with zipfile.ZipFile(sys.argv[1], "w") as z:
    z.writestr("classes.dex", blob("dex\n035", "https://dex-url.example.com/v1/x", "tk.glucodata.Natives",
                                   "androidx.core.app", "logback.xml", "Lkotlin/jvm/internal/Intrinsics;"))
    z.writestr("classes2.dex", blob("dex-bare.example.org", "say \"quoted.example.net\" here"))
    z.writestr("lib/arm64-v8a/libjuggluco.so", blob("\x7fELF", "wss://so-arm64.example.com:443/socket", "2.sg", "b.fk", "kzx.kz"))
    z.writestr("lib/armeabi-v7a/libjuggluco.so", blob("\x7fELF", "http://so-armv7.example.com"))
    z.writestr("assets/notes.txt", "https://asset-not-scanned.example.com")
    z.writestr("AndroidManifest.xml", blob("manifest"))
with zipfile.ZipFile(sys.argv[1].replace("app.apk", "nodex.apk"), "w") as z:
    z.writestr("lib/arm64-v8a/libx.so", blob("https://so-arm64.example.com"))
EOF

found="dex-url.example.com dex-bare.example.org quoted.example.net so-arm64.example.com so-armv7.example.com"
{ echo "# fixture"
  for h in $found; do printf '%s\tlink+apk\tfixture\n' "$h"; done
  printf 'source-only.example.com\tlink\tIn the sources only (a comment in a string, or R8 removed it)\n'
} > "$tmp/baseline.txt"

expect 0 "every host in the APK is in the baseline; a source-only line may be missing" \
  CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check" "$tmp/app.apk"
expect_output "Scanned 2 dex file(s) and 2 native libraries (ABIs: arm64-v8a armeabi-v7a)" "  ... both dex files and both ABIs"
for h in $found; do
  grep -v "^$h	" "$tmp/baseline.txt" > "$tmp/without.txt"
  expect 1 "$h is found" CHECK_HOSTS_BASELINE="$tmp/without.txt" "$check" "$tmp/app.apk"
done
grep -v "^so-armv7.example.com	" "$tmp/baseline.txt" > "$tmp/without.txt"
expect 1 "a host only in the armeabi-v7a library is found" CHECK_HOSTS_BASELINE="$tmp/without.txt" "$check" "$tmp/app.apk"
expect_output "lib/armeabi-v7a/libjuggluco.so: \"http://so-armv7.example.com\"" "  ... and shows the library and the string"

{ cat "$tmp/baseline.txt"; printf 'gone-dependency.example.org\tlicence+apk\tA dependency no longer used\n'; } > "$tmp/gone.txt"
expect 1 "a +apk line whose host is gone from the APK fails" CHECK_HOSTS_BASELINE="$tmp/gone.txt" "$check" "$tmp/app.apk"
expect_output "gone-dependency.example.org" "  ... and names it"
expect 0 "--new-only (a minified release APK): a +apk line may be gone" \
  CHECK_HOSTS_BASELINE="$tmp/gone.txt" "$check" "$tmp/app.apk" --new-only
grep -v "^dex-url.example.com	" "$tmp/gone.txt" > "$tmp/without.txt"
expect 1 "--new-only: a new host still fails" CHECK_HOSTS_BASELINE="$tmp/without.txt" "$check" "$tmp/app.apk" --new-only
expect 2 "an unknown option is an error" CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check" "$tmp/app.apk" --gone-only

CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check" "$tmp/app.apk" --report > "$tmp/out" 2>&1 || true
if grep -q "asset-not-scanned\|androidx.core.app\|tk.glucodata\|logback\|2\.sg\|b\.fk\|kzx\.kz" "$tmp/out"; then
  echo "FAIL only dex and .so files are read; names and short binary runs are not hosts:"; sed 's/^/     /' "$tmp/out"; failures=$((failures + 1))
else echo "ok   only dex and .so files are read; names and short binary runs are not hosts"; fi
if grep -qF "classes2.dex: \"say \\\"quoted.example.net\\\" here\"" "$tmp/out"; then echo "ok   --report shows each host's string"
else echo "FAIL --report shows each host's string:"; sed 's/^/     /' "$tmp/out"; failures=$((failures + 1)); fi

expect 2 "no APK is an error" CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check" "$tmp/none.apk"
expect 2 "an APK without dex files is an error" CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check" "$tmp/nodex.apk"
expect 2 "no argument is an error" CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check"

if [ "$failures" -gt 0 ]; then echo "$failures check-apk-hosts self-tests failed"; exit 1; fi
echo "All check-apk-hosts self-tests passed."
