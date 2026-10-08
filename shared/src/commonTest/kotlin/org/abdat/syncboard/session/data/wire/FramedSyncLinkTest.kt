package org.abdat.syncboard.session.data.wire

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TestItems
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.application.RawFrame
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.CatchUp

/** `FramedSyncLink` over an in-memory connection pair (tasks 3.1 and 3.4). */
@OptIn(ExperimentalCoroutinesApi::class)
class FramedSyncLinkTest {

    /** One end of an in-memory socket; records what it sent and how it was closed. */
    private class TestConnection(override val remoteAddress: String) : Connection {
        val inbox = Channel<RawFrame>(Channel.UNLIMITED)
        lateinit var other: TestConnection
        val sent = mutableListOf<String>()
        var closedWith: CloseCode? = null

        override val incoming: Flow<RawFrame> = inbox.consumeAsFlow()

        override suspend fun send(text: String) {
            if (closedWith != null) return
            sent += text
            other.inbox.trySend(RawFrame.Text(text, text.encodeToByteArray().size))
        }

        /** A frame as if the other side had sent it, bypassing its link. */
        fun receive(text: String, byteSize: Int = text.encodeToByteArray().size) {
            inbox.trySend(RawFrame.Text(text, byteSize))
        }

        override suspend fun close(code: CloseCode) {
            if (closedWith != null) return
            closedWith = code
            inbox.close()
            other.inbox.close()
        }
    }

    private class CountingCodec : ProtocolCodec() {
        var encodes = 0
        override fun encode(msg: WireMsg): String {
            encodes++
            return super.encode(msg)
        }
    }

    private val mapper = WireMapper()

    private fun link(connection: Connection, side: LinkSide, codec: ProtocolCodec = ProtocolCodec(), encoder: FrameEncoder = FrameEncoder(codec, mapper)) =
        FramedSyncLink(connection, side, codec, InboundGate(SessionLimits(), codec, mapper), mapper, encoder)

    private inner class Pair {
        val hostEnd = TestConnection("10.0.0.2")
        val studentEnd = TestConnection("10.0.0.1")
        init {
            hostEnd.other = studentEnd
            studentEnd.other = hostEnd
        }
        val host = link(hostEnd, LinkSide.Host)
        val student = link(studentEnd, LinkSide.Student)
        val toHost = mutableListOf<SyncMessage>()
        val toStudent = mutableListOf<SyncMessage>()
        var studentDone = false

        fun TestScope.listen(): Pair {
            backgroundScope.launch { host.incoming.collect { toHost += it } }
            backgroundScope.launch { student.incoming.collect { toStudent += it }; studentDone = true }
            return this@Pair
        }
    }

    private fun TestScope.pair() = Pair().run { listen() }

    private fun decodedType(text: String) = text.substringAfter("\"type\":\"").substringBefore('"')

    // ---- encode once ----

