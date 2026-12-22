#!/usr/bin/env bash
# Self-test for check-gradle-distribution.sh, with a fake fetch in place of services.gradle.org.
set -euo pipefail
check="$(cd "$(dirname "$0")" && pwd)/check-gradle-distribution.sh"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
fails=0
good=b266d5ff6b90eada6dc3b20cb090e3731302e553a27c5d3e4df1f0d76beaff06
other=21bd5da2de49b642904077f38c0efdc7778e92b3ed0889392dca61b97e389607
url='https\://services.gradle.org/distributions/gradle-9.3.1-bin.zip'
# The fake fetch prints $tmp/published for the official .sha256 URL, and fails for any other.
printf '#!/bin/sh\n[ "$1" = "https://services.gradle.org/distributions/gradle-9.3.1-bin.zip.sha256" ] || exit 22\ncat "%s/published"\n' "$tmp" > "$tmp/fetch"
chmod +x "$tmp/fetch"
case_() {   # case_ pass|fail <name> <published checksum> <properties text>
  printf '%s\n' "$3" > "$tmp/published"; printf '%s\n' "$4" > "$tmp/p.properties"
  if CHECK_GRADLE_FETCH="$tmp/fetch" "$check" "$tmp/p.properties" > "$tmp/out" 2>&1; then got=pass; else got=fail; fi
  if [ "$got" = "$1" ]; then echo "ok    $1: $2"; else
    echo "FAIL  expected $1, got $got: $2"; sed 's/^/      /' "$tmp/out"; fails=$((fails + 1)); fi
}
case_ pass "the published checksum"                 "$good" "distributionUrl=$url
distributionSha256Sum=$good"
case_ pass "CRLF line endings"                      "$good" "distributionUrl=$url"$'\r'"
distributionSha256Sum=$good"$'\r'
case_ fail "no checksum"                            "$good" "distributionUrl=$url"
case_ fail "another distribution's checksum"        "$good" "distributionUrl=$url
distributionSha256Sum=$other"
case_ fail "uppercase checksum"                     "$good" "distributionUrl=$url
distributionSha256Sum=${good^^}"
case_ fail "short checksum"                         "$good" "distributionUrl=$url
distributionSha256Sum=${good:0:40}"
case_ fail "two checksums"                          "$good" "distributionUrl=$url
distributionSha256Sum=$good
distributionSha256Sum=$other"
case_ fail "commented-out checksum"                 "$good" "distributionUrl=$url
#distributionSha256Sum=$good"
case_ fail "not services.gradle.org"                "$good" "distributionUrl=https\://example.com/distributions/gradle-9.3.1-bin.zip
distributionSha256Sum=$good"
case_ fail "plain http"                             "$good" "distributionUrl=http\://services.gradle.org/distributions/gradle-9.3.1-bin.zip
distributionSha256Sum=$good"
case_ fail "a snapshot, not a release"              "$good" "distributionUrl=https\://services.gradle.org/distributions-snapshots/gradle-9.4-20260101-bin.zip
distributionSha256Sum=$good"
case_ fail "two distribution URLs"                  "$good" "distributionUrl=$url
distributionUrl=$url
distributionSha256Sum=$good"
case_ fail "the published checksum cannot be fetched" "$good" "distributionUrl=https\://services.gradle.org/distributions/gradle-9.3.2-bin.zip
distributionSha256Sum=$good"
case_ fail "the published checksum is not a SHA-256" "<html>not found</html>" "distributionUrl=$url
distributionSha256Sum=$good"
case_ pass "the real wrapper settings and comments" "$good" "#Wed Mar 18 22:30:43 CET 2026
! another comment
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=$url

networkTimeout=10000
retries=0
retryBackOffMs=500
validateDistributionUrl=true
distributionSha256Sum=$good
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists"
case_ fail "a second URL as 'key value'"            "$good" "distributionUrl=$url
distributionSha256Sum=$good
distributionUrl https\://example.com/gradle-9.3.1-bin.zip"
case_ fail "a second URL as 'key: value'"           "$good" "distributionUrl=$url
distributionSha256Sum=$good
distributionUrl: https\://example.com/gradle-9.3.1-bin.zip"
case_ fail "the only URL as 'key value'"            "$good" "distributionUrl https\://example.com/gradle-9.3.1-bin.zip
distributionSha256Sum=$good"
case_ fail "spaces around ="                        "$good" "distributionUrl = $url
distributionSha256Sum=$good"
case_ fail "indented key"                           "$good" "  distributionUrl=$url
distributionSha256Sum=$good"
case_ fail "line continuation"                      "$good" "distributionUrl=$url
distributionSha256Sum=$good
zipStorePath=wrapper/dists\\
distributionUrl=https\://example.com/gradle-9.3.1-bin.zip"
case_ fail "a unicode escape in a key"              "$good" "distributionUrl=$url
distributionSha256Sum=$good
distribution\\u0055rl=https\://example.com/gradle-9.3.1-bin.zip"
case_ fail "a lone carriage return hides a line"    "$good" "#comment"$'\r'"distributionUrl=https\://example.com/gradle-9.3.1-bin.zip
distributionUrl=$url
distributionSha256Sum=$good"
case_ fail "a key not on the allow-list"            "$good" "distributionUrl=$url
distributionSha256Sum=$good
distributionUrlx=https\://example.com/gradle-9.3.1-bin.zip"
if [ "$fails" -gt 0 ]; then echo "$fails case(s) failed"; exit 1; fi
echo "All Gradle distribution cases passed."
