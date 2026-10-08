package org.abdat.syncboard.session.data

import kotlinx.coroutines.flow.StateFlow
import org.abdat.syncboard.session.application.HostingKeepAlive
import org.abdat.syncboard.session.domain.SessionName

/** Records what the session asked of the keep-alive, and lets tests press "End session". */
class RecordingKeepAlive : HostingKeepAlive {
    var sessionName: SessionName? = null
        private set
    var participants: StateFlow<Int>? = null
        private set
    private var onEnd: (() -> Unit)? = null
    val running: Boolean get() = onEnd != null
    var starts = 0
        private set

    override fun start(sessionName: SessionName, participants: StateFlow<Int>, onEndRequested: () -> Unit) {
        this.sessionName = sessionName
        this.participants = participants
        onEnd = onEndRequested
        starts++
    }

    override fun stop() {
        onEnd = null
    }

    /** The notification's "End session". */
    fun pressEnd() = onEnd?.invoke()
}
