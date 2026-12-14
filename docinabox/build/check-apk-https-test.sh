#!/usr/bin/env bash
# DocInABox Sugar: self-test for check-apk-https.sh, with a fake aapt2 that prints fixed dumps.
set -uo pipefail
here=$(cd "$(dirname "$0")" && pwd)
t=$(mktemp -d); trap 'rm -rf "$t"' EXIT
touch "$t/app.apk"
cat > "$t/aapt2" <<'FAKE'
#!/usr/bin/env bash
# fake aapt2: "dump xmltree APK --file F" or "dump resources APK"
d=$FAKE_DIR
case "$2" in
  resources) cat "$d/resources" ;;
  xmltree) case "$5" in AndroidManifest.xml) cat "$d/manifest" ;; *) [ -f "$d/config" ] && cat "$d/config" || exit 1 ;; esac ;;
esac
FAKE
chmod +x "$t/aapt2"
fails=0
manifest() { cat > "$t/manifest" <<M
N: android=http://schemas.android.com/apk/res/android (line=2)
  E: manifest (line=2)
    E: application (line=40)
      A: http://schemas.android.com/apk/res/android:usesCleartextTraffic(0x010104ec)=$1
      A: http://schemas.android.com/apk/res/android:networkSecurityConfig(0x01010527)=@0x7f150004
M
}
resources() { cat > "$t/resources" <<'R'
  type xml id=15 entryCount=5
    resource 0x7f150003 xml/file_paths
      () (file) res/xml/a1.xml type=XML
    resource 0x7f150004 xml/network_security_config
      () (file) res/xml/nsc.xml type=XML
R
}
config() { # config BASE [DOMAIN-PERMIT HOSTS...]
  { echo "E: network-security-config (line=7)"
    echo "  E: base-config (line=8)"
    echo "    A: cleartextTrafficPermitted=$1"
    if [ $# -gt 1 ]; then
      echo "  E: domain-config (line=13)"; echo "    A: cleartextTrafficPermitted=$2"; shift 2
      for h in "$@"; do echo "    E: domain (line=14)"; echo "      A: includeSubdomains=false"; echo "      T: '$h'"; done
    fi; } > "$t/config"
}
expect() { # expect pass|fail name mode
  if out=$(FAKE_DIR=$t AAPT2=$t/aapt2 "$here/check-apk-https.sh" "$3" "$t/app.apk" 2>&1); then got=pass; else got=fail; fi
  if [ "$got" = "$1" ]; then echo "ok   $2"; else echo "FAIL $2 (wanted $1)"; printf '%s\n' "$out" | sed 's/^/     /'; fails=$((fails+1)); fi
}
resources
manifest false; config false;                                   expect pass "release, no cleartext" release
manifest false; config '"false"';                               expect pass "quoted value" release
manifest '(type 0x12)0x0'; config false;                        expect pass "boolean shown as type 0x12" release
manifest true; config false;                                    expect fail "usesCleartextTraffic true" release
manifest false; config true;                                    expect fail "base-config permits cleartext" release
manifest false; config false true localhost;                    expect fail "release with a localhost exception" release
manifest false; config false true localhost 127.0.0.1 10.0.2.2; expect pass "debug with the local exceptions" debug
manifest false; config false true localhost example.com;        expect fail "debug exception for another host" debug
manifest false; config true;                                    expect fail "debug base-config permits cleartext" debug
manifest false; rm -f "$t/config";                              expect fail "config file unreadable" release
manifest false; config false; sed -i '/networkSecurityConfig/d' "$t/manifest"; expect fail "no network security config" release
manifest false; config false; sed -i 's/0x7f150004 xml/0x7f150009 xml/' "$t/resources"; expect fail "config resource not found" release
resources
[ "$fails" = 0 ] && echo "All APK https checks passed." || { echo "$fails failed"; exit 1; }
