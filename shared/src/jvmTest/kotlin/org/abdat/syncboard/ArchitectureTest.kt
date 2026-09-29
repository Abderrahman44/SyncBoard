package org.abdat.syncboard

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Enforces the clean-architecture dependency rule on the shared sources (dependencies point inward):
 *
 *   ui  →  presentation  →  domain  ←  data
 *   di wires data into presentation; only ui/navigation may see di.
 */
class ArchitectureTest {

    private val root = File("src/commonMain/kotlin/org/abdat/syncboard")
    private val app = "org.abdat.syncboard"

    @Test
    fun `domain depends only on Kotlin and coroutines`() = assertLayer(
        layer = "domain",
        forbidden = listOf("$app.data", "$app.presentation", "$app.ui", "$app.di", "androidx.", "org.jetbrains.compose"),
    )

    @Test
    fun `data depends only on domain`() = assertLayer(
        layer = "data",
        forbidden = listOf("$app.presentation", "$app.ui", "$app.di", "androidx.", "org.jetbrains.compose"),
    )

    @Test
    fun `presentation knows nothing about UI toolkits or data adapters`() = assertLayer(
        layer = "presentation",
        forbidden = listOf("$app.ui", "$app.data", "$app.di", "androidx.compose", "org.jetbrains.compose"),
    )

    @Test
    fun `ui never reaches the data layer and only navigation sees di`() {
        assertLayer("ui", forbidden = listOf("$app.data"))
        assertLayer("ui", forbidden = listOf("$app.di"), except = "ui/navigation")
    }

    @Test
    fun `every layer has sources`() {
        listOf("domain", "data", "presentation", "ui", "di").forEach { layer ->
            assertTrue(kotlinFiles(layer).isNotEmpty(), "Layer '$layer' has no sources under $root")
        }
    }

    private fun assertLayer(layer: String, forbidden: List<String>, except: String? = null) {
        val violations = kotlinFiles(layer)
            .filterNot { except != null && it.relativeTo(root).invariantSeparatorsPath.startsWith(except) }
            .flatMap { file ->
                file.readLines()
                    .filter { it.startsWith("import ") }
                    .map { it.removePrefix("import ").trim() }
                    .filter { import -> forbidden.any { import.startsWith(it) } }
                    .map { "${file.relativeTo(root)}: $it" }
            }
        if (violations.isNotEmpty()) fail("Layer '$layer' breaks the dependency rule:\n" + violations.joinToString("\n"))
    }

    private fun kotlinFiles(layer: String): List<File> =
        File(root, layer).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
}
