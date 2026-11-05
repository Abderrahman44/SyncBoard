package org.abdat.syncboard.home.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.discovery.domain.DiscoveryBlock
import org.abdat.syncboard.discovery.domain.NearbySession
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionName

/** The live card's mood order (redesign-home-blocks D1) and the first-launch rule (D9). */
class LiveCardTest {

    private val device = LocalDevice(DisplayName.parse("Tablet").getOrThrow(), HostAddress("192.168.1.24", 8080), "ESI-Classroom")

    private fun session(
        name: String,
        people: Int,
        reachable: Boolean = true,
        compatibility: NearbySession.Compatibility = NearbySession.Compatibility.Compatible,
        pin: Boolean = false,
    ) = NearbySessionUi(
        session = Session(
            id = SessionId(name),
            name = SessionName.parse(name).getOrThrow(),
            hostName = DisplayName.parse("Ms. Haddad").getOrThrow(),
            participantCount = people,
            address = HostAddress("192.168.1.30", 8080),
            boardId = BoardId("b-$name"),
        ),
        status = JoinStatus.Idle,
        reachable = reachable,
        compatibility = compatibility,
        requiresPin = pin,
    )

    private fun state(
        vararg sessions: NearbySessionUi,
        nearbyEnabled: Boolean = true,
        blocked: DiscoveryBlock? = null,
        foundNothing: Boolean = false,
    ) = HomeUiState(
        device = device,
        nearbyEnabled = nearbyEnabled,
        discoveryBlocked = blocked,
        scanFoundNothing = foundNothing,
        sessions = sessions.toList().toImmutableList(),
    )

    @Test
    fun `a block wins over everything`() =
        assertEquals(LiveCardMood.Blocked(DiscoveryBlock.PermissionDenied), liveCardOf(state(session("Physics 2B", 23), blocked = DiscoveryBlock.PermissionDenied)))

    @Test
    fun `nearby off asks to find the class`() = assertEquals(LiveCardMood.FindClass, liveCardOf(state(nearbyEnabled = false)))

    @Test
    fun `the busiest session wins and the rest are counted`() {
        val live = assertIs<LiveCardMood.Live>(liveCardOf(state(session("Chem 1A", 4), session("Physics 2B", 23))))
        assertEquals("Physics 2B", live.session.session.name.value)
        assertEquals(1, live.more)
    }

    @Test
    fun `ties are broken by name`() {
        val live = assertIs<LiveCardMood.Live>(liveCardOf(state(session("Maths", 5), session("Biology", 5))))
        assertEquals("Biology", live.session.session.name.value)
    }

    @Test
    fun `a locked session can be on the card`() {
        val live = assertIs<LiveCardMood.Live>(liveCardOf(state(session("Physics 2B", 23, pin = true))))
        assertTrue(live.session.requiresPin)
    }

    @Test
    fun `incompatible and silent sessions are never live`() {
        val mood = liveCardOf(
            state(
                session("Old", 30, compatibility = NearbySession.Compatibility.NeedsNewerApp),
                session("Gone", 12, reachable = false),
            ),
        )
        assertEquals(LiveCardMood.Looking, mood)
    }

    @Test
    fun `scanning without a result is looking`() = assertEquals(LiveCardMood.Looking, liveCardOf(state()))

    @Test
    fun `a scan that found nothing is quiet`() = assertEquals(LiveCardMood.Quiet, liveCardOf(state(foundNothing = true)))

    @Test
    fun `first launch needs no boards and nearby never on`() {
        val board = BoardSummary(BoardId("b"), BoardTitle.parse("Notes").getOrThrow(), 0L, isLive = false, preview = emptyList())
        assertTrue(state(nearbyEnabled = false).isFirstLaunch)
        assertFalse(state(nearbyEnabled = true).isFirstLaunch)
        assertFalse(state(nearbyEnabled = false).copy(boards = persistentListOf(board)).isFirstLaunch)
    }
}