    @Test
    fun `one op relayed on 29 links is encoded once`() = runTest {
        val codec = CountingCodec()
        val encoder = FrameEncoder(codec, mapper)
        val links = List(29) { i -> link(TestConnection("10.0.0.$i").also { it.other = TestConnection("x") }, LinkSide.Host, codec, encoder) }
        val op = SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("s1"), 1), TestItems.stroke("a"), null), Seq(1))
        links.forEach { it.send(op) }
        assertEquals(1, codec.encodes)
        val copy = op.copy()
        links.forEach { it.send(copy) } // an equal but distinct instance is a new message
        assertEquals(2, codec.encodes)
        links.forEach { it.send(SyncMessage.Ack(op.change.id, Seq(1))) } // acks are per peer
        assertEquals(31, codec.encodes)
    }

    // ---- welcomes ----

    @Test
    fun `a 3 MiB board arrives as one welcome from several chunks under 1 MiB`() = runTest {
        val p = pair()
        val items = List(160) { i ->
            FreehandStroke(ItemId("s$i"), List(1_000) { Point(1234.5677f + it, -9876.543f - i) }, InkColor.Red, StrokeWidth.Bold)
        }
        val welcome = WireSamples(1).welcome(CatchUp.FullBoard(items))
        p.host.send(welcome)
        runCurrent()
        val frames = p.hostEnd.sent
        assertTrue(frames.sumOf { it.length } > 3 shl 20, "board is ${frames.sumOf { it.length }} bytes")
        assertEquals("welcome", decodedType(frames.first()))
        assertTrue(frames.drop(1).all { decodedType(it) == "snapshot_chunk" })
        assertTrue(frames.size - 1 >= 3, "chunks: ${frames.size - 1}")
        frames.forEach { assertTrue(it.encodeToByteArray().size < SessionLimits().maxMessageBytes) }
        assertEquals(listOf<SyncMessage>(welcome), p.toStudent)
    }

    @Test
    fun `an empty board is a welcome with no chunks`() = runTest {
        val p = pair()
        val welcome = WireSamples(2).welcome(CatchUp.FullBoard(emptyList()))
        p.host.send(welcome)
        runCurrent()
        assertEquals(1, p.hostEnd.sent.size)
        assertEquals(listOf<SyncMessage>(welcome), p.toStudent)
    }

    @Test
    fun `a 5000-op catch-up is reassembled`() = runTest {
        val p = pair()
        val samples = WireSamples(3)
        val ops = List(5_000) { SyncMessage.Op(samples.change(), Seq(it + 1L)) }
        val welcome = samples.welcome(CatchUp.Changes(ops))
        p.host.send(welcome)
        p.host.send(SyncMessage.Heartbeat)
        runCurrent()
        assertEquals(5_002, p.hostEnd.sent.size)
        assertEquals(listOf(welcome, SyncMessage.Heartbeat), p.toStudent)
    }

    private fun head(count: Int) =
        """{"type":"welcome","pv":1,"role":"Student","canDraw":true,"slot":1,"peers":[],"title":"T","seq":0,"catchUp":"board","count":$count,"assetToken":"0123456789abcdef0123456789abcdef"}"""

    private fun chunk(index: Int) =
        """{"type":"snapshot_chunk","pv":1,"index":$index,"items":[{"type":"text","id":"t$index","text":"x","bounds":{"left":0,"top":0,"right":1,"bottom":1},"ink":"Red"}]}"""

    @Test
    fun `a missing or repeated or out-of-order chunk is malformed`() {
        val cases = mapOf(
            "out of order" to listOf(head(2), chunk(1)),
            "repeated" to listOf(head(2), chunk(0), chunk(0)),
            "missing" to listOf(head(2), chunk(0), """{"type":"hb","pv":1}"""),
            "unannounced" to listOf(chunk(0)),
            "too many" to listOf(head(20_001)),
        )
        cases.forEach { (case, frames) ->
            runTest {
                val p = pair()
                frames.forEach { p.studentEnd.receive(it) }
                runCurrent()
                assertEquals(emptyList(), p.toStudent, case)
                assertTrue(p.studentDone, case)
                assertEquals(CloseCode.NORMAL, p.studentEnd.closedWith, case)
            }
        }
    }

    @Test
    fun `chunks in order complete the welcome`() = runTest {
        val p = pair()
        listOf(head(2), chunk(0), chunk(1)).forEach { p.studentEnd.receive(it) }
        runCurrent()
        val welcome = assertIs<SyncMessage.Welcome>(p.toStudent.single())
        assertEquals(listOf("t0", "t1"), (welcome.catchUp as CatchUp.FullBoard).items.map { it.id.value })
    }

    // ---- failures by side ----

    @Test
    fun `the host answers bad frames with errors and keeps the link`() = runTest {
        val p = pair()
        p.hostEnd.receive("""{"type":"op","pv":1}""")
        p.hostEnd.receive("""{"type":"hb","pv":1}""", byteSize = (1 shl 20) + 1)
        p.hostEnd.receive("""{"type":"sticker","pv":1}""")
        p.student.send(SyncMessage.Heartbeat)
        runCurrent()
        assertEquals(listOf<SyncMessage>(SyncMessage.Heartbeat), p.toHost)
        assertEquals(
            listOf<SyncMessage>(SyncMessage.Error(ErrorCode.INVALID, null, null, null), SyncMessage.Error(ErrorCode.TOO_LARGE, null, null, null)),
            p.toStudent,
        )
        assertNull(p.hostEnd.closedWith)
    }

    @Test
    fun `a student ignores an unknown type and closes on a corrupt relay`() = runTest {
        val p = pair()
        p.studentEnd.receive("""{"type":"sticker","pv":1}""")
        p.studentEnd.receive("""{"type":"hb","pv":1}""")
        runCurrent()
        assertEquals(listOf<SyncMessage>(SyncMessage.Heartbeat), p.toStudent)
        assertNull(p.studentEnd.closedWith)
        p.studentEnd.receive(
            """{"type":"op","pv":1,"seq":4,"change":{"kind":"add","id":{"peer":"s2","n":1},""" +
                """"item":{"type":"stroke","id":"a","points":[0,0,1],"ink":"Black","width":"Thin","kind":"Pen"}}}""",
        )
        p.studentEnd.receive("""{"type":"hb","pv":1}""")
        runCurrent()
        assertEquals(listOf<SyncMessage>(SyncMessage.Heartbeat), p.toStudent)
        assertEquals(CloseCode.NORMAL, p.studentEnd.closedWith)
        assertTrue(p.studentDone)
        assertTrue(p.studentEnd.sent.isEmpty(), "a student never answers with an error")
    }

    @Test
    fun `a forged live sender is dropped`() = runTest {
        val p = pair()
        p.hostEnd.receive("""{"type":"live","pv":1,"events":[{"from":"someone-else","kind":"cursor","x":3,"y":4}]}""")
        runCurrent()
        assertEquals(listOf<SyncMessage>(SyncMessage.Live(LiveEvent.Cursor(Point(3f, 4f)))), p.toHost)
    }

    @Test
    fun `a live preview that cannot be encoded is dropped and not thrown`() = runTest {
        val p = pair()
        p.student.send(SyncMessage.Live(LiveEvent.Cursor(Point(Float.NaN, 0f))))
        p.student.send(SyncMessage.Heartbeat)
        runCurrent()
        assertEquals(listOf<SyncMessage>(SyncMessage.Heartbeat), p.toHost)
    }
}
