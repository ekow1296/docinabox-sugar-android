#!/usr/bin/env bash
# DocInABox Sugar: fails if a Sugar APK still contains a third-party or maker cloud that SUGAR.md's
# "Clouds removed" table says is removed:
# - Juggluco's ChatGPT chat, which signs in to OpenAI and sends glucose, food and activity data to
#   chatgpt.com: OpenAI hosts, the chat's JNI functions and screen classes, its file provider;
# - the Sibionics GS3 cloud login, which sends the patient's Sibionics email and password to
#   cgm.sibionics.io: Sibionics / Sisensing hosts, its request header and login path;
# - the LibreView client (Abbott): its config and receiver API hosts, its Java classes;
# - Dexcom Clarity's sign-in and uploader: Dexcom's identity and URL-list hosts, its screens;
# - internet mirroring: the STUN server and the TURN relay and token hosts Juggluco names.
# Help text that links to libreview.com, www.dexcom.com, www.twilio.com or www.expressturn.com stays
# (opened in the browser); the patterns name only the hosts the removed code connects to.
# Looks in
# - every file of the APK as raw bytes (dex, native libraries; ASCII and UTF-8 strings),
# - the resource string pool, read with aapt2 (resources.arsc may hold UTF-16 strings),
# - the manifest (binary XML, read with aapt2) for the chat's file provider.
# Matching ignores case (Sibionics.COM is still a match).
# Any error (unreadable APK, grep or aapt2 failing, no aapt2) is a failure, never a pass.
#
#   docinabox/build/check-apk-clouds.sh Common/build/outputs/apk/mobileLibre3SiDexNogoogle/debug/*.apk
set -euo pipefail

[ $# -ge 1 ] || { echo "usage: $0 APK..." >&2; exit 2; }
chat='chatgpt\.com|openai\.com|Java_tk_glucodata_JugglucoChat_|tk/glucodata/JugglucoChat\$'
# Hosts, not Android package names: com.sisensing.gs3 and the like stay (Juggluco reads their broadcasts).
sibionics='(sibionics|sisensing)\.(io|com|cn|net)|Sib-Agent|/center/app/user/login'
# Stand-ins of the same name stay (Libreview, Clarity: no network code); these classes must be gone.
libreview='freestyleserver\.com|libreview\.io|tk/glucodata/LibreReceiver(Api|Pss)[;$]'
clarity='(global|gcs2)\.dexcom\.com|tk/glucodata/Clarity(Login|Amounts)[;$]'
mirroring='stun\.l\.google\.com|relay1\.expressturn\.com|api\.twilio\.com'
patterns="$chat|$sibionics|$libreview|$clarity|$mirroring"

aapt2=$( (ls -d "${ANDROID_HOME:-/nonexistent}"/build-tools/* 2>/dev/null || true) | sort -V | tail -1)/aapt2
[ -x "$aapt2" ] || { echo "aapt2 not found: set ANDROID_HOME to an SDK with build-tools" >&2; exit 2; }
echo "Using $aapt2"

# grep -q exits 0 (found), 1 (not found) or 2+ (error). Returns 0/1; exits the script on an error.
has() {   # has PATTERN TEXT
    local rc=0
    grep -qiE "$1" <<<"$2" || rc=$?
    [ $rc -le 1 ] || { echo "grep failed ($rc)" >&2; exit 2; }
    return $rc
}

failed=0
for apk in "$@"; do
    [ -f "$apk" ] || { echo "no such APK: $apk" >&2; exit 2; }
    bad=0
    tmp=$(mktemp -d)
    unzip -q "$apk" -d "$tmp"

    rc=0
    found=$(grep -rlaiE "$patterns" "$tmp") || rc=$?
    [ $rc -le 1 ] || { echo "grep failed ($rc) on $apk" >&2; rm -rf "$tmp"; exit 2; }
    if [ $rc -eq 0 ]; then
        echo "Removed cloud code found in $apk:"
        while read -r f; do
            echo "  ${f#"$tmp"/}: $(grep -aoiE "$patterns" "$f" | sort -u | head -5 | tr '\n' ' ')"
        done <<< "$found"
        bad=1
    fi
    rm -rf "$tmp"

    # Captured first: a pipe into grep -q could stop aapt2 early (SIGPIPE) and hide a match.
    strings=$("$aapt2" dump strings "$apk") || { echo "aapt2 dump strings failed on $apk" >&2; exit 2; }
    if has "$patterns" "$strings"; then
        echo "Removed cloud hosts are in the resource strings of $apk"; bad=1
    fi
    manifest=$("$aapt2" dump xmltree --file AndroidManifest.xml "$apk") \
        || { echo "aapt2 dump xmltree failed on $apk" >&2; exit 2; }
    has 'package=|android:name' "$manifest" || { echo "empty manifest dump for $apk" >&2; exit 2; }
    if has 'JugglucoChat' "$manifest"; then
        echo "ChatGPT chat's file provider is in the manifest of $apk"; bad=1
    fi

    if [ $bad -eq 0 ]; then echo "No removed cloud (ChatGPT, Sibionics login, LibreView, Clarity, internet mirroring) in $apk"; else failed=1; fi
done
exit $failed
