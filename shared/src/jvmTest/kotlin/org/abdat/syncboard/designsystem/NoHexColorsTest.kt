package org.abdat.syncboard.designsystem

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Design-system rule: hex colors live only in `designsystem/theme`. Every other file uses tokens. */
class NoHexColorsTest {

    private val root = File("src/commonMain/kotlin")
    private val allowed = "org/abdat/syncboard/designsystem/theme/"
    private val hex = Regex("""Color\(\s*0x""")

    @Test
    fun `no hex colors outside the theme package`() {
        assertTrue(root.isDirectory, "run from the shared module: ${root.absolutePath}")
        val hits = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it to it.relativeTo(root).invariantSeparatorsPath }
            .filterNot { (_, path) -> path.startsWith(allowed) }
            .flatMap { (file, path) ->
                file.readLines().withIndex()
                    .filter { (_, line) -> hex.containsMatchIn(line) }
                    .map { (index, line) -> "$path:${index + 1}: ${line.trim()}" }
            }
            .toList()
        assertTrue(hits.isEmpty(), "Use SyncBoardTheme.colors tokens instead of hex colors:\n" + hits.joinToString("\n"))
    }
}
