package org.abdat.syncboard.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * There is no navigation bar on any layout (app-screens spec "Screen inventory"): no sidebar,
 * no tab row used as navigation, no overflow menu holding destinations and no floating action
 * button. Home is the only hub and every other route leaves with Back (see `NavigatorTest`).
 */
class NavigationChromeTest {

    private val root = File("src/commonMain/kotlin/org/abdat/syncboard")
    private val sources = root.walkTopDown().filter { it.extension == "kt" }.toList()

    private fun filesUsing(pattern: Regex) =
        sources.filter { pattern.containsMatchIn(it.readText()) }.map { it.relativeTo(root).invariantSeparatorsPath }.sorted()

    @Test
    fun `no navigation chrome is left in the code`() {
        val forbidden = listOf(
            Regex("""\bSidebar\("""),
            Regex("""\bNavItem\("""),
            Regex("""\bTopBarMenu\("""),
            Regex("""\bSbFab\b"""),
            Regex("""\bHomeTab\b"""),
            Regex("""\bFloatingActionButton\("""),
            Regex("""\bExtendedFloatingActionButton\("""),
            Regex("""\bNavigationBar\("""),
            Regex("""\bNavigationRail\("""),
            Regex("""\bModalNavigationDrawer\("""),
        )
        forbidden.forEach { pattern -> assertEquals(emptyList(), filesUsing(pattern), "found $pattern") }
    }

    @Test
    fun `segmented tabs are only in-screen filters`() {
        // The component itself, its gallery sample, LaTeX symbol categories, the AI client tabs and the
        // theme picker's Mode setting (add-theme-palettes D7), none of which move between screens.
        val allowed = listOf(
            "assistant/ui/ConnectAiPanel.kt",
            "designsystem/components/ComponentGallery.kt",
            "designsystem/components/Inputs.kt",
            "home/ui/ThemePicker.kt",
            "latex/ui/LatexEditor.kt",
        )
        val users = filesUsing(Regex("""\bSegmentedTabs\("""))
        assertTrue(allowed.containsAll(users), "SegmentedTabs used outside in-screen filters: ${users - allowed.toSet()}")
    }

    @Test
    fun `home screens have no tab nodes`() {
        val home = listOf("HomeScreen.kt", "BoardsScreen.kt", "JoinScreen.kt").map { File(root, "home/ui/$it").readText() }
        home.forEach { text ->
            assertTrue("Role.Tab" !in text, "a Home screen uses Role.Tab")
            assertTrue("More options" !in text, "a Home screen has an overflow menu")
        }
    }
}
