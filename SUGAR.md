# DocInABox Sugar (Android glucose app)

DocInABox Sugar is a fork of [Juggluco](https://github.com/j-kaltes/Juggluco) by Jaap Korthals Altes, licensed under the GNU GPL v3 (see `LICENSE.txt`). Repository: [ekow1296/docinabox-sugar-android](https://github.com/ekow1296/docinabox-sugar-android); it is the `android/docinabox-sugar-android` submodule of [ekow1296/docinabox-devices-server](https://github.com/ekow1296/docinabox-devices-server).

App ID `gh.com.docinabox.sugar`, so it installs alongside Juggluco and the ring app, DocInABox Pulse. It reads the sensor over Bluetooth and uploads every reading to the patient's DocInABox account through DocInABox's Nightscout-compatible endpoint. It never uploads to a sensor maker's cloud.

## Sensors

| Sensor | In Sugar | Notes |
|---|---|---|
| Dexcom G7 / ONE+ | Yes | Juggluco's own pairing (J-PAKE with keys made at run time from the sensor code). |
| FreeStyle Libre 2 (EU) | Yes | Juggluco's independent implementation (`-PlibreIndependent=true`), no Abbott library. |
| FreeStyle Libre 3 | Yes | See the legal note below. |
| Sibionics GS1 | No | Needs Sibionics' own closed-source library, which is not in Juggluco's source and which we do not ship. Patients keep using stock Juggluco with DocInABox's Nightscout endpoint. |
| Sibionics GS3 | Built, untested | Juggluco's own GS3 code is in the Sugar variant. A GS3 sensor is bound to a Sibionics account ID. Juggluco can fetch that ID by signing in to Sibionics' cloud; Sugar cannot (removed, see below): the patient types the ID. A sensor first used with the Sibionics app needs that app's account ID, which its users may not know; a new sensor can be bound to any number other than 0 (from Juggluco's help, not yet tried with a real sensor). |
| Ottai | No | Stays on stock xDrip+ companion mode (companion tier). |

**Legal note (decision of 2026-11-27).** Juggluco's Libre 3 code contains values taken from Abbott's Libre 3 app (hard-coded app private keys and white-box crypto tables, `Common/src/main/cpp/libre3/process/`), and its Libre 2 code re-implements Abbott's processing. The DocInABox owner chose to ship Dexcom G7, Libre 2 and Libre 3 knowing this carries legal risk (copyright and anti-circumvention), Libre 3 most. Get legal advice before distributing Sugar beyond testing.

## What DocInABox changes

Everything is switched on only by `-Pdocinabox=true`; without it the build is upstream Juggluco.

