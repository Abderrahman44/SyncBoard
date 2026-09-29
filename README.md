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

The shared module follows clean architecture, with one package per layer and dependencies pointing inward.
`ArchitectureTest` (jvmTest) fails the build if a layer imports one it shouldn't.

```
ui ──▶ presentation ──▶ domain ◀── data        (di wires data into presentation)
```

| Package | What lives there |
|---|---|
| `domain` | Models, repository ports, use cases, undo history, math parser and LaTeX validator. Pure Kotlin. |
| `data` | Adapters for the ports. Today they are in-memory fakes; Room, Ktor and mDNS come later. |
| `presentation` | ViewModels with `UiState`/`Action` contracts and the type-safe `Navigator`. No Compose. |
| `ui` | Design system (`theme`, `adaptive`, `icons`, `components`) and the Home and Board screens. |
| `di` | `AppContainer`, the manual composition root. |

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

### Running tests

Use the run button in your IDE's editor gutter, or run tests using Gradle tasks:

- Android tests: `./gradlew :shared:testAndroidHostTest`
- Desktop tests: `./gradlew :shared:jvmTest`
- iOS tests: `./gradlew :shared:iosSimulatorArm64Test`

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html)…