package org.abdat.syncboard.assistant

import java.io.File
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.abdat.syncboard.app.PlatformServices

/** Android and iOS supply no board tools, so Home shows no Connect AI control (app-screens spec). */
class MobileHasNoConnectAiTest {

    @Test
    fun `mobile entry points pass no assistant`() {
        val entryPoints = listOf(
            File("../androidApp/src/main/kotlin/org/abdat/syncboard/MainActivity.kt"),
            File("src/iosMain/kotlin/org/abdat/syncboard/MainViewController.kt"),
        )
        entryPoints.forEach { file ->
            assertTrue(file.isFile, "Missing $file")
            val source = file.readText()
            assertTrue("PlatformServices(" in source, "$file no longer builds PlatformServices")
            assertTrue("assistant" !in source.lowercase(), "$file must not give mobile an assistant")
        }
    }

    @Test
    fun `the default platform services have no assistant`() {
        assertNull(PlatformServices.Fake.assistant)
    }
}
