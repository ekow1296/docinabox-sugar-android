#!/usr/bin/env bash
# DocInABox Sugar: fails if a Sugar APK still contains Juggluco's ChatGPT chat, which signs in to OpenAI
# and sends glucose, food and activity data to chatgpt.com (see SUGAR.md, "Clouds removed").
# Looks for OpenAI hosts, the chat's JNI functions and the classes of Juggluco's chat screen in
# - every file of the APK as raw bytes (dex, native libraries; ASCII and UTF-8 strings),
# - the resource string pool, read with aapt2 (resources.arsc may hold UTF-16 strings),
# and for the chat's file provider in the manifest (binary XML, read with aapt2).
# Any error (unreadable APK, grep or aapt2 failing, no aapt2) is a failure, never a pass.
#
#   docinabox/build/check-no-chat.sh Common/build/outputs/apk/mobileLibre3SiDexNogoogle/debug/*.apk
set -euo pipefail

[ $# -ge 1 ] || { echo "usage: $0 APK..." >&2; exit 2; }
patterns='chatgpt\.com|openai\.com|Java_tk_glucodata_JugglucoChat_|tk/glucodata/JugglucoChat\$'

aapt2=$( (ls -d "${ANDROID_HOME:-/nonexistent}"/build-tools/* 2>/dev/null || true) | sort -V | tail -1)/aapt2
[ -x "$aapt2" ] || { echo "aapt2 not found: set ANDROID_HOME to an SDK with build-tools" >&2; exit 2; }
echo "Using $aapt2"

# grep -q exits 0 (found), 1 (not found) or 2+ (error). Returns 0/1; exits the script on an error.
has() {   # has PATTERN TEXT
    local rc=0
    grep -qE "$1" <<<"$2" || rc=$?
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
    found=$(grep -rlaE "$patterns" "$tmp") || rc=$?
    [ $rc -le 1 ] || { echo "grep failed ($rc) on $apk" >&2; rm -rf "$tmp"; exit 2; }
    if [ $rc -eq 0 ]; then
        echo "ChatGPT chat found in $apk:"
        while read -r f; do
            echo "  ${f#"$tmp"/}: $(grep -aoE "$patterns" "$f" | sort -u | head -5 | tr '\n' ' ')"
        done <<< "$found"
        bad=1
    fi
    rm -rf "$tmp"

    # Captured first: a pipe into grep -q could stop aapt2 early (SIGPIPE) and hide a match.
    strings=$("$aapt2" dump strings "$apk") || { echo "aapt2 dump strings failed on $apk" >&2; exit 2; }
    if has "$patterns" "$strings"; then
        echo "ChatGPT chat's OpenAI hosts are in the resource strings of $apk"; bad=1
    fi
    manifest=$("$aapt2" dump xmltree --file AndroidManifest.xml "$apk") \
        || { echo "aapt2 dump xmltree failed on $apk" >&2; exit 2; }
    has 'package=|android:name' "$manifest" || { echo "empty manifest dump for $apk" >&2; exit 2; }
    if has 'JugglucoChat' "$manifest"; then
        echo "ChatGPT chat's file provider is in the manifest of $apk"; bad=1
    fi

    if [ $bad -eq 0 ]; then echo "No ChatGPT chat in $apk"; else failed=1; fi
done
exit $failed