| Path | Purpose |
|---|---|
| `Common/build.gradle` | One added line at the end: `apply from: "../docinabox/sugar.gradle"`. |
| `docinabox/sugar.gradle` | Builds only `mobileLibre3SiDexNogoogle` (Libre 2/3 and Dexcom, no Google services); app ID and name; `-DCLARITY=OFF`, `-DLIBRE2_EU_INDEPENDENT=ON`, `-DDOCINABOX=1` (C/C++) and `-DDOCINABOX=ON` (CMake); writes the list of the files the Sugar variant is built from for the host check (`sugarSourceList`); leaves Juggluco's ChatGPT chat screen (`Common/src/mobile/.../JugglucoChat.java`) Sibionics GS3 login (`Common/src/mobile/.../GS3ID.java`, `Common/src/mobileSi/.../GetGS3ID.java`), LibreView client (`Libreview.java`, `LibreReceiverApi.java`, `LibreReceiverPss.java`) and Dexcom Clarity screens (`Clarity.java`, `ClarityLogin.java`, `ClarityAmounts.java`) out of the Java compile; the pairing screen, its tests and the ZXing QR scanner (Apache 2.0); release APK `docinabox-sugar-<version>.apk`. |
| `docinabox/java/tk/glucodata/docinabox/` | `Sugar` (switches and hooks), `PairingCode`, `Redeem`, `SugarPairing`, `SugarMirror` (Wi-Fi mirroring rules). In every build; they do nothing unless `BuildConfig.DOCINABOX`. |
| `docinabox/app-java/.../PairActivity.java` | The "Sugar pairing" screen (Sugar build only). |
| `docinabox/app-java/tk/glucodata/JugglucoChat.java` | An empty stand-in for Juggluco's ChatGPT chat (Sugar build only), so Juggluco's callers still compile. |
| `docinabox/app-java/tk/glucodata/GetGS3ID.java`, `GS3ID.java` | Stand-ins for Juggluco's Sibionics GS3 account ID screens (Sugar build only): the patient types the account ID; no Sibionics sign-in, no network code. |
| `docinabox/app-java/tk/glucodata/Libreview.java`, `Clarity.java` | Stand-ins for Juggluco's LibreView client and Dexcom Clarity screens (Sugar build only): the one method `Settings.java` calls, doing nothing; no network code. Their rows are hidden. |
| `docinabox/cpp/` | Native stand-ins (Sugar build only): `no-libreview.cpp` for `net/libreview/`, `no-internet-mirroring.cpp` for `net/ICE/` and `libjuice`; they keep the JNI entry points and functions the rest of Juggluco calls, and connect nothing. |
| `docinabox/res/`, `docinabox/AndroidManifest.xml` | Name "DocInABox Sugar", DocInABox launcher icon, the pairing screen and its launcher entry; removes the chat's file provider; `usesCleartextTraffic` false. |
| `docinabox/res-release/`, `docinabox/res-debug/` | The network security config, replacing Juggluco's (which allows plain http everywhere): no cleartext in release; debug also allows http to localhost, 127.0.0.1 and 10.0.2.2. See "HTTPS only". |
| `docinabox/test/` | JVM unit tests for pairing codes, redeem answers, status lines and the User-Agent; `SugarNoChatTest` (only the empty chat stand-in is compiled), `SugarNoSibionicsCloudTest` (only the GS3 stand-ins are compiled), `SugarNoMakerCloudTest` (only the LibreView and Clarity stand-ins are compiled), `SugarHttpsTest` (https only, the Nightscout lock and their hooks), `SugarMirrorTest` (mirroring: typed home network IP addresses and a password; mirrors switched off are shown). |
| `docinabox/build/check-apk-clouds.sh` | Fails if a built APK holds a removed cloud: the ChatGPT chat (OpenAI hosts, its JNI functions or classes, its file provider in the manifest) the Sibionics login (Sibionics and Sisensing hosts, its request header and login path), the LibreView client (freestyleserver.com, libreview.io, its classes), Dexcom Clarity's sign-in (Dexcom's identity hosts, its screens) or internet mirroring (the STUN server, TURN relay and token hosts), in any file or in the resource strings; needs `aapt2` from `$ANDROID_HOME/build-tools` and fails if it is missing. CI runs it on the debug and release APKs. |
| `docinabox/build/check-apk-https.sh`, `check-apk-https-test.sh` | Fails if a built APK allows plain http: the manifest's `usesCleartextTraffic` and network security config, read with `aapt2` (release: no cleartext at all; debug: only the local test hosts). CI runs it on the debug and release APKs; its self-test uses a fake `aapt2`. |
| `docinabox/build/check-actions.sh`, `check-actions.py`, `check-actions-test.sh`, `actions-guard-requirements.txt` | CI guard, the same files as the DocInABox server's `.github/` (all five repositories use one guard): every GitHub Action in `.github/workflows` is GitHub-made (`actions/*`) and pinned to a full 40-character commit SHA. `check-actions.sh` reads the lines (block, flow and quoted forms; explicit and escaped keys are refused), `check-actions.py` reads the YAML (merge keys, anchors and aliases, any case, duplicate keys and invalid YAML fail), with its own pass/fail cases. CI installs PyYAML in a venv from the hash-pinned requirements file (`pip --require-hashes --only-binary=:all:`). No third-party actions: the Gradle wrapper check and cache are shell plus `actions/cache`. To update an Action, resolve the tag with `git ls-remote https://github.com/actions/<name> refs/tags/<tag>` and keep the tag as a comment. |
| `docinabox/build/check-gradle-distribution.sh`, `test-check-gradle-distribution.sh` | CI guard: `gradle-wrapper.properties` is read strictly (each line blank, a comment, or plain `key=value` with a known wrapper key, once, no spaces and no backslash but `\:`, so `key value`, `key: value`, continuations and `\u` escapes fail), names an official Gradle release and sets `distributionSha256Sum` to Gradle's published SHA-256 for it (fetched from services.gradle.org), so the wrapper refuses any other download. When updating Gradle, take the checksum from `https://services.gradle.org/distributions/gradle-<version>-bin.zip.sha256`. |
| `docinabox/build/check-hosts.sh` (`extract-hosts.pl`, `native-sources.py`, `tlds.txt`, `hosts-baseline.txt`, `test-check-hosts.sh`) | Host check: fails on any host in the Sugar build that is not in the reviewed baseline, and on a baseline line whose host is gone; see "Host check" below. CI runs its self-test and the check after the debug build. |
| `docinabox/build/check-apk-hosts.sh`, `test-check-apk-hosts.sh` | APK host check (`apk-strings.py` reads the strings): the strings of every dex file and native library in the built APK (dependencies and prebuilt libraries included), against the same baseline; see "Host check". CI runs its self-test, a report and the check on the debug APK, and the check (`--new-only`) on the release APK. |
| `docinabox/build/Dockerfile` | The Linux build environment (Juggluco does not build on Windows). |
| Hooks in Juggluco's files | `Applic.java` (switch cloud uploads off at start), `Settings.java` (hide LibreView and Dexcom Clarity), `Backup.java` (hide internet mirroring and relay servers; Wi-Fi mirrors need a password and typed home-network IP addresses on Save and when switched on), `NightPost.java` (User-Agent, upload result, address and secret read-only, paired address only on Save and on every upload, delete and v3 token request), `Nightscout.java` (web server's page upload hidden, "Local only" forced and hidden, https server off and hidden), `Menus.java` (hide the ChatGPT button), `libreview.cpp` (LibreView thread never starts), `ICEConnect.hpp` (internet mirroring refused), `CMakeLists.txt` (ChatGPT chat's native client `jgchat`, the LibreView client `net/libreview` and internet mirroring `net/ICE` with `libjuice` not built; stand-ins in `docinabox/cpp`), `appcurve.cpp` (the graph's tap menu starts after its ChatGPT item). Each is marked `DocInABox Sugar`. |

