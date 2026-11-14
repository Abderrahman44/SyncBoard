package org.abdat.syncboard.settings.domain

/** A link in the About section: what it opens, and what is copied if nothing can open it. */
data class AboutLink(val label: String, val uri: String, val copyText: String)

/**
 * The fixed text of Settings › About (settings-screen spec "About section", design D9). Every
 * platform reads it from here, so changing a line changes it everywhere.
 */
object AppInfo {
    const val APP_NAME = "SyncBoard"
    const val TAGLINE = "Real-time whiteboard for classrooms on the same Wi-Fi."
    const val MADE_FOR = "Made for the Kotlin Multiplatform Contest"

    const val DEVELOPER_NAME = "Abderrahmane Abdat"
    const val DEVELOPER_INITIALS = "AA"
    const val DEGREE = "4th year, Computer Systems Engineering"
    const val SCHOOL = "Higher School of Computer Science, Sidi Bel Abbès"
    const val COUNTRY = "Algeria"

    private const val EMAIL = "a.abdat@esi-sba.dz"
    private const val GITHUB = "https://github.com/Abderrahman44"
    private const val LINKEDIN = "https://www.linkedin.com/in/abderrahmane-abdat-3b2374284/"

    val Email = AboutLink("Email", "mailto:$EMAIL", EMAIL)
    val GitHub = AboutLink("GitHub", GITHUB, GITHUB)
    val LinkedIn = AboutLink("LinkedIn", LINKEDIN, LINKEDIN)

    val links: List<AboutLink> = listOf(Email, GitHub, LinkedIn)

    /** Label and value rows under the developer's name. */
    val details: List<Pair<String, String>> = listOf(
        "Degree" to DEGREE,
        "School" to SCHOOL,
        "Country" to COUNTRY,
    )
}
