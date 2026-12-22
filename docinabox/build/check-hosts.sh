#!/usr/bin/env bash
# DocInABox Sugar: network host check for the Sugar build (SUGAR.md, "Host check").
#
# Sugar may send readings only to the DocInABox server the patient paired with; no maker or
# third-party cloud. This lists every host named in what is compiled into the Sugar variant
# (mobileLibre3SiDexNogoogle with -Pdocinabox=true), outside comments, and compares the hosts with
# docinabox/build/hosts-baseline.txt:
#   - a host that is not in the baseline fails (a new cloud, or a new link that needs a reason);
#   - a baseline line whose host is gone fails too, so the baseline shrinks in the same change that
#     removes the host, and the host cannot come back unnoticed;
#   - every baseline line needs a kind and a reason.
#
# What is scanned comes from the build itself, not from a hand-made list, so a build change moves
# the scan with it. Build first:
#   ./gradlew -Pdocinabox=true -PlibreIndependent=true :Common:assembleMobileLibre3SiDexNogoogleDebug :Common:sugarSourceList
#   - Java, Kotlin, resources, assets, manifests: Common/build/docinabox/sugar-sources.txt, written by
#     the sugarSourceList task (docinabox/sugar.gradle) from the Sugar debug variant's compile task
#     (so sugar.gradle's Java exclusions apply) and source sets; generated BuildConfig included;
#   - C and C++: every command in CMake's compile_commands.json for the variant, for every ABI the
#     release build packages (Common/build.gradle's 'all' list; the check fails if one is missing), run through the
#     preprocessor with the build's flags (native-sources.py), so CMake's `if(NOT DOCINABOX)`
#     exclusions, `#ifndef DOCINABOX` blocks and headers that are never included are left out;
#   - the Gradle build files and the CMake files the configure step read (build-time hosts).
# Not scanned here: prebuilt native libraries (jniLibs) and Gradle dependencies (AndroidX, ZXing);
# check-apk-hosts.sh scans the built APK's dex files and native libraries against the same baseline.
#
# Baseline lines: <host> TAB <kind> TAB <reason>. Kinds:
#   net      a network feature still compiled in that can connect to it (switched off or not)
#   link     only opened in the user's browser, or only shown as text
#   licence  only in licence or copyright text
#   schema   an XML namespace or schema name; never fetched
#   local    localhost, a private address, a placeholder, or a host on the patient's own network
#   build    used only by the build (a repository, the Gradle download); not in the APK
#   name     not a host: an identifier that happens to end in a real top-level domain
# A kind may end in "+apk": found only in the built APK (a dependency or prebuilt library), by
# check-apk-hosts.sh, which fails when such a host is gone; this check does not expect it in the sources.
# The DocInABox server is never in the code (pairing supplies it): there is no kind for it, and a
# DocInABox host in the code fails as a new host. Every "net" host is in SUGAR.md's clouds table.
#
#   docinabox/build/check-hosts.sh                    check against the baseline (CI)
#   docinabox/build/check-hosts.sh --report           list every host with the files that name it, exit 0
#   docinabox/build/check-hosts.sh --shrink-baseline  drop baseline lines whose host is gone; never adds one
#
# Environment (for test-check-hosts.sh): CHECK_HOSTS_ROOT (repository root), CHECK_HOSTS_BASELINE
# (baseline), CHECK_HOSTS_SOURCES (the source list), CHECK_HOSTS_NATIVE (folder with <abi>/compile_commands.json),
# CHECK_HOSTS_ABIS (the ABIs that must be there; default: Common/build.gradle's 'all' list).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "${CHECK_HOSTS_ROOT:-$here/../..}" && pwd)"
BASELINE="${CHECK_HOSTS_BASELINE:-$here/hosts-baseline.txt}"
SOURCES="${CHECK_HOSTS_SOURCES:-$root/Common/build/docinabox/sugar-sources.txt}"
NATIVE="${CHECK_HOSTS_NATIVE:-$root/Common/.cxx/tools/mobileLibre3SiDexNogoogleDebug}"
KINDS='net|link|licence|schema|local|build|name'
# Build files: their hosts are build-time (repositories) or end up in BuildConfig, which is scanned too.
BUILD_FILES=(build.gradle settings.gradle gradle.properties Common/build.gradle docinabox/sugar.gradle
             gradle/wrapper/gradle-wrapper.properties)