### Clouds removed

| Juggluco feature | Where it sent data | In Sugar |
|---|---|---|
| LibreView upload, Libre receiver API | Abbott (fsll.freestyleserver.com and fsll3.freestyleserver.com, which give the LibreView server; libreapi-c-nl.libreview.io) | Removed from the build: `Libreview.java`, `LibreReceiverApi.java`, `LibreReceiverPss.java` left out (a `Libreview` stand-in with no network code keeps `Settings.java` compiling); `net/libreview/` not compiled (CMake `DOCINABOX`; `docinabox/cpp/no-libreview.cpp` keeps its JNI entry points, doing nothing); switch hidden. Libre 2 and 3 sensors are read as before. `SugarNoMakerCloudTest`, the host check and `check-apk-clouds.sh` check it |
| Dexcom Clarity | Dexcom (global.dexcom.com, gcs2.dexcom.com; sign-in pages on dexcom.com, dexcom.eu) | Removed from the build: native uploader not built (`-DCLARITY=OFF`); `Clarity.java`, `ClarityLogin.java`, `ClarityAmounts.java` left out (a `Clarity` stand-in with no network code keeps `Settings.java` compiling); button hidden. Dexcom G7 sensors are read as before. Checked as LibreView |
| Internet mirroring (ICE): mirrors to the patient's other devices over the internet through a signalling exchange, a STUN server and TURN relays (Twilio, ExpressTurn or one the patient sets), so readings can pass through third parties | Google STUN (stun.l.google.com), TURN relays | Removed from the build: `net/ICE/ICE.cpp`, `ICE_data.cpp`, `ContextHTTPS.cpp` and the `libjuice` ICE library not compiled (CMake `DOCINABOX`; `docinabox/cpp/no-internet-mirroring.cpp` keeps the names Juggluco's mirroring code uses, connecting nothing); `ICEConnect.hpp` refuses a connection; internet and relay controls hidden. Mirroring over the patient's own Wi-Fi or Bluetooth stays |
| ChatGPT chat (`jgchat`, `JugglucoChat`): signs in to OpenAI, sends glucose, food and activity data | OpenAI (auth.openai.com, chatgpt.com) | Removed from the build: native client not compiled (CMake `DOCINABOX`), Java screen and file provider left out, Menus button hidden; the graph's tap menu has no ChatGPT row (it starts at Juggluco's second item, taps still map to the right items); `check-apk-clouds.sh` checks the APK in CI |
| Sibionics GS3 "Retrieve from server": signs in with the patient's Sibionics email and password to read the sensor's account ID | Sibionics (cgm.sibionics.io, then its regional host such as cgm-ce.sisensing.com) | Removed from the build: `GS3ID.java` and `GetGS3ID.java` left out; Sugar's own GS3 screen only takes a typed account ID; `check-apk-clouds.sh` checks the APK in CI |
| Nightscout uploader | The configured Nightscout | Kept: set by pairing to DocInABox only; the address and secret are read-only in settings, and uploads go only to the paired address |

