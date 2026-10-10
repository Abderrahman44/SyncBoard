This is a Kotlin Multiplatform project targeting Android, iOS, Desktop (JVM).

* [/iosApp](./iosApp/iosApp) contains an iOS application. Even if you’re sharing your UI with Compose Multiplatform,
  you need this entry point for your iOS app. This is also where you should add SwiftUI code for your project.

* [/shared](./shared/src) is for code that will be shared across your Compose Multiplatform applications.
  It contains several subfolders:
    - [commonMain](./shared/src/commonMain/kotlin) is for code that’s common for all targets.
    - Other folders are for Kotlin code that will be compiled for only the platform indicated in the folder name.
      For example, if you want to use Apple’s CoreCrypto for the iOS part of your Kotlin app,
      the [iosMain](./shared/src/iosMain/kotlin) folder would be the right place for such calls.
      Similarly, if you want to edit the Desktop (JVM) specific part, the [jvmMain](./shared/src/jvmMain/kotlin)
      folder is the appropriate location.

### Architecture

The shared module follows clean architecture, **package by feature**. It stays one Gradle module
(ADR-10 in `../srs_docs/system_design.md`). Each feature is a bounded context with its own layers:

```
shared/src/commonMain/kotlin/org/abdat/syncboard/
├── kernel/        ids, geometry, InkColor, SyncBoardError base
├── board/         domain · application · data · presentation · ui
├── session/       domain · application · data
├── discovery/     domain · application · data
├── latex/         domain · application · presentation · ui
├── grapher/       domain · application · presentation · ui
├── home/          presentation · ui
├── designsystem/  theme · adaptive · icons · components
└── app/           AppGraph (manual DI), navigation, AppRoot
```

Dependencies point inward: `ui → presentation → application → domain ← data`. `ArchitectureTest`
(jvmTest) scans imports and fails the build if a layer or feature breaks the rule.

Design mockups live in `../design/screens/index.html`. Decisions are in
`../openspec/changes/add-adaptive-design-system/design.md`.

- Render every screen to PNG (light/dark × phone/desktop): `./gradlew :shared:jvmTest --tests "*ScreenshotTest"`
  writes them to `shared/build/screenshots/`.
- Compose compiler stability reports: `./gradlew :shared:compileKotlinJvm -PcomposeReports=true`.

### Running the apps

Use the run configurations provided by the run widget in your IDE's toolbar. You can also use these commands and
options:

- Android app: `./gradlew :androidApp:assembleDebug`
- Desktop app:
    - Hot reload: `./gradlew :desktopApp:hotRun --auto`
    - Standard run: `./gradlew :desktopApp:run`
- iOS app: open the [/iosApp](./iosApp) directory in Xcode and run it from there.

### iOS build (CI)

No Mac needed: GitHub Actions builds the iOS simulator app on demand.

- Start it from **Actions → iOS build → Run workflow** and pick a branch. "Re-run" on an old run rebuilds that
  run's commit, not the latest one.
- A green run has a `SyncBoard-ios-simulator` artifact (kept 7 days): a zip of `SyncBoard.app` for the arm64 iOS
  Simulator, unsigned. Upload it to Appetize or install it with `xcrun simctl install` on a Mac.
- The repo is private, so macOS minutes count 10× against the 2,000 free Actions minutes a month (about 200 real
  minutes). The workflow only runs when started by hand.

### Running tests

Use the run button in your IDE's editor gutter, or run tests using Gradle tasks:

- Android tests: `./gradlew :shared:testAndroidHostTest`
- Desktop tests: `./gradlew :shared:jvmTest`
- iOS tests: `./gradlew :shared:iosSimulatorArm64Test`

### Third-party audio code

The desktop app plays MP3 clips through `mp3spi`, `jlayer` and `tritonus-share` (JavaZOOM and
Tritonus, LGPL), used unmodified as library dependencies. Android and iOS use their own players.

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)…