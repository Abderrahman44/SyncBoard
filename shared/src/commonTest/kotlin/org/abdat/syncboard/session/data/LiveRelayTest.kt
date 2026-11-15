package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.TaggedLiveEvent

/** The live-relay scenarios (task 6.5). */
open class LiveRelayTest {

    /** True in [FramedLiveRelayTest]: the same scenarios through the real codec (task 4.3). */
    protected open val framed: Boolean = false

    private fun cursor(x: Float) = LiveEvent.Cursor(Point(x, 0f))
    private fun progress(vararg xs: Float) = LiveEvent.StrokeProgress(1, xs.map { Point(it, 0f) }, InkColor.Blue, StrokeWidth.Thin)

    private fun SyncHarness.RawPeer.liveEvents(): List<TaggedLiveEvent> =
        received.filterIsInstance<SyncMessage.LiveBatch>().flatMap { it.events }

    @Test
    fun `events of one tick travel as one batch with their senders`() = runTest {
        val h = SyncHarness(this, seed = 2, framed = framed).apply { startHost() }
        val students = List(3) { h.addStudent() }
        val observer = h.RawPeer("observer").connect().hello()
        h.advance(1_000)
        h.net.latencyMillis = 1L..1L
        students.forEach { s -> repeat(10) { s.session!!.sendLive(cursor(it.toFloat())) } }
        h.advance(200)
        val batches = observer.received.filterIsInstance<SyncMessage.LiveBatch>()
        assertTrue(batches.size in 1..2, "batches: ${batches.size}")
        // Each student merges its ten cursor moves into one: the latest.
        assertEquals(students.map { TaggedLiveEvent(it.peerId, cursor(9f)) }.toSet(), observer.liveEvents().toSet())
    }

    @Test
    fun `a view-only student's cursor is relayed but not its strokes`() = runTest {
        val h = SyncHarness(this, seed = 2, framed = framed).apply { startHost() }
        val s = h.addStudent()
        val observer = h.RawPeer("observer").connect().hello()
        h.advance(1_000)
        h.host.setCanDraw(s.peerId, false)
        h.advance(200)
        s.session!!.sendLive(progress(1f, 2f))
        s.session.sendLive(cursor(5f))
        h.advance(200)
        assertEquals(listOf(TaggedLiveEvent(s.peerId, cursor(5f))), observer.liveEvents())
    }

    @Test
    fun `a sender cannot speak for someone else`() = runTest {
        val h = SyncHarness(this, seed = 2, framed = framed).apply { startHost() }
        val liar = h.RawPeer("liar").connect().hello()
        val observer = h.RawPeer("observer").connect().hello()
        liar.send(SyncMessage.Live(cursor(3f)))
        h.advance(200)
        assertEquals(listOf(TaggedLiveEvent(PeerId("liar"), cursor(3f))), observer.liveEvents())
    }

    @Test
    fun `the host sees students' events and students see the host's`() = runTest {
        val h = SyncHarness(this, seed = 2, framed = framed).apply { startHost() }
        val s = h.addStudent()
        h.advance(1_000)
        val seen = mutableListOf<TaggedLiveEvent>()
        backgroundScope.launch { h.host.live.collect { seen += it } }
        h.advance(10)
        s.session!!.sendLive(cursor(1f))
        h.host.sendLive(cursor(2f))
        h.advance(300)
        assertEquals(listOf(TaggedLiveEvent(s.peerId, cursor(1f))), seen)
        assertEquals(listOf(h.hostPeer.id), s.session.cursors.value.map { it.peerId })
    }

    @Test
    fun `a stroke preview ends with the committed stroke or after three seconds`() = runTest {
        val h = SyncHarness(this, seed = 2, framed = framed).apply { startHost() }
        val a = h.addStudent(); val b = h.addStudent()
        h.advance(1_000)
        a.session!!.sendLive(progress(0f, 1f, 2f))
        h.advance(200)
        assertEquals(3, b.session!!.liveStrokes.value.single().points.size)
        a.add { FreehandStroke(it, listOf(Point(0f, 0f), Point(1f, 0f), Point(2f, 0f)), InkColor.Blue, StrokeWidth.Thin) }
        h.advance(300)
        assertTrue(b.session.liveStrokes.value.isEmpty())

        a.session.sendLive(progress(5f))
        h.advance(200)
        assertEquals(1, b.session.liveStrokes.value.size)
        h.advance(3_500) // the sender stopped without committing
        assertTrue(b.session.liveStrokes.value.isEmpty())
    }

