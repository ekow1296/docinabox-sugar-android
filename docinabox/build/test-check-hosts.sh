#!/usr/bin/env bash
# DocInABox Sugar: self-test for docinabox/build/check-hosts.sh. CI runs it after the debug build
# (the check reads the build's source list and compile_commands.json), before the check itself.
# Proves the check passes on this build and fails when a host is added, when a baseline line goes
# stale or has no kind or reason, and when the source list is not the Sugar build's; and that it
# reads code the way it should: comments skipped, Java classes the build leaves out not read,
# C/C++ read as the build compiles it (`#ifndef DOCINABOX` blocks and headers never included are
# not scanned, macros are expanded).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
check="$here/check-hosts.sh"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
failures=0

# expect <exit code> <description> [env...]: run the check with the given environment, compare the exit code.
expect() {
  local want=$1 what=$2; shift 2
  local got=0
  env "$@" "$check" > "$tmp/out" 2>&1 || got=$?
  if [ "$got" = "$want" ]; then
    echo "ok   $what"
  else
    echo "FAIL $what (exit $got, wanted $want):"; sed 's/^/     /' "$tmp/out"
    failures=$((failures + 1))
  fi
}
# expect_output <text> <description>: the last run printed this text.
expect_output() {
  if grep -qF -- "$1" "$tmp/out"; then echo "ok   $2"; else
    echo "FAIL $2 (no \"$1\" in output):"; sed 's/^/     /' "$tmp/out"; failures=$((failures + 1)); fi
}

# 1. This build matches its baseline.
expect 0 "the Sugar build matches docinabox/build/hosts-baseline.txt"

# 2. A stale baseline line fails.
cp "$here/hosts-baseline.txt" "$tmp/stale.txt"
printf 'old-cloud.example.org\tnet\tA feature removed earlier\n' >> "$tmp/stale.txt"
expect 1 "a baseline line whose host is gone fails" CHECK_HOSTS_BASELINE="$tmp/stale.txt"
expect_output "old-cloud.example.org" "  ... and names the stale host"

# 3. A host missing from the baseline fails: one from Java, one from C++.
grep -v '^apps\.garmin\.com	' "$here/hosts-baseline.txt" > "$tmp/missing.txt"
expect 1 "a Java host not in the baseline fails" CHECK_HOSTS_BASELINE="$tmp/missing.txt"
expect_output "apps.garmin.com  Common/src/mobile/java/tk/glucodata/GarminStatus.java" "  ... and names the host and file"
grep -v '^mess\.in	' "$here/hosts-baseline.txt" > "$tmp/missing-native.txt"
expect 1 "a C++ host not in the baseline fails" CHECK_HOSTS_BASELINE="$tmp/missing-native.txt"
expect_output "mess.in  Common/src/main/cpp/libre2.cpp" "  ... and names the host and file"

# 4. Baseline lines need a known kind and a reason, once each.
sed 's/^\(github\.com\)\t.*/\1\tnet\t/' "$here/hosts-baseline.txt" > "$tmp/noreason.txt"
expect 1 "a baseline line without a reason fails" CHECK_HOSTS_BASELINE="$tmp/noreason.txt"
sed 's/^\(github\.com\)\tlink\t/\1\tdocinabox\t/' "$here/hosts-baseline.txt" > "$tmp/badkind.txt"
expect 1 "a baseline line with an unknown kind fails" CHECK_HOSTS_BASELINE="$tmp/badkind.txt"
{ cat "$here/hosts-baseline.txt"; grep '^github\.com	' "$here/hosts-baseline.txt"; } > "$tmp/dup.txt"
expect 1 "a host listed twice fails" CHECK_HOSTS_BASELINE="$tmp/dup.txt"

# 5. A source list that is not the Sugar build's fails (exit 2), never passes.
repo="$(cd "$here/../.." && pwd)"
list="$repo/Common/build/docinabox/sugar-sources.txt"
{ cat "$list"; echo Common/src/mobile/java/tk/glucodata/JugglucoChat.java; } > "$tmp/list-chat.txt"
expect 2 "a list with a class sugar.gradle leaves out (JugglucoChat) fails" CHECK_HOSTS_SOURCES="$tmp/list-chat.txt"
grep -v '^docinabox/app-java/tk/glucodata/GS3ID\.java$' "$list" > "$tmp/list-nostandin.txt"
expect 2 "a list without a stand-in (GS3ID) fails" CHECK_HOSTS_SOURCES="$tmp/list-nostandin.txt"
grep -v '^docinabox/res/' "$list" > "$tmp/list-nores.txt"
expect 2 "a list without docinabox/res fails" CHECK_HOSTS_SOURCES="$tmp/list-nores.txt"
{ cat "$list"; echo Common/src/mobile/java/tk/glucodata/NoSuchFile.java; } > "$tmp/list-missing.txt"
expect 2 "a list naming a missing file fails" CHECK_HOSTS_SOURCES="$tmp/list-missing.txt"
expect 2 "no source list fails" CHECK_HOSTS_SOURCES="$tmp/none.txt"
expect 2 "no compile_commands.json fails" CHECK_HOSTS_NATIVE="$tmp/nonative"
mkdir -p "$tmp/onlyarm64/arm64-v8a"
cp "$repo/Common/.cxx/tools/mobileLibre3SiDexNogoogleDebug/arm64-v8a/compile_commands.json" "$tmp/onlyarm64/arm64-v8a/"
expect 2 "a build with only arm64 fails: the release build packages armeabi-v7a too" CHECK_HOSTS_NATIVE="$tmp/onlyarm64"
expect_output "no compile_commands.json for armeabi-v7a" "  ... and names the missing ABI"

