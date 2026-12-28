# Building MidoNav

## Requirements

- JDK 17
- Android SDK Platform 35 and Build-Tools 35.0.0
- Gradle 8.9 (via the included wrapper — no manual install needed)

## Local build

```bash
git clone <your-fork-url> midonav
cd midonav
chmod +x gradlew
./gradlew test assembleDebug assembleRelease
```

Outputs:

- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release-unsigned.apk` (see signing below)

## GitHub Actions (automatic APK build)

`.github/workflows/build.yml` runs on every push, on pull requests, and
manually via **Actions → Build MidoNav APK → Run workflow**
(`workflow_dispatch`). It installs JDK 17 and Android SDK 35, runs the JVM
unit tests (`./gradlew test`), then builds debug and release APKs and
uploads them (plus test reports) as workflow artifacts.

## Signing

The release build type falls back to the debug key when no
`keystore.properties` exists, so CI artifacts stay installable for testing.
For a real release create `keystore.properties` in the project root (never
commit it — it is git-ignored):

```properties
storeFile=/path/to/release.keystore
storePassword=***
keyAlias=midonav
keyPassword=***
```

Then `./gradlew assembleRelease` produces a properly signed APK.
Keep the keystore and passwords out of the repository; use GitHub Actions
secrets to recreate the file in CI if you sign there.

## Updating the app version

`gradle/libs.versions.toml` (`appVersion`), `app/build.gradle.kts`
(`versionName`/`versionCode`) and `gradle.properties`. The in-app update
checker compares the installed `versionName` against the GitHub release tag.
