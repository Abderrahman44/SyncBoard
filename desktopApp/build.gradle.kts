import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)
    // painterResource for the window icon (SbIcons.AppTile, app-branding spec).
    implementation(libs.compose.components.resources)

    implementation(libs.compose.uiToolingPreview)
}

compose.desktop {
    application {
        mainClass = "org.abdat.syncboard.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "org.abdat.syncboard"
            packageVersion = providers.gradleProperty("syncboard.version").get()

            // C2 app icon, exported by branding/export.py (app-branding spec).
            windows.iconFile.set(project.file("icons/syncboard.ico"))
            linux.iconFile.set(project.file("icons/syncboard.png"))
            macOS.iconFile.set(project.file("icons/syncboard.icns"))

            // resources/common/ ships in the package; the JVM shows splash.png before any Kotlin
            // runs and closes it when the first window appears (packaged builds only).
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))

            // Extra JDK modules required by SQLDelight/sqlite-jdbc, FileKit D-Bus, Ktor, and coroutines;
            // Compose's default jlink image omits them, causing NoClassDefFoundError on packaged launch.
            modules(
                "java.instrument",
                "java.management",
                "java.sql",
                "jdk.net",
                "jdk.security.auth",
                "jdk.unsupported",
            )
        }
        jvmArgs += listOf("-splash:\$APPDIR/resources/splash.png")
    }
}