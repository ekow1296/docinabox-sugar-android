# DocInABox Sugar build environment (Linux): Juggluco builds only on Linux, because CMake
# compiles a host tool (rtlpp) with the host C++ compiler and ICU before the Android code.
#
# Build the image (the build context must contain `licenses/`, a copy of an Android SDK
# licences folder whose licences you have already accepted; nothing is accepted here):
#   docker build -t docinabox-sugar-build -f docinabox/build/Dockerfile <context with licenses/>
# Build Sugar (from the repository root):
#   docker run --rm -v "$PWD:/src" -v docinabox-sugar-gradle:/root/.gradle -w /src docinabox-sugar-build \
#     ./gradlew :Common:assembleMobileLibre3SiDexNogoogleDebug -Pdocinabox=true
FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive \
    ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64

RUN apt-get update && apt-get install -y --no-install-recommends \
        openjdk-21-jdk-headless g++ make ninja-build pkg-config libicu-dev \
        unzip curl ca-certificates git python3 file \
    && rm -rf /var/lib/apt/lists/*

# Android command-line tools 19.0 (build 13114758), from Google's Android SDK repository.
RUN mkdir -p "$ANDROID_HOME/cmdline-tools" \
    && curl -fsSL -o /tmp/clt.zip https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip \
    && unzip -q /tmp/clt.zip -d "$ANDROID_HOME/cmdline-tools" \
    && mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest" \
    && rm /tmp/clt.zip

# Licences already accepted by the developer (copied, not accepted here).
COPY licenses/ /opt/android-sdk/licenses/

# The versions Juggluco's build asks for: compileSdk 36, NDK 30.0.16248370, CMake 4.1.2.
RUN "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install \
        "platforms;android-36" "build-tools;36.0.0" "platform-tools" \
        "ndk;30.0.16248370" "cmake;4.1.2" < /dev/null \
    && rm -rf /root/.android/cache

ENV PATH="$ANDROID_HOME/cmake/4.1.2/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
WORKDIR /src
