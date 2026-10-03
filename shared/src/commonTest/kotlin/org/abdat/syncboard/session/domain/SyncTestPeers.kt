package org.abdat.syncboard.session.domain

import org.abdat.syncboard.kernel.PeerId

/** Peers shared by the session domain and adapter tests. */
object SyncTestPeers {
    fun name(raw: String): DisplayName = DisplayName.parse(raw).getOrThrow()

    fun host(id: String = "host"): Peer = Peer(PeerId(id), name("Host"), SessionRole.Host, canDraw = true, presenceSlot = 0)

    fun student(id: String, canDraw: Boolean = true, slot: Int = 1): Peer =
        Peer(PeerId(id), name("Student $id"), SessionRole.Student, canDraw, slot)
}
