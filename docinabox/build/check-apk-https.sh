#!/usr/bin/env bash
# DocInABox Sugar: fails if a Sugar APK allows plain http (SUGAR.md, "HTTPS only").
# Reads the built APK with aapt2:
# - the manifest must set usesCleartextTraffic to false and name a network security config;
# - that config's base-config must set cleartextTrafficPermitted to false;
# - release: nothing in it may permit cleartext; debug: only a domain-config for localhost,
#   127.0.0.1 and 10.0.2.2 (test servers on the phone or the emulator's host) may.
# Any error (unreadable APK, aapt2 failing, a file it cannot find) is a failure, never a pass.
#
#   docinabox/build/check-apk-https.sh release Common/build/outputs/apk/mobileLibre3SiDexNogoogle/release/*.apk
# AAPT2 overrides the aapt2 binary (for docinabox/build/check-apk-https-test.sh).
set -euo pipefail

[ $# -eq 2 ] && { [ "$1" = release ] || [ "$1" = debug ]; } || { echo "usage: $0 release|debug APK" >&2; exit 2; }
mode=$1 apk=$2
[ -f "$apk" ] || { echo "no such APK: $apk" >&2; exit 2; }
aapt2=${AAPT2:-$( (ls -d "${ANDROID_HOME:-/nonexistent}"/build-tools/* 2>/dev/null || true) | sort -V | tail -1)/aapt2}
[ -x "$aapt2" ] || { echo "aapt2 not found: set ANDROID_HOME to an SDK with build-tools" >&2; exit 2; }

fail() { echo "::error::$apk: $1"; exit 1; }

manifest=$("$aapt2" dump xmltree "$apk" --file AndroidManifest.xml) || { echo "aapt2 cannot read the manifest" >&2; exit 2; }
grep -qE 'usesCleartextTraffic\(0x[0-9a-f]+\)=(false|0x0\b|\(type 0x12\)0x0\b)' <<<"$manifest" || {
  grep -E 'usesCleartextTraffic' <<<"$manifest" || true
  fail "the manifest must set android:usesCleartextTraffic=\"false\""; }
id=$(sed -nE 's/.*networkSecurityConfig\(0x[0-9a-f]+\)=@(0x[0-9a-f]+).*/\1/p' <<<"$manifest" | head -1)
[ -n "$id" ] || fail "the manifest names no network security config"

resources=$("$aapt2" dump resources "$apk") || { echo "aapt2 cannot read the resources" >&2; exit 2; }
# "resource 0x7f150004 xml/network_security_config" then "  () (file) res/xml/....xml type=XML"
file=$(awk -v id="$id" '$1=="resource" && $2==id {on=1; next} on && /\(file\)/ {print $3; exit} on && $1=="resource" {exit}' <<<"$resources")
[ -n "$file" ] || fail "cannot find the file of resource $id (network security config)"
config=$("$aapt2" dump xmltree "$apk" --file "$file") || { echo "aapt2 cannot read $file" >&2; exit 2; }

# Element per attribute: "E: base-config" lines start a block; record which element each attribute is in.
permits=$(awk '/E: /{el=$2} /cleartextTrafficPermitted/ {v=($0 ~ /=("|)true/)?"true":(($0 ~ /=("|)false/)?"false":"?"); print el, v}' <<<"$config")
grep -qx 'base-config false' <<<"$permits" || { printf '%s\n' "$config"; fail "base-config must set cleartextTrafficPermitted=\"false\""; }
grep -q ' ?$' <<<"$permits" && { printf '%s\n' "$config"; fail "cannot read a cleartextTrafficPermitted value"; }
others=$(grep -v 'base-config false' <<<"$permits" | grep ' true$' || true)
if [ "$mode" = release ]; then
  [ -z "$others" ] || { printf '%s\n' "$config"; fail "a release build must not permit cleartext anywhere"; }
else
  [ -n "$others" ] && grep -qv '^domain-config true$' <<<"$others" && { printf '%s\n' "$config"; fail "only a domain-config may permit cleartext"; }
  domains=$(sed -nE "s/.*T: '([^']*)'.*/\1/p" <<<"$config" | grep -v '^[[:space:]]*$' || true)
  bad=$(grep -vxE 'localhost|127\.0\.0\.1|10\.0\.2\.2' <<<"$domains" || true)
  [ -z "$bad" ] || fail "cleartext allowed for other hosts: $bad"
fi
echo "$apk: no plain http ($mode; network security config $file)"