# 6. How files are read, on a small fixture tree. The baseline lists exactly the hosts that must be
# found: the check passing proves nothing else is reported (comments, a class left out of the list,
# an #ifndef DOCINABOX block, a header that is never included), and dropping each host in turn proves
# it is found. Adjacent C literals are joined ("https://api." "x.com", also from a macro); like a
# + chain, "https://adj-api." also reports the partial host "adj-api", and a suffix literal
# (".example.org") the domain itself.
f="$tmp/fixture"
mkdir -p "$f/gradle/wrapper" "$f/Common/src/mobile/java/tk/glucodata" "$f/Common/src/main/res/values" \
         "$f/docinabox/app-java/tk/glucodata" "$f/docinabox/res/values" "$f/cpp" "$f/cxx/arm64-v8a" "$f/cpp/jgchat"
: > "$f/settings.gradle"; : > "$f/gradle.properties"; : > "$f/Common/build.gradle"; : > "$f/gradle/wrapper/gradle-wrapper.properties"
printf 'repositories { maven { url "https://gradle-repo.example.org/m2" } }\n' > "$f/build.gradle"
cat > "$f/docinabox/sugar.gradle" <<'EOF'
    def cloudClasses = ['src/mobile/java/tk/glucodata/Cloud.java'].collect { file(it) }
EOF
printf 'class Cloud { String u = "https://left-out-class.example.com/x"; }\n' > "$f/Common/src/mobile/java/tk/glucodata/Cloud.java"
printf 'class Cloud { }\n' > "$f/docinabox/app-java/tk/glucodata/Cloud.java"
cat > "$f/Common/src/mobile/java/tk/glucodata/A.java" <<'EOF'
// https://java-comment.example.net
class A { String u = "https://java-kept.example.com/v1"; String pkg = "tk.glucodata.Natives"; }
EOF
printf '<resources><string name="a">https://res-host.example.org</string></resources>\n' > "$f/Common/src/main/res/values/strings.xml"
printf '<resources><string name="app_name">DocInABox Sugar</string></resources>\n' > "$f/docinabox/res/values/strings.xml"
printf 'Common/src/main/res/values/strings.xml\nCommon/src/mobile/java/tk/glucodata/A.java\ndocinabox/app-java/tk/glucodata/Cloud.java\ndocinabox/res/values/strings.xml\n' > "$f/list.txt"
cat > "$f/cpp/net.h" <<'EOF'
#define RELAY "macro-host.example.net"
EOF
printf 'const char *never = "https://never-included.example.com";\n' > "$f/cpp/unused.h"
cat > "$f/cpp/main.c" <<'EOF'
#include "net.h"
/* https://c-comment.example.com */
#ifndef DOCINABOX
static const char *cloud = "https://compiled-out.example.com/upload";
#endif
static const char *kept = "https://kept-native.example.com/";
const char *relay(void) { return RELAY; }
#define DOMAIN ".example.net"
static const char *adjacent = "https://adj-api." "adjacent-host.example.com";
static const char *adjbare = "adj-bare" ".example.org", *macro = "adj-macro" DOMAIN;
EOF
printf 'project(x)\nset(U "https://cmake-set.example.org/y")\n' > "$f/cpp/CMakeLists.txt"
printf '%s\n' "$f/cpp/CMakeLists.txt" > "$f/cxx/arm64-v8a/build_file_index.txt"
cc_json() {   # cc_json <flags>: compile_commands.json compiling main.c with these flags
  printf '[{"directory": "%s", "command": "cc %s -I%s -o main.o -c %s", "file": "%s"}]\n' \
    "$f/cxx/arm64-v8a" "$1" "$f/cpp" "$f/cpp/main.c" "$f/cpp/main.c" > "$f/cxx/arm64-v8a/compile_commands.json"
}
cc_json "-DDOCINABOX=1"
run=(CHECK_HOSTS_ROOT="$f" CHECK_HOSTS_SOURCES="$f/list.txt" CHECK_HOSTS_NATIVE="$f/cxx" CHECK_HOSTS_BASELINE="$f/baseline.txt"
     CHECK_HOSTS_ABIS=arm64-v8a)
