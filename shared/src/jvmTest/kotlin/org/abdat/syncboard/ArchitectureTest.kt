package org.abdat.syncboard

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Enforces the package-by-feature clean architecture of `:shared` (one module, no Gradle split).
 *
 * Every feature (a bounded context from `srs_docs/domain_design.md`) has the same layers:
 *
 *   ui ──▶ presentation ──▶ application ──▶ domain ◀── data
 *
 * Features may use each other's inner layers (the session domain uses the discovery domain),
 * never an outer one. `kernel` is the shared kernel, `designsystem` knows no feature, and only
 * `app` (the composition root) wires `data` adapters in.
 */
class ArchitectureTest {

    private val root = File("src/commonMain/kotlin/org/abdat/syncboard")
    private val app = "org.abdat.syncboard"
    private val features = listOf("board", "session", "discovery", "home", "latex", "grapher")
    private val layers = listOf("domain", "application", "data", "presentation", "ui")

    private fun anyFeature(vararg layer: String) = features.flatMap { f -> layer.map { "$app.$f.$it" } }

    @Test
    fun `kernel depends on the Kotlin standard library only`() = assertPackage(
        dir = "kernel",
        forbidden = listOf("$app.", "kotlinx.", "androidx.", "org.jetbrains.compose"),
        allowed = listOf("$app.kernel"),
    )

    @Test
    fun `domain layers are pure`() = features.forEach { feature ->
        assertPackage(
            dir = "$feature/domain",
            forbidden = anyFeature("application", "data", "presentation", "ui") +
                listOf("$app.app", "$app.designsystem", "androidx.", "org.jetbrains.compose", "kotlinx.coroutines", "kotlinx.serialization"),
        )
    }

    @Test
    fun `application layers depend only on domains and ports`() = features.forEach { feature ->
        assertPackage(
            dir = "$feature/application",
            forbidden = anyFeature("data", "presentation", "ui") +
                listOf("$app.app", "$app.designsystem", "androidx.", "org.jetbrains.compose"),
        )
    }

    @Test
    fun `data layers are adapters that never reach presentation`() = features.forEach { feature ->
        assertPackage(
            dir = "$feature/data",
            forbidden = anyFeature("presentation", "ui") +
                listOf("$app.app", "$app.designsystem", "androidx.compose", "org.jetbrains.compose"),
        )
    }

    @Test
    fun `presentation layers know no UI toolkit and no adapters`() = features.forEach { feature ->
        assertPackage(
            dir = "$feature/presentation",
            forbidden = anyFeature("data", "ui") +
                listOf("$app.app.di", "$app.designsystem", "androidx.compose", "org.jetbrains.compose"),
        )
    }

    @Test
    fun `ui layers never reach adapters or the composition root`() = features.forEach { feature ->
        assertPackage(dir = "$feature/ui", forbidden = anyFeature("data") + "$app.app.di")
    }

    @Test
    fun `design system knows no feature`() = assertPackage(
        dir = "designsystem",
        forbidden = features.map { "$app.$it." } + "$app.app",
    )

    @Test
    fun `features contain only the known layers`() = features.forEach { feature ->
        val dir = File(root, feature)
        assertTrue(dir.isDirectory, "Missing feature folder $dir")
        val unknown = dir.listFiles().orEmpty().filter { it.isFile || it.name !in layers }
        assertTrue(unknown.isEmpty(), "Feature '$feature' has code outside its layers: ${unknown.map { it.name }}")
    }

    private fun assertPackage(dir: String, forbidden: List<String>, allowed: List<String> = emptyList()) {
        val files = File(root, dir).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val violations = files.flatMap { file ->
            file.readLines()
                .filter { it.startsWith("import ") }
                .map { it.removePrefix("import ").substringBefore(" as ").trim() }
                .filter { import -> forbidden.any { import.startsWith(it) } && allowed.none { import.startsWith(it) } }
                .map { "${file.relativeTo(root)}: $it" }
        }
        if (violations.isNotEmpty()) fail("'$dir' breaks the dependency rule:\n" + violations.joinToString("\n"))
    }
}
