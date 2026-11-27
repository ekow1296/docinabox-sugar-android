#!/usr/bin/env bash
# Build DocInABox Sugar on Windows (Git Bash + Docker): Juggluco builds only on Linux, and Git
# for Windows checks its 69 symbolic links out as plain text files. This copies the working tree
# into a Docker volume, turns those files back into real symlinks, builds there (the volume keeps
# the build caches) and copies the APKs and test reports back to Common/build/docinabox-out/.
#
#   docinabox/build/build-on-windows.sh [gradle tasks and options]
#   default: debug APK (arm64) and unit tests
#
# Needs the image from docinabox/build/Dockerfile, tagged docinabox-sugar-build.
set -euo pipefail
cd "$(dirname "$0")/../.."
repo="$(pwd -W 2>/dev/null || pwd)"
tasks=("$@")
[ ${#tasks[@]} -eq 0 ] && tasks=(-Pabi=arm64-v8a :Common:assembleMobileLibre3SiDexNogoogleDebug :Common:testMobileLibre3SiDexNogoogleDebugUnitTest)

# Symlinks as Git records them (mode 120000): the file's text is the link target.
git ls-files -s | awk '$1=="120000"{print $4}' > Common/build-symlinks.txt

status=0
MSYS_NO_PATHCONV=1 docker run --rm \
  -v "$repo:/src" -v docinabox-sugar-work:/work -v docinabox-sugar-gradle:/root/.gradle \
  docinabox-sugar-build bash -c '
    set -euo pipefail
    tar -C /src --exclude=./Common/build --exclude=./Common/.cxx --exclude=./.gradle --exclude=./build -cf - . | tar -C /work -xf -
    cd /work
    while read -r link; do
      target=$(cat "$link" 2>/dev/null || readlink "$link")
      rm -rf "$link"; ln -s "$target" "$link"
    done < Common/build-symlinks.txt
    printf "sdk.dir=/opt/android-sdk\ncmake.dir=/opt/android-sdk/cmake/4.1.2\n" > local.properties
    status=0
    ./gradlew --console=plain --no-daemon -Pdocinabox=true -PlibreIndependent=true "$@" || status=$?
    mkdir -p /src/Common/build/docinabox-out
    find Common/build/outputs/apk -name "*.apk" -exec cp {} /src/Common/build/docinabox-out/ \; 2>/dev/null || true
    [ -d Common/build/test-results ] && cp -r Common/build/test-results /src/Common/build/docinabox-out/ || true
    exit $status
  ' bash "${tasks[@]}" || status=$?
rm -f Common/build-symlinks.txt
exit $status
