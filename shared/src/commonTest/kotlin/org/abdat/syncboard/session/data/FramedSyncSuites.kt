package org.abdat.syncboard.session.data

/*
 * The sync suites again, through FramedSyncHostTransport and FramedSyncClientTransport over the
 * frame network (task 4.3, design D11). Every message crosses the real codec, gate and mapper,
 * so a lossy or asymmetric wire mapping shows up as divergence.
 */

class FramedConvergenceSimulationTest : ConvergenceSimulationTest() {
    override val framed = true
}

class FramedBoardSyncTest : BoardSyncTest() {
    override val framed = true
}

class FramedSyncRecoveryTest : SyncRecoveryTest() {
    override val framed = true
}

class FramedLiveRelayTest : LiveRelayTest() {
    override val framed = true
}