build_hint="build first, every ABI (no -Pabi): ./gradlew -Pdocinabox=true -PlibreIndependent=true :Common:assembleMobileLibre3SiDexNogoogleDebug :Common:sugarSourceList"

cd "$root"
[ -s "$SOURCES" ] || { echo "check-hosts: no source list $SOURCES; $build_hint" >&2; exit 2; }
shopt -s nullglob
ccs=("$NATIVE"/*/compile_commands.json)
shopt -u nullglob
[ "${#ccs[@]}" -gt 0 ] || { echo "check-hosts: no $NATIVE/<abi>/compile_commands.json; $build_hint" >&2; exit 2; }
# Every ABI the release build packages: their native code differs (#if __aarch64__, ...).
abis="${CHECK_HOSTS_ABIS:-$(sed -n "s/^[[:space:]]*'all':[[:space:]]*\[\(.*\)\],\{0,1\}[[:space:]]*\$/\1/p" Common/build.gradle | tr -d "' " | tr ',' ' ')}"
[ -n "${abis// /}" ] || { echo "check-hosts: cannot read the release ABIs ('all': [...]) in Common/build.gradle" >&2; exit 2; }
for abi in $abis; do
  [ -f "$NATIVE/$abi/compile_commands.json" ] || {
    echo "check-hosts: no compile_commands.json for $abi (the release build packages: $abis); $build_hint" >&2; exit 2; }
done

missing=()
for f in "${BUILD_FILES[@]}"; do [ -f "$f" ] || missing+=("$f"); done
while read -r f; do [ -e "$f" ] || missing+=("$f"); done < "$SOURCES"
if [ "${#missing[@]}" -gt 0 ]; then
  echo "check-hosts: listed but not found under $root (stale build? $build_hint):" >&2
  printf '  %s\n' "${missing[@]:0:20}" >&2
  exit 2
fi
if grep -q '^\.\./' "$SOURCES"; then
  echo "check-hosts: the source list names files outside the repository:" >&2
  grep '^\.\./' "$SOURCES" | head >&2
  exit 2
fi

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
python3 -I "$here/native-sources.py" "$root" "$tmp/native" "${ccs[@]}" > "$tmp/native.list"

# The list must show the build's own exclusions: the Java classes sugar.gradle leaves out are not in
# it, the stand-ins in docinabox/app-java are; CMake's DOCINABOX switch left the ChatGPT client
# (jgchat), the LibreView client (net/libreview) and internet mirroring (net/ICE, libjuice) out.
# If this fails, the list is not the Sugar build's, and nothing it says can be trusted.
excluded=$(sed -n "/def cloudClasses/,/collect/p" docinabox/sugar.gradle | grep -o "'src/[^']*\.java'" | tr -d "'" | sed 's#^#Common/#' || true)
[ -n "$excluded" ] || { echo "check-hosts: cannot read cloudClasses in docinabox/sugar.gradle" >&2; exit 2; }
for f in $excluded; do
  if grep -qxF "$f" "$SOURCES"; then echo "check-hosts: $f is in the source list, but sugar.gradle excludes it" >&2; exit 2; fi
done
# Every stand-in in docinabox/app-java is compiled into Sugar.
while read -r standin; do
  grep -qxF "$standin" "$SOURCES" || { echo "check-hosts: stand-in $standin is not in the source list" >&2; exit 2; }
done < <(find docinabox/app-java -name '*.java' | LC_ALL=C sort)
grep -q '^docinabox/res/values/' "$SOURCES" || { echo "check-hosts: docinabox/res is not in the source list" >&2; exit 2; }
if grep -q '/jgchat/' "$tmp/native.list"; then echo "check-hosts: jgchat (ChatGPT) is in the native build" >&2; exit 2; fi
if grep -q '/net/libreview/' "$tmp/native.list"; then echo "check-hosts: net/libreview (LibreView) is in the native build" >&2; exit 2; fi
if grep -qE '/net/ICE/(ICE|ICE_data|ContextHTTPS)\.cpp$|/libjuice/src/' "$tmp/native.list"; then
  echo "check-hosts: internet mirroring (net/ICE, libjuice) is in the native build" >&2; exit 2; fi

{ cat "$SOURCES" "$tmp/native/.cmake-files"; printf '%s\n' "${BUILD_FILES[@]}"; } | LC_ALL=C sort -u \
  | perl "$here/extract-hosts.pl" > "$tmp/hits"
# Native files: the preprocessed copies, named by their paths in the repository.
(cd "$tmp/native" && perl "$here/extract-hosts.pl" < "$tmp/native.list") >> "$tmp/hits"
hits=$(cat "$tmp/hits")
found=$(printf '%s\n' "$hits" | cut -f1 | grep . | LC_ALL=C sort -u || true)

case "${1:-}" in
  --report)
    printf '%s\n' "$found" | while read -r h; do
      [ -n "$h" ] || continue
      n=$(printf '%s\n' "$hits" | awk -F'\t' -v h="$h" '$1==h' | wc -l | tr -d ' ')
      echo "$h ($n)"
      printf '%s\n' "$hits" | awk -F'\t' -v h="$h" '$1==h && n++ < 5 {print "  " $2}'
    done
    exit 0 ;;
  --shrink-baseline)
    t=$(mktemp)
    awk -F'\t' 'NR==FNR {keep[$1]=1; next} /^#/ || /^$/ || ($1 in keep) || $2 ~ /\+apk$/' \
      <(printf '%s\n' "$found") "$BASELINE" > "$t"
    removed=$(( $(wc -l < "$BASELINE") - $(wc -l < "$t") ))
    mv "$t" "$BASELINE"
    echo "Baseline shrunk by $removed lines."
    exit 0 ;;
  "") ;;
  *) echo "usage: $0 [--report|--shrink-baseline]" >&2; exit 2 ;;
esac

entries=$(grep -vE '^(#|$)' "$BASELINE" || true)
known=$(printf '%s\n' "$entries" | cut -f1 | grep . | LC_ALL=C sort -u || true)
fail=0

bad=$(printf '%s\n' "$entries" | grep . | awk -F'\t' -v k="^($KINDS)(\\+apk)?\$" 'NF != 3 || $2 !~ k || $3 ~ /^[[:space:]]*$/' || true)
if [ -n "$bad" ]; then
  echo "Baseline lines without <host> TAB <kind> TAB <reason> (kind is one of ${KINDS//|/, }, optionally with +apk):"
  printf '%s\n' "$bad" | sed 's/^/  /'
  fail=1
fi
dups=$(printf '%s\n' "$entries" | cut -f1 | grep . | LC_ALL=C sort | uniq -d || true)
if [ -n "$dups" ]; then
  echo "Hosts listed more than once in the baseline:"
  printf '%s\n' "$dups" | sed 's/^/  /'
  fail=1
fi

new=$(LC_ALL=C comm -23 <(printf '%s\n' "$found" | grep . || true) <(printf '%s\n' "$known" | grep . || true))
# Lines found only in the APK (+apk) are check-apk-hosts.sh's to keep honest.
known_here=$(printf '%s\n' "$entries" | awk -F'\t' '$2 !~ /\+apk$/ {print $1}' | grep . | LC_ALL=C sort -u || true)
gone=$(LC_ALL=C comm -13 <(printf '%s\n' "$found" | grep . || true) <(printf '%s\n' "$known_here" | grep . || true))
if [ -n "$new" ]; then
  echo "New hosts in the Sugar build, not in ${BASELINE#"$root"/}:"
  printf '%s\n' "$new" | while read -r h; do
    printf '%s\n' "$hits" | awk -F'\t' -v h="$h" '$1==h && n++ < 3 {print "  " h "  " $2}'
  done
  echo "A host that can receive data must not ship, and the DocInABox server is never hard-coded."
  echo "A browser link, licence text or name can be added to the baseline with its kind and reason."
  fail=1
fi
if [ -n "$gone" ]; then
  echo "Gone from the build but still in the baseline (run docinabox/build/check-hosts.sh --shrink-baseline):"
  printf '%s\n' "$gone" | sed 's/^/  /'
  fail=1
fi
[ "$fail" = 0 ] || exit 1

echo "No hosts beyond the baseline: $(printf '%s\n' "$known" | grep -c .) hosts," \
     "$(printf '%s\n' "$entries" | awk -F'\t' '$2=="net"' | grep -c . || true) of them net."
