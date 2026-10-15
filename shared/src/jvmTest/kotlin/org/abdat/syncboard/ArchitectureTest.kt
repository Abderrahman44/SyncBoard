package org.abdat.syncboard

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Enforces the package-by-feature clean architecture of `:shared` (one module, no Gradle split).
 *
 * Every feature (a bounded context from `srs_docs/domain_design.md`) has the same layers:
 *
 *   ui ──▶ presentation ──▶ application ──▶ domain ◀── data
 *
 * Features may use each other's inner layers (the discovery domain uses the session domain),
 * never an outer one, and feature domains never depend on each other in a cycle. `kernel` is
 * the shared kernel, `designsystem` knows no feature, and only `app` (the composition root)
 * wires `data` adapters in. `storage` (the generated SQLDelight database) is infrastructure that
 * only `data` adapters and `app` may touch, and so is Ktor (`io.ktor`).
 */
class ArchitectureTest {

    private val root = File("src/commonMain/kotlin/org/abdat/syncboard")
    private val app = "org.abdat.syncboard"
    private val features = listOf("board", "session", "discovery", "home", "latex", "grapher", "assistant")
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
    fun `feature domains do not depend on each other cyclically`() {
        val cycle = findCycle(domainDependencies())
        if (cycle != null) fail("Feature domains form a cycle: ${cycle.joinToString(" → ")}")
    }

    @Test
    fun `cycle check catches a two-feature cycle`() {
        assertEquals(
            listOf("session", "discovery", "session"),
            findCycle(mapOf("session" to setOf("discovery"), "discovery" to setOf("session"))),
        )
        assertNull(findCycle(mapOf("session" to emptySet(), "discovery" to setOf("session"))))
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
    fun `storage knows no feature`() = assertPackage(
        dir = "storage",
        forbidden = features.map { "$app.$it." } + listOf("$app.app", "$app.designsystem"),
    )

    @Test
    fun `only data adapters and the composition root use storage`() {
        val dirs = listOf("kernel", "designsystem") + features.flatMap { f -> (layers - "data").map { "$f/$it" } }
        dirs.forEach { dir -> assertPackage(dir = dir, forbidden = listOf("$app.storage")) }
    }

    @Test
    fun `only data adapters and the composition root use Ktor`() {
        val dirs = listOf("kernel", "designsystem", "storage") + features.flatMap { f -> (layers - "data").map { "$f/$it" } }
        dirs.forEach { dir -> assertPackage(dir = dir, forbidden = listOf("io.ktor")) }
    }

    @Test
    fun `features contain only the known layers`()= features.forEach { feature ->
        val dir = File(root, feature)
        assertTrue(dir.isDirectory, "Missing feature folder $dir")
        val unknown = dir.listFiles().orEmpty().filter { it.isFile || it.name !in layers }
        assertTrue(unknown.isEmpty(), "Feature '$feature' has code outside its layers: ${unknown.map { it.name }}")
    }

    private fun assertPackage(dir: String, forbidden: List<String>, allowed: List<String> = emptyList()) {
        val violations = imports(dir).flatMap { (file, imports) ->
            imports
                .filter { import -> forbidden.any { import.startsWith(it) } && allowed.none { import.startsWith(it) } }
                .map { "${file.relativeTo(root)}: $it" }
        }
        if (violations.isNotEmpty()) fail("'$dir' breaks the dependency rule:\n" + violations.joinToString("\n"))
    }

    private fun imports(dir: String): List<Pair<File, List<String>>> =
        File(root, dir).walkTopDown().filter { it.isFile && it.extension == "kt" }.map { file ->
            file to file.readLines()
                .filter { it.startsWith("import ") }
                .map { it.removePrefix("import ").substringBefore(" as ").trim() }
        }.toList()

    /** Feature → the other features whose `domain` its own `domain` imports. */
    private fun domainDependencies(): Map<String, Set<String>> = features.associateWith { feature ->
        imports("$feature/domain").flatMap { it.second }
            .mapNotNull { import -> features.firstOrNull { it != feature && import.startsWith("$app.$it.domain.") } }
            .toSet()
    }

    /** Depth-first search; returns one cycle as a path that starts and ends on the same node. */
    private fun findCycle(graph: Map<String, Set<String>>): List<String>? {
        val done = mutableSetOf<String>()
        val path = mutableListOf<String>()
        fun visit(node: String): List<String>? {
            if (node in path) return path.drop(path.indexOf(node)) + node
            if (!done.add(node)) return null
            path += node
            graph[node].orEmpty().forEach { next -> visit(next)?.let { return it } }
            path.removeAt(path.lastIndex)
            return null
        }
        return graph.keys.firstNotNullOfOrNull(::visit)
    }
}
