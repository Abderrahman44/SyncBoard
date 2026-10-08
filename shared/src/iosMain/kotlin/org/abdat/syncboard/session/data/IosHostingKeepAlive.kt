package org.abdat.syncboard.session.data

import kotlinx.coroutines.flow.StateFlow
import org.abdat.syncboard.session.application.HostingKeepAlive
import org.abdat.syncboard.session.domain.SessionName
import platform.UIKit.UIApplication
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * iOS can host only in the foreground (SRS §4.3), so keeping a host alive means not letting
 * auto-lock send the app to the background (design D10). UIKit is main-thread only.
 */
class IosHostingKeepAlive : HostingKeepAlive {

    override fun start(sessionName: SessionName, participants: StateFlow<Int>, onEndRequested: () -> Unit) =
        setIdleTimerDisabled(true)

    override fun stop() = setIdleTimerDisabled(false)

    private fun setIdleTimerDisabled(disabled: Boolean) = dispatch_async(dispatch_get_main_queue()) {
        UIApplication.sharedApplication.idleTimerDisabled = disabled
    }
}
