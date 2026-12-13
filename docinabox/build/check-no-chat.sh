#!/usr/bin/env bash
# DocInABox Sugar: fails if a Sugar APK still contains Juggluco's ChatGPT chat, which signs in to OpenAI
# and sends glucose, food and activity data to chatgpt.com (see SUGAR.md, "Clouds removed").
# Looks in every file of the APK (dex, native libraries, resources) for OpenAI hosts, the chat's JNI
# functions and the classes of Juggluco's chat screen, and in the manifest for the chat's file provider.
#
#   docinabox/build/check-no-chat.sh Common/build/outputs/apk/mobileLibre3SiDexNogoogle/debug/*.apk
set -euo pipefail

[ $# -ge 1 ] || { echo "usage: $0 APK..." >&2; exit 2; }
patterns='chatgpt\.com|openai\.com|Java_tk_glucodata_JugglucoChat_|tk/glucodata/JugglucoChat\$'
status=0
for apk in "$@"; do
    [ -f "$apk" ] || { echo "no such APK: $apk" >&2; exit 2; }
    tmp=$(mktemp -d)
    unzip -q "$apk" -d "$tmp"
    if found=$(grep -rlaE "$patterns" "$tmp"); then
        echo "ChatGPT chat found in $apk:"
        while read -r f; do
            echo "  ${f#"$tmp"/}: $(grep -aoE "$patterns" "$f" | sort -u | head -5 | tr '\n' ' ')"
        done <<< "$found"
        status=1
    fi
    rm -rf "$tmp"
    # The manifest is binary XML (UTF-16 strings): read it with aapt2 when the SDK is there.
    aapt2=$( (ls -d "${ANDROID_HOME:-/nonexistent}"/build-tools/* 2>/dev/null || true) | sort -V | tail -1)/aapt2
    if [ -x "$aapt2" ]; then
        if "$aapt2" dump xmltree --file AndroidManifest.xml "$apk" | grep -q "JugglucoChat"; then
            echo "ChatGPT chat's file provider is in the manifest of $apk"; status=1
        fi
    else
        echo "aapt2 not found: set ANDROID_HOME to an SDK with build-tools (the manifest must be checked too)" >&2
        exit 2
    fi
    [ $status -eq 0 ] && echo "No ChatGPT chat in $apk"
done
exit $status
