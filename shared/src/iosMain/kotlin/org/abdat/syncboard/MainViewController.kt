package org.abdat.syncboard

import androidx.compose.ui.window.ComposeUIViewController
import org.abdat.syncboard.app.DeepLinkInbox
import org.abdat.syncboard.app.PlatformServices
import org.abdat.syncboard.discovery.data.DnsSdMdnsPlatform
import org.abdat.syncboard.session.data.IosHostingKeepAlive
import org.abdat.syncboard.storage.DatabaseDriverFactory

/** mDNS and the keep-alive are Kotlin on iOS too (dns_sd and UIKit through cinterop), so Swift only hosts the view. */
fun MainViewController() = ComposeUIViewController {
    App(DatabaseDriverFactory(), PlatformServices(DnsSdMdnsPlatform(), IosHostingKeepAlive()))
}

/** Called from SwiftUI's `.onOpenURL` with a `syncboard://` link (join-link spec). */
fun handleDeepLink(url: String) = DeepLinkInbox.deliver(url)
