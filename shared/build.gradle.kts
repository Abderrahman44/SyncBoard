import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.sqldelight)
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    jvm()

    android {
        namespace = "org.abdat.syncboard.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    sourceSets {
        androidMain.dependencies {
            // Runtime permission requests (home/ui LocalNetworkAccess).
            implementation(libs.androidx.activity.compose)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.compose.uiTooling)
            implementation(libs.sqldelight.androidDriver)
            implementation(libs.ktor.clientCio)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.nativeDriver)
            implementation(libs.ktor.clientDarwin)
        }
        jvmMain.dependencies {
            implementation(libs.sqldelight.sqliteDriver)
            implementation(libs.ktor.clientCio)
            // mDNS on desktop (discovery/data, design D2).
            implementation(libs.jmdns)
            // MP3 decoding for javax.sound, which plays only WAV by itself (media-items: sound playback).
            implementation(libs.mp3spi)
            // Local MCP endpoint for AI agents (assistant/mcp, mcp-server spec).
            implementation(libs.mcp.server)
            // Our own stateless /mcp endpoint installs McpJson negotiation itself; same versions the SDK uses at runtime.
            implementation(libs.ktor.serverContentNegotiation)
            implementation(libs.ktor.serializationKotlinxJson)
        }
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.androidx.navigationevent.compose)
            implementation(libs.kotlinx.coroutinesCore)
            implementation(libs.kotlinx.collectionsImmutable)
            implementation(libs.kotlinx.serializationJson)
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
            implementation(libs.filekit.dialogsCompose)
            // LAN transport (session/data/ktor): the host's server and the client, engines per platform above.
            implementation(libs.ktor.serverCio)
            implementation(libs.ktor.serverWebsockets)
            implementation(libs.ktor.clientCore)
            implementation(libs.ktor.clientWebsockets)
            // QR code of the join link (join-link spec, design D8).
            implementation(libs.qrose)
            // SHA-256 of images and sounds, their content address (board-assets spec).
            implementation(libs.kotlincrypto.sha2)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutinesTest)
        }
        // Android host tests run on the JVM, so they use the JDBC driver like jvmTest.
        getByName("androidHostTest").dependencies {
            implementation(libs.sqldelight.sqliteDriver)
        }
        jvmTest.dependencies {
            // Offscreen rendering (ImageComposeScene) for the screenshot test, and a Main dispatcher for ViewModels.
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
        }
    }
}

sqldelight {
    databases {
        create("SyncBoardDatabase") {
            packageName.set("org.abdat.syncboard.storage")
            // Committed snapshots (1.db, 2.db, …); verifySqlDelightMigration checks every .sqm against them.
            schemaOutputDirectory.set(layout.projectDirectory.dir("src/commonMain/sqldelight/databases"))
            verifyMigrations.set(true)
        }
    }
}

composeCompiler {
    // Domain types are immutable and owned by us; declaring them stable keeps UI state skippable
    // without Compose annotations leaking into the domain layer.
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
    // ./gradlew :shared:compileKotlinJvm -PcomposeReports=true → build/compose_compiler
    if (providers.gradleProperty("composeReports").orNull == "true") {
        reportsDestination = layout.buildDirectory.dir("compose_compiler")
        metricsDestination = layout.buildDirectory.dir("compose_compiler")
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
}

// The framed sync suites put whole frames through the real codec, including a ten-million-point
// stroke (about 150 MB of JSON) that the host must refuse by size; the 512 MB default is too small.
tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
}