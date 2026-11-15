# Releasing SyncBoard

Builds are for direct installation (no store publishing). The version lives in one place:
`syncboard.version` in `gradle.properties` (numeric `x.y.z`). Bump `versionCode` in
`androidApp/build.gradle.kts` for every release.

## Release with a tag (recommended)

```bash
git tag v1.0.0 && git push origin v1.0.0
```

The Android, Windows, DEB and RPM workflows run and attach their installers to the GitHub Release
of the tag. Each workflow can also be started manually (Actions -> Run workflow); the file is then
a 7-day workflow artifact.

## Android signing

1. Create a keystore once (keep it OUTSIDE the repo and back it up; if lost, installed apps can't be updated):

   ```bash
   keytool -genkeypair -v -keystore ~/syncboard-release.jks -alias syncboard \
     -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Local builds: fill `keystore.properties` (git-ignored) at the repo root:

   ```properties
   storeFile=/home/you/syncboard-release.jks
   storePassword=...
   keyAlias=syncboard
   keyPassword=...
   ```
3. CI: add GitHub repository secrets `SIGNING_KEYSTORE_BASE64` (`base64 -w0 ~/syncboard-release.jks`),
   `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`.

Without a keystore the release APK is simply unsigned (not installable); debug builds are unaffected.

## Local build commands

| Platform | Command | Output |
|---|---|---|
| Android | `./gradlew :androidApp:assembleRelease` | `androidApp/build/outputs/apk/release/` |
| Windows (on Windows) | `./gradlew :desktopApp:packageMsi` | `desktopApp/build/compose/binaries/main/msi/` |
| Ubuntu (on Ubuntu) | `./gradlew :desktopApp:packageDeb` | `.../main/deb/` |
| Fedora (on Fedora, needs `rpm-build`) | `./gradlew :desktopApp:packageRpm` | `.../main/rpm/` |

Desktop installers cannot be cross-built; each is made on its own OS (CI does this for you).

## Installing

- **Android:** `adb install SyncBoard-android.apk`, or open the APK on the phone and allow
  "Install unknown apps" for the app you used to open it.
- **Windows:** run the `.msi`. It is unsigned, so SmartScreen warns: "More info" -> "Run anyway".
- **Ubuntu:** `sudo apt install ./syncboard_*.deb`
- **Fedora:** `sudo dnf install ./syncboard-*.rpm`
- **iOS:** CI only builds a simulator app. Installing on a real iPhone needs Apple signing: a free
  Apple ID gives builds that expire after 7 days on your own devices; a paid developer account
  allows Ad Hoc builds for up to 100 registered devices.
