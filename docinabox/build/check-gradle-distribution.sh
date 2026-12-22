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

# Read the file strictly, so Java's properties rules cannot make it say something else: every line
# is blank, a comment (# or ! first), or plain key=value with a key on the allow-list below, once, no
# spaces, and no backslash except "\:" (so no line continuations and no \u escapes). A carriage return
# is allowed only at the end of a line (Java also ends a line at a lone one).
allowed=" distributionBase distributionPath distributionSha256Sum distributionUrl networkTimeout retries retryBackOffMs validateDistributionUrl zipStoreBase zipStorePath "
url="" sum="" seen=" " n=0
while IFS= read -r line || [ -n "$line" ]; do
  n=$((n + 1))
  line="${line%$'\r'}"
  [[ "$line" == *$'\r'* ]] && fail "line $n: a carriage return inside a line"
  [[ "$line" =~ ^[[:space:]]*$ ]] && continue
  [[ "$line" =~ ^[[:space:]]*[#!] ]] && continue
  [[ "$line" =~ ^([A-Za-z0-9]+)=(([^\\[:space:]]|\\:)*)$ ]] || fail "line $n: not a plain key=value line"
  key="${BASH_REMATCH[1]}" value="${BASH_REMATCH[2]}"
  [[ "$allowed" == *" $key "* ]] || fail "line $n: $key is not an expected wrapper setting"
  [[ "$seen" == *" $key "* ]] && fail "line $n: $key is set twice"
  seen="$seen$key "
  case "$key" in
    distributionUrl) url="${value//\\:/:}" ;;
    distributionSha256Sum) sum="$value" ;;
  esac
done < "$props"
[ -n "$url" ] || fail "needs a distributionUrl"
[ -n "$sum" ] || fail "needs a distributionSha256Sum: the wrapper would run any download"
[[ "$url" =~ ^https://services\.gradle\.org/distributions/gradle-[0-9]+(\.[0-9]+)+(-rc-[0-9]+)?-(bin|all)\.zip$ ]] \
  || fail "distributionUrl is not an official Gradle release: $url"
[[ "$sum" =~ ^[0-9a-f]{64}$ ]] || fail "distributionSha256Sum is not 64 lowercase hex characters"

read -r -a fetch <<< "${CHECK_GRADLE_FETCH:-curl -fsSL}"
want=$("${fetch[@]}" "$url.sha256") || fail "cannot fetch Gradle's published checksum ($url.sha256)"
want=$(printf '%s' "$want" | tr -d '[:space:]')
[[ "$want" =~ ^[0-9a-f]{64}$ ]] || fail "Gradle's published checksum for $url is not a SHA-256"
[ "$sum" = "$want" ] || fail "distributionSha256Sum $sum is not Gradle's published $want for $url"
echo "Gradle distribution pinned: ${url##*/} sha256 $sum (matches Gradle's published checksum)."