Local features stay, with limits:

- **Wi-Fi mirroring** between the patient's own devices works only on the home network and needs a password. Juggluco sends mirrored readings over plain TCP, encrypted only when a password is set, to any address typed. In Sugar every address must be typed as an IP address (a name such as `tablet.home` is refused, because it could later point anywhere; Sugar never looks names up), and must be loopback or private: 10/8, 172.16/12, 192.168/16, 127/8, fc00::/7 or fe80::/10. Save, and switching a mirror on, are refused without a password or with any other address: "Mirroring works only on your home network and needs a password." At start, a mirror saved by an older version that breaks these rules is switched off, and this is not silent: Sugar keeps a count (no addresses) and the pairing screen shows "A mirror to another device was switched off because it needs a password and your home network. Open Mirroring and set a password to turn it on again." until each such mirror is fixed and switched on, or deleted. Bluetooth mirroring and watch apps are unchanged.
- **The on-phone web server** answers only this phone: "Local only" is forced on and hidden, so it never serves readings over plain http to the local network. Its https server is off and its settings (the switch, port, private key and certificate chain) are hidden: upstream it listens on the local network whatever "Local only" says, and its API secret is optional. At start Sugar also switches it off if an older version had it on.
- **Health Connect** (on the phone) stays: off is recommended (decision 13).

## Pairing

1. On the patient's DocInABox page: **Your devices → Pair a glucose sensor** (a code of device type `cgm`, single use, 10 minutes, QR `docinabox-pair:<server>|<code>`).
2. In Sugar: **Sugar pairing → Scan the QR code** (or **Type the code**; debug builds use `http://localhost:8000`; release builds take only https, see "HTTPS only").
3. The server returns a device token for this phone and patient, and this phone's own Nightscout address `<server>/ns/d-<random>`. Sugar sets Juggluco's Nightscout uploader to that address with the token as secret (v1 `api-secret: SHA-1(token)`); the server stores only SHA-256 of that SHA-1. The patient never types a URL or secret.
4. Uploads carry `User-Agent: DocInABox-Sugar/<version>`; the server records `source_app` `docinabox-sugar/<version>` under this phone's device.
5. Readings from before this sensor was paired with the patient (a backlog, item 6) are not saved: the server stores the rest of the batch and counts them in `X-Rejected`. That is not a fault. Juggluco moves past a stored batch, so they are not sent again. Sugar counts, among the readings refused, those dated before this phone was paired (never more than the server refused). The pairing screen then says "These readings were from before this sensor was paired with you, so they were not saved." with a running count, reset when the phone pairs again or is unpaired. The Nightscout answer gives only a total, so other refusals are not counted.
5. **Unpair** in Sugar clears the uploader. Unpairing on the website stops the token at once: the next upload gets 401, Sugar stops uploading and shows "This phone was unpaired. Pair again to continue."

