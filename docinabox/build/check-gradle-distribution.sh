#!/usr/bin/env bash
# Supply-chain rule: the Gradle distribution the wrapper downloads is checked before it runs.
# gradle/wrapper/gradle-wrapper.properties must name an official Gradle release
# (https://services.gradle.org/distributions/gradle-<version>-bin.zip or -all.zip) and set
# distributionSha256Sum, once, to Gradle's published SHA-256 for that exact file (the .sha256 next
# to it on services.gradle.org). The wrapper then refuses a download that does not match.
#
#   check-gradle-distribution.sh [gradle-wrapper.properties]
#
# Environment (for the self-test): CHECK_GRADLE_FETCH, a command that prints a URL's body
# (default: curl -fsSL).
set -euo pipefail
props="${1:-gradle/wrapper/gradle-wrapper.properties}"
fail() { echo "::error::$props: $*"; exit 1; }
[ -f "$props" ] || fail "not found"

urls=$(grep -c '^distributionUrl=' "$props" || true)
sums=$(grep -c '^distributionSha256Sum=' "$props" || true)
[ "$urls" = 1 ] || fail "needs exactly one distributionUrl (found $urls)"
[ "$sums" = 1 ] || fail "needs exactly one distributionSha256Sum (found $sums): the wrapper would run any download"
url=$(sed -n 's/^distributionUrl=//p' "$props" | tr -d '\r' | sed 's/\\:/:/g')
sum=$(sed -n 's/^distributionSha256Sum=//p' "$props" | tr -d '\r')
[[ "$url" =~ ^https://services\.gradle\.org/distributions/gradle-[0-9]+(\.[0-9]+)+(-rc-[0-9]+)?-(bin|all)\.zip$ ]] \
  || fail "distributionUrl is not an official Gradle release: $url"
[[ "$sum" =~ ^[0-9a-f]{64}$ ]] || fail "distributionSha256Sum is not 64 lowercase hex characters"

read -r -a fetch <<< "${CHECK_GRADLE_FETCH:-curl -fsSL}"
want=$("${fetch[@]}" "$url.sha256") || fail "cannot fetch Gradle's published checksum ($url.sha256)"
want=$(printf '%s' "$want" | tr -d '[:space:]')
[[ "$want" =~ ^[0-9a-f]{64}$ ]] || fail "Gradle's published checksum for $url is not a SHA-256"
[ "$sum" = "$want" ] || fail "distributionSha256Sum $sum is not Gradle's published $want for $url"
echo "Gradle distribution pinned: ${url##*/} sha256 $sum (matches Gradle's published checksum)."
