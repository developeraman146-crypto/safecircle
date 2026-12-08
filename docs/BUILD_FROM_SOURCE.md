# Building SafeCircle from source

Goal: you should be able to produce the same APK we produce, from code you can read, with no
secrets and no hidden steps.

---

## 1. Requirements

| Tool | Version | Notes |
|---|---|---|
| JDK | **17 or newer** | AGP 8.7 needs 17+. Check with `java -version`. |
| Android SDK | platform **35**, build-tools **35.0.0** | `sdkmanager "platforms;android-35" "build-tools;35.0.0"` |
| Gradle | **wrapper handles it** (8.11.1) | Do not install Gradle; use `./gradlew`. |
| Disk | ~2 GB for the SDK, ~300 MB for the build cache | |
| OS | Linux, macOS, Windows | Verified on Linux; nothing platform-specific. |

Gradle, AGP, Kotlin and every dependency are pinned in `gradle/libs.versions.toml` and
`gradle/wrapper/gradle-wrapper.properties`. There are **no dynamic versions** (`+`), no SNAPSHOTs,
and no dependency that only resolves on a particular machine.

---

## 2. Configure the SDK location

Either export it:

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
```

or let Android Studio create `local.properties` for you, or write it by hand:

```properties
# local.properties (never commit this file — it is gitignored)
sdk.dir=/home/you/Android/Sdk
```

---

## 3. Build a debug APK (fastest path)

```bash
./gradlew assembleDebug
# output: app/build/outputs/apk/debug/app-debug.apk
```

Install it:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug build has `applicationId com.safecircle.debug`, so it can live next to a release install.

---

## 4. Build a release APK

The repository **ships no keystore**, because a keystore in a public repo is a compromised
keystore. Create your own:

```bash
keytool -genkeypair -v -keystore safecircle-own.jks -alias own \
  -keyalg RSA -keysize 4096 -validity 10000
```

Then either use Gradle's injected signing:

```bash
./gradlew assembleRelease \
  -Pandroid.injected.signing.store.file="$PWD/safecircle-own.jks" \
  -Pandroid.injected.signing.store.password="$STORE_PASS" \
  -Pandroid.injected.signing.key.alias=own \
  -Pandroid.injected.signing.key.password="$KEY_PASS"
```

…or add a `signingConfigs` block to `app/build.gradle.kts` reading from environment variables.
**Never** hard-code passwords; **never** commit `.jks` files (they are gitignored).

Output: `app/build/outputs/apk/release/app-release.apk`.

Note: minification is intentionally **off** in release, so anyone can diff the shipped bytecode
against a local build and confirm the privacy claims without de-obfuscation.

---

## 5. Reproducibility

### What is pinned

- Gradle 8.11.1 via wrapper (`distributionSha256Sum` can be added by a maintainer; the wrapper jar
  is committed for offline bootstrap).
- AGP 8.7.3, Kotlin 2.0.21, coroutines 1.8.1, AndroidX core 1.13.1, appcompat 1.7.0, Material
  1.12.0, ZXing 3.5.3.
- `compileSdk 35`, `targetSdk 35`, `minSdk 26`, `jvmTarget 17`.

### What is not yet byte-for-byte reproducible

APK signing timestamps and the resource archive's ordering can differ between machines. A
**content** comparison is reliable:

```bash
# Build twice, unpack, compare the dex and the manifest
./gradlew clean assembleRelease && cp app/build/outputs/apk/release/app-release.apk /tmp/a.apk
./gradlew clean assembleRelease && cp app/build/outputs/apk/release/app-release.apk /tmp/b.apk
mkdir -p /tmp/a /tmp/b
unzip -q /tmp/a.apk -d /tmp/a && unzip -q /tmp/b.apk -d /tmp/b
diff <(cd /tmp/a && find . -name '*.dex' -o -name 'AndroidManifest.xml' | sort | xargs sha256sum) \
     <(cd /tmp/b && find . -name '*.dex' -o -name 'AndroidManifest.xml' | sort | xargs sha256sum)
```

Making the whole APK bit-reproducible needs `--no-version-vectors`, fixed zip timestamps, and a
pinned JDK. That is a welcome contribution — see CONTRIBUTING.md.

### Verifying a release matches the source

```bash
# 1. Check out the tag
git checkout v5.0.0
# 2. Build from source (debug is enough for a bytecode comparison)
./gradlew assembleDebug
# 3. Compare the permission list and the dex method signatures with the published APK
aapt2 dump permissions app/build/outputs/apk/debug/app-debug.apk
```

The README publishes the SHA-256 of each release APK. A mismatch is a security report, not a bug
report — see SECURITY.md.

---

## 6. What the build does *not* need

- **No network beyond `maven.google.com` and `repo.maven.apache.org`.** If your CI blocks those,
  pre-populate a Gradle cache.
- **No Google Play Services, no Firebase, no API keys.** There is nothing to configure.
- **No model download.** The AI coach's optional model is never fetched at build time
  ([docs/AI_COACH.md](AI_COACH.md)).
- **No `google-services.json`.** This project has no Google services.

---

## 7. Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `SDK location not found` | no `local.properties` and no `ANDROID_HOME` | set one of them |
| `Unsupported class file major version` | JDK too old | use JDK 17+ |
| `Failed to install … INSTALL_FAILED_UPDATE_INCOMPATIBLE` | signature mismatch with an existing install | uninstall the other copy, or use the debug applicationId |
| Build is very slow the first time | Gradle downloads the toolchain | it caches under `~/.gradle` |
| `Duplicate class com.google.zxing…` | two ZXing dependencies added | only `com.google.zxing:core` is used |
| Lint complains about `setTextI18n` | inline strings in Kotlin | move them to `strings.xml` (rule 9 in CONTRIBUTING) |
| Emulator can't install the release APK | `arm64` vs `x86_64` ABI | debug build targets emulator ABIs by default |

---

## 8. CI

`.github/workflows/android.yml` runs on every push and PR:

1. `./gradlew test` — the 48 JVM unit tests;
2. `./gradlew assembleDebug` — a full compile;
3. uploads the debug APK as a workflow artifact.

There is no signing step in CI and no secret in the workflow file. A release is cut by a
maintainer locally, with their own keystore, and the APK checksum is published in the release
notes.
