#!/usr/bin/env bash
# DocInABox Sugar: self-test for docinabox/build/check-apk-hosts.sh, on a small fake APK (a zip with
# dex string tables and ELF libraries). Proves a host is found in each dex file and in each ABI's
# native library, in a URL or as a whole string, short ones too (t.co, x.io, 8.8.8.8); that a host not in the baseline fails, a "+apk" line whose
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

# The fake APK: real dex string tables and ELF sections, among binary bytes as in real files.
python3 -I - "$tmp/app.apk" <<'EOF'
import struct, sys, zipfile
NOISE = bytes([0x13, 0xff, 0x02, 0x9c]) + b"kzx.kz" + bytes([0x00, 0x01]) + b"2.sg\0b.fk\0"
def uleb(n):
    out = b""
    while True:
        b = n & 0x7F; n >>= 7
        if n: out += bytes([b | 0x80])
        else: return out + bytes([b])
def dex(*strings):
    # header (0x70 bytes), noise, the string_ids table, then each string_data_item
    data_off = 0x70 + len(NOISE) + 4 * len(strings)
    ids, items = b"", b""
    for s in strings:
        ids += struct.pack("<I", data_off + len(items))
        items += uleb(len(s)) + s.encode() + b"\0"
    header = bytearray(b"dex\n035\0" + bytes(0x70 - 8))
    struct.pack_into("<II", header, 0x38, len(strings), 0x70 + len(NOISE))
    return bytes(header) + NOISE + ids + items
def elf(code, rodata):
    # ELF64 little-endian: header, .text (executable: never read), .rodata (read), section headers
    text_off = 0x40; ro_off = text_off + len(code); sh_off = ro_off + len(rodata)
    hdr = bytearray(0x40); hdr[0:4] = b"\x7fELF"; hdr[4] = 2; hdr[5] = 1; hdr[6] = 1
    struct.pack_into("<Q", hdr, 0x28, sh_off); struct.pack_into("<HH", hdr, 0x3A, 64, 3)
    sh = bytes(64)
    sh += struct.pack("<IIQQQQ", 0, 1, 0x6, 0, text_off, len(code)) + bytes(64 - 40)
    sh += struct.pack("<IIQQQQ", 0, 1, 0x2, 0, ro_off, len(rodata)) + bytes(64 - 40)
    return bytes(hdr) + code + rodata + sh
def cstrings(*strings):
    # a table of binary data, then C strings (each ends with a 0 byte), as in .rodata
    return bytes([0x13, 0xff, 0x02, 0x9c, 0x00, 0x07, 0x00]) + b"".join(s.encode() + b"\0" for s in strings)
with zipfile.ZipFile(sys.argv[1], "w") as z:
    z.writestr("classes.dex", dex("https://dex-url.example.com/v1/x", "tk.glucodata.Natives", "androidx.core.app",
                                  "logback.xml", "Lkotlin/jvm/internal/Intrinsics;", "t.co"))
    z.writestr("classes2.dex", dex("dex-bare.example.org", 'say "quoted.example.net" here', "8.8.8.8", "1.2.3", "999.1.1.1"))
    z.writestr("lib/arm64-v8a/libjuggluco.so", elf(b"\x90" + b"code.example.com\0" + NOISE,
                                                   cstrings("wss://so-arm64.example.com:443/socket", "x.io")))
    z.writestr("lib/armeabi-v7a/libjuggluco.so", elf(b"\xe5" + NOISE, cstrings("http://so-armv7.example.com", "<p>\n<a href=\"https://multi-line.example.com\">x</a>\nlast line\n", "\x01\x02" + "1.1.1.1:53")))
    z.writestr("assets/notes.txt", "https://asset-not-scanned.example.com")
    z.writestr("AndroidManifest.xml", NOISE + b"manifest")
with zipfile.ZipFile(sys.argv[1].replace("app.apk", "nodex.apk"), "w") as z:
    z.writestr("lib/arm64-v8a/libx.so", elf(b"", cstrings("https://so-arm64.example.com")))
with zipfile.ZipFile(sys.argv[1].replace("app.apk", "nolibs.apk"), "w") as z:
    z.writestr("classes.dex", dex("https://dex-url.example.com/v1/x"))
with zipfile.ZipFile(sys.argv[1].replace("app.apk", "baddex.apk"), "w") as z:
    z.writestr("classes.dex", NOISE + b"https://dex-url.example.com")
EOF

found="dex-url.example.com dex-bare.example.org quoted.example.net so-arm64.example.com so-armv7.example.com t.co 8.8.8.8 x.io 1.1.1.1 multi-line.example.com"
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
if grep -q "asset-not-scanned\|androidx.core.app\|tk.glucodata\|logback\|2\.sg\|b\.fk\|kzx\.kz\|code\.example\|1\.2\.3\|999\." "$tmp/out"; then
  echo "FAIL only dex and .so files are read; names, binary noise, machine code and non-addresses are not hosts:"; sed 's/^/     /' "$tmp/out"; failures=$((failures + 1))
else echo "ok   only dex and .so files are read; names, binary noise, machine code and non-addresses are not hosts"; fi
if grep -qF "classes2.dex: \"say \\\"quoted.example.net\\\" here\"" "$tmp/out"; then echo "ok   --report shows each host's string"
else echo "FAIL --report shows each host's string:"; sed 's/^/     /' "$tmp/out"; failures=$((failures + 1)); fi

expect 0 "an APK without native libraries is checked (its dex files)" CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check" "$tmp/nolibs.apk" --new-only
expect_output "No native libraries (lib/<abi>/*.so) in this APK: only its dex files were checked." "  ... and says so"
expect 2 "a dex file that cannot be read is an error, not a pass" CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check" "$tmp/baddex.apk"
expect 2 "no APK is an error" CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check" "$tmp/none.apk"
expect 2 "an APK without dex files is an error" CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check" "$tmp/nodex.apk"
expect 2 "no argument is an error" CHECK_HOSTS_BASELINE="$tmp/baseline.txt" "$check"

if [ "$failures" -gt 0 ]; then echo "$failures check-apk-hosts self-tests failed"; exit 1; fi
echo "All check-apk-hosts self-tests passed."