expected="gradle-repo.example.org java-kept.example.com res-host.example.org kept-native.example.com
macro-host.example.net cmake-set.example.org adj-api adj-api.adjacent-host.example.com
adjacent-host.example.com adj-bare.example.org adj-macro.example.net example.org example.net"
printf '# fixture\n' > "$f/baseline.txt"
for h in $expected; do printf '%s\tlink\tfixture\n' "$h" >> "$f/baseline.txt"; done
expect 0 "fixture: comments, a left-out class, #ifndef DOCINABOX and unused headers are not read" "${run[@]}"
for h in $expected; do
  grep -v "^$h	" "$f/baseline.txt" > "$f/without.txt"
  expect 1 "fixture: $h is found" "${run[@]}" CHECK_HOSTS_BASELINE="$f/without.txt"
done
# A line found only in the built APK (+apk) is not expected in the sources (check-apk-hosts.sh keeps it
# honest), and --shrink-baseline keeps it; a kind with any other suffix fails.
{ cat "$f/baseline.txt"; printf 'apk-only.example.org\tlicence+apk\tA dependency licence\n'; } > "$f/apk.txt"
expect 0 "fixture: a +apk baseline line is not expected in the sources" "${run[@]}" CHECK_HOSTS_BASELINE="$f/apk.txt"
sed 's/\tlicence+apk\t/\tlicence+web\t/' "$f/apk.txt" > "$f/apkbad.txt"
expect 1 "fixture: a kind with another suffix fails" "${run[@]}" CHECK_HOSTS_BASELINE="$f/apkbad.txt"
cp "$f/apk.txt" "$f/shrink.txt"
env "${run[@]}" CHECK_HOSTS_BASELINE="$f/shrink.txt" "$check" --shrink-baseline > /dev/null
if cmp -s "$f/shrink.txt" "$f/apk.txt"; then echo "ok   fixture: --shrink-baseline keeps +apk lines"
else echo "FAIL fixture: --shrink-baseline dropped a +apk line"; failures=$((failures + 1)); fi

# The ABIs come from Common/build.gradle's 'all' list; each must have been built.
printf "def selectedAbis = [\n        'all': ['armeabi-v7a', 'arm64-v8a'],\n]\n" > "$f/Common/build.gradle"
expect 2 "fixture: an ABI in Common/build.gradle's 'all' list that was not built fails" "${run[@]}" CHECK_HOSTS_ABIS=
expect_output "no compile_commands.json for armeabi-v7a" "  ... and names it"
: > "$f/Common/build.gradle"
expect 2 "fixture: no 'all' list in Common/build.gradle fails" "${run[@]}" CHECK_HOSTS_ABIS=
cc_json ""
expect 1 "fixture: without -DDOCINABOX=1 the #ifndef DOCINABOX host is found" "${run[@]}"
expect_output "compiled-out.example.com  cpp/main.c:4" "  ... with its file and line"
cc_json "-DDOCINABOX=1"
for src in jgchat/chat.c net/libreview/libreview.cpp net/ICE/ICE.cpp libjuice/src/agent.c; do
  mkdir -p "$(dirname "$f/cpp/$src")"
  printf 'void removed(void) {}\n' > "$f/cpp/$src"
  printf '[{"directory": "%s", "command": "cc -o x.o -c %s", "file": "%s"}]\n' \
    "$f/cxx/arm64-v8a" "$f/cpp/$src" "$f/cpp/$src" > "$f/cxx/arm64-v8a/compile_commands.json"
  expect 2 "fixture: $src (a removed cloud) in the native build fails" "${run[@]}"
done
cc_json "-DDOCINABOX=1 -DBROKEN=("
printf '#if BROKEN\n#endif\n' >> "$f/cpp/main.c"
expect 2 "fixture: a compile command that fails to preprocess fails" "${run[@]}"

# 7. --shrink-baseline removes stale lines and never adds one.
cp "$tmp/stale.txt" "$tmp/shrink.txt"
CHECK_HOSTS_BASELINE="$tmp/shrink.txt" "$check" --shrink-baseline > /dev/null
if cmp -s "$tmp/shrink.txt" "$here/hosts-baseline.txt"; then echo "ok   --shrink-baseline drops the stale line"
else echo "FAIL --shrink-baseline"; diff "$here/hosts-baseline.txt" "$tmp/shrink.txt" || true; failures=$((failures + 1)); fi
cp "$tmp/missing.txt" "$tmp/shrink2.txt"
CHECK_HOSTS_BASELINE="$tmp/shrink2.txt" "$check" --shrink-baseline > /dev/null
if cmp -s "$tmp/shrink2.txt" "$tmp/missing.txt"; then echo "ok   --shrink-baseline does not add a missing host"
else echo "FAIL --shrink-baseline added a line"; failures=$((failures + 1)); fi


if [ "$failures" -gt 0 ]; then echo "$failures check-hosts self-tests failed"; exit 1; fi
echo "All check-hosts self-tests passed."