    @Test
    fun `live events never reach the log or a catch-up`() = runTest {
        val h = SyncHarness(this, seed = 2, framed = framed).apply { startHost() }
        val s = h.addStudent()
        h.advance(1_000)
        repeat(50) { s.session!!.sendLive(cursor(it.toFloat())); h.advance(10) }
        assertEquals(Seq.ZERO, h.hostBoards.log.last)
        val late = h.RawPeer("late").connect().hello(lastSeq = Seq.ZERO)
        val welcome = late.last<SyncMessage.Welcome>()!!
        assertEquals(SyncMessage.CatchUp.Changes(emptyList()), welcome.catchUp)
    }

    @Test
    fun `a student's forged viewport is dropped and never relayed`() = runTest {
        val h = SyncHarness(this, seed = 2, framed = framed).apply { startHost() }
        val a = h.addStudent()
        val b = h.addStudent()
        val observer = h.RawPeer("observer").connect().hello()
        h.advance(1_000)

        a.session!!.sendLive(LiveEvent.Viewport(Point(100f, 200f), 2.5f))
        h.advance(200)
        assertTrue(observer.liveEvents().isEmpty())
        assertEquals(null, b.session!!.viewport.value)
    }

    @Test
    fun `a student's laser is blocked without canPoint and carries its bound sender when allowed`() = runTest {
        val h = SyncHarness(this, seed = 2, framed = framed).apply { startHost() }
        val a = h.addStudent()
        val b = h.addStudent()
        val observer = h.RawPeer("observer").connect().hello()
        h.advance(1_000)

        assertEquals(false, a.session!!.canPoint.value)
        a.session.sendLive(LiveEvent.Laser(Point(10f, 20f), down = true))
        h.advance(200)
        assertTrue(observer.liveEvents().isEmpty())
        assertTrue(b.session!!.lasers.value.isEmpty())

        h.host.setCanPoint(a.peerId, true)
        h.advance(200)
        assertEquals(true, a.session.canPoint.value)

        a.session.sendLive(LiveEvent.Laser(Point(30f, 40f), down = true))
        h.advance(200)
        assertEquals(listOf(TaggedLiveEvent(a.peerId, LiveEvent.Laser(Point(30f, 40f), down = true))), observer.liveEvents())
        assertEquals(listOf(Point(30f, 40f)), b.session.lasers.value.single().trail)
        assertEquals(a.peerId, b.session.lasers.value.single().peerId)
        assertEquals(a.peerId, h.host.lasers.value.single().peerId)

        h.host.setCanPoint(a.peerId, false)
        h.advance(200)
        assertEquals(false, a.session.canPoint.value)
        a.session.sendLive(LiveEvent.Laser(Point(50f, 60f), down = true))
        h.advance(200)
        assertEquals(listOf(Point(30f, 40f)), b.session.lasers.value.single().trail)
    }

    @Test
    fun `spotlight broadcasts to students and late joiners receive spotlight and latest viewport`() = runTest {
        val h = SyncHarness(this, seed = 2, framed = framed).apply { startHost() }
        val a = h.addStudent()
        h.advance(1_000)

        h.host.setSpotlight(true)
        h.host.sendLive(LiveEvent.Viewport(Point(10f, 20f), 1.5f))
        h.host.sendLive(LiveEvent.Viewport(Point(50f, 60f), 2.0f)) // overwrites first in the same tick
        h.advance(200)

        assertEquals(true, a.session!!.spotlight.value)
        assertEquals(LiveEvent.Viewport(Point(50f, 60f), 2.0f), a.session.viewport.value)

        val late = h.addStudent("late")
        h.advance(1_000)
        assertEquals(true, late.session!!.spotlight.value)
        assertEquals(LiveEvent.Viewport(Point(50f, 60f), 2.0f), late.session.viewport.value)

        h.host.setSpotlight(false)
        h.advance(200)
        assertEquals(false, a.session.spotlight.value)
        assertEquals(false, late.session.spotlight.value)
    }
}