The token is kept in Juggluco's private settings, because Juggluco's native uploader reads the secret there (unlike Pulse, which keeps its token Keystore-encrypted).

## HTTPS only

Sugar sends the pairing code, the device token and readings only over https:

- **Pairing.** A QR code whose server is not https is refused with "This address is not secure. Use the QR code on your DocInABox page." `Redeem` checks the server again before any request, so a typed code with a server remembered by an older version gets the same answer. The Nightscout address the server returns must be https too, or the code is refused.
- **Nightscout settings.** The address and secret are set only by pairing: Juggluco's Nightscout screen shows them read-only, hides the reveal-secret switch and the API v3 box, and refuses to save any other address ("This address is set when you pair. To change it, pair again on the Sugar pairing screen."; an empty address, to switch the uploader off, is fine). Every request to an address other than the paired one, or one that is not https (upload, delete and the v3 token request), is refused before it is sent, and the pairing screen and Nightscout status say "Readings are not being sent because the address is not the one set at pairing. Pair again on the Sugar pairing screen."; and at start an uploader pointed anywhere else is switched off. A phone paired by an older version keeps its address if it is https.
- **Other upload targets.** Juggluco has one Nightscout uploader, so there is no second one to hide. Its web server's "Web page upload" button (added pages it could serve and send onward) is hidden. The web server itself stays, for this phone only (see "Local features" above).
- **Network.** The network security config allows no cleartext in release builds (only the system's certificate authorities); `usesCleartextTraffic` is false. Juggluco's own report pages on `http://127.0.0.1` open in the browser, not in Sugar, so they are not affected.
- **Debug builds only** also take `http://localhost`, `http://127.0.0.1` and `http://10.0.2.2` (the emulator's host), for a test server.

Tests: `SugarHttpsTest`; `check-apk-https.sh` on the built APKs.

## Build

Linux only (Juggluco's CMake builds a host tool with g++ and ICU). On Windows use the container:

```sh
docker build -t docinabox-sugar-build -f docinabox/build/Dockerfile <folder with Dockerfile and an accepted licenses/ copy>
docker run --rm -v "$PWD:/src" -v docinabox-sugar-gradle:/root/.gradle -w /src docinabox-sugar-build \
  ./gradlew :Common:assembleMobileLibre3SiDexNogoogleDebug :Common:testMobileLibre3SiDexNogoogleDebugUnitTest \
  -Pdocinabox=true -PlibreIndependent=true [-Pabi=arm64-v8a]
```

Juggluco's committed `local.properties` points at its author's SDK: give the container its own (`sdk.dir=/opt/android-sdk`). Check out with LF line endings (`git config core.autocrlf false`), or `gradlew` fails on Linux.

Release builds are signed only with the DocInABox Sugar key (`~/.docinabox/signing/docinabox-sugar-release.properties`, or `DOCINABOX_SUGAR_SIGNING_PROPERTIES`), never Juggluco's public "everyone" key; without it the release APK is unsigned (as in CI).

## Updating from upstream

```sh
git fetch https://github.com/j-kaltes/Juggluco.git primary
git merge FETCH_HEAD
```

Then rebuild and rerun the tests: the hooks are small, but Juggluco changes quickly. Re-check the clouds table after every update: CI's host check fails on every new host (see below).

## Host check

`docinabox/build/check-hosts.sh` lists every host named in what is compiled into Sugar, outside comments, and compares the list with `docinabox/build/hosts-baseline.txt` (`<host> TAB <kind> TAB <reason>`). A host not in the baseline fails, so does a baseline line whose host is gone (the baseline only shrinks; `--shrink-baseline` drops such lines, `--report` lists every host and where it is). The logic is DocInABox Pulse's (`extract-hosts.pl` and `tlds.txt` are copied from it: URLs, bare host names in quotes or XML, joined `+` strings, constants, placeholders).

What it reads comes from the build, after `:Common:assembleMobileLibre3SiDexNogoogleDebug :Common:sugarSourceList` with `-Pdocinabox=true -PlibreIndependent=true`:

- Java, Kotlin, resources, assets and manifests: `Common/build/docinabox/sugar-sources.txt`, from the variant's compile tasks (so `sugar.gradle`'s exclusions apply) and source sets, generated `BuildConfig` included. The check fails if the list holds a class `sugar.gradle` leaves out, lacks its stand-in or `docinabox/res`.
- C and C++: every command in CMake's `compile_commands.json`, for every ABI the release build packages (`armeabi-v7a` and `arm64-v8a`, Common/build.gradle's `'all'` list; the check fails if one was not built, so CI builds both), run through the preprocessor with the build's flags (`native-sources.py`), so `if(NOT DOCINABOX)` in CMake, `#ifndef DOCINABOX` blocks and headers never included are not read. Fails if `jgchat`, `net/libreview` or internet mirroring (`net/ICE`, `libjuice`) is compiled. Adjacent C/C++ string literals are joined (`"https://api." "x.com"`), as `+` chains are.
- The Gradle build files and the CMake files the configure step read.

Kinds: `net` (a network feature still compiled in), `link` (opened in the browser or shown as text), `licence`, `schema`, `local` (localhost, a placeholder), `build` (build time only), `name` (not a host); any of them with `+apk` when found only in the built APK. The DocInABox server is never in the code: pairing supplies it (debug builds default to `localhost`); there is no kind for it.

Baseline at the time of writing: 60 hosts from the sources, **0 net**: 48 link (almost all in Juggluco's help text, opened in the browser only if the patient taps them), 8 local, 2 name, 1 build, 1 schema; and 14 found only in the APK (`+apk`), **0 net**: 8 name, 2 link, 3 local, 1 schema. No maker or third-party cloud host is compiled into Sugar; the only server Sugar sends readings to is the DocInABox server pairing sets.

What ships is checked too. `docinabox/build/check-apk-hosts.sh` reads the built APK: `docinabox/build/apk-strings.py` reads every dex file's string table (each entry's ULEB128 length and MUTF-8 bytes: every string the code holds, of any length) and every native library's C strings (`lib/<abi>/*.so`, each ABI: the printable run before each 0 byte, 4 bytes or more, in the ELF data sections only, not machine code), each scanned as a quoted literal with the same `extract-hosts.pl` rules, plus any string that is a whole IPv4 address (`8.8.8.8`, with or without a port). That covers Gradle dependencies (AndroidX, Kotlin, Play services base), prebuilt libraries and files built into a library (Juggluco's web viewer page in `libg.so`). It uses the same baseline: a host not in it fails, and a line whose kind ends in `+apk` (found only in the APK) fails when its host is gone from the debug APK. The source check does not expect `+apk` hosts in the sources and `--shrink-baseline` keeps them. The release APK is minified, so R8 drops dependency code: there the check runs with `--new-only` (new hosts fail; `+apk` lines may be missing). `--report` lists every host with the strings that name it; CI prints it for the debug APK. Short hosts are seen (`t.co`, `x.io`, `8.8.8.8`; the self-test has each in a dex file and a library). An APK with no native libraries is still checked (its dex files) and the check says so; a dex file that cannot be read is an error, never a pass. Limits: a C string in a library that does not end with a 0 byte (not made by C or C++) is read only up to that point, and a bare IPv4 address is found only in the APK check (the source check finds addresses in URLs). Today the APK adds 14 `+apk` lines, none of them `net`: identifiers, a placeholder address, the any-address `0.0.0.0` and the emulator's host `10.0.2.2` (debug pairing only), links in compiler and Kotlin message text, and Play services' OAuth scope names, which Sugar never uses. `https\://` in `gradle-wrapper.properties` (the Gradle download) is not seen; it is build time only.
