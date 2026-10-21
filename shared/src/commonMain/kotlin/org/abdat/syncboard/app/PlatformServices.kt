package org.abdat.syncboard.app

import org.abdat.syncboard.assistant.application.AssistantPlatform
import org.abdat.syncboard.discovery.application.MdnsPlatform
import org.abdat.syncboard.discovery.application.SilentMdnsPlatform
import org.abdat.syncboard.session.application.HostingKeepAlive

/**
 * The platform services each app entry point supplies (design D11): `MainActivity`, the desktop
 * `main` and iOS `MainViewController`. Everything else is built in common code by `AppGraph`.
 */
class PlatformServices(
    val mdns: MdnsPlatform,
    val keepAlive: HostingKeepAlive,
    /** Board tools for local AI agents; desktop only (mcp-server spec). */
    val assistant: AssistantPlatform? = null,
) {
    companion object {
        /** For previews and tests: discovery finds nothing and hosting needs no keep-alive. */
        val Fake = PlatformServices(SilentMdnsPlatform, HostingKeepAlive.None)
    }
}
