package org.abdat.syncboard.session.data.wire

import kotlin.random.Random
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.GraphCurve
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.ControlAction
import org.abdat.syncboard.session.domain.TaggedLiveEvent

/** Seeded random valid domain values for the wire tests. Coordinates include large and tiny floats. */
class WireSamples(seed: Int) {
    val random = Random(seed)

    private inline fun <reified E : Enum<E>> pick(): E = enumValues<E>().let { it[random.nextInt(it.size)] }

    fun id(): String = buildString {
        val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-"
        repeat(random.nextInt(1, 65)) { append(alphabet[random.nextInt(alphabet.length)]) }
    }

    fun coordinate(): Float = when (random.nextInt(4)) {
        0 -> random.nextInt(-1000, 1000).toFloat()
        1 -> (random.nextDouble(-1e7, 1e7)).toFloat()
        2 -> (random.nextDouble(-1.0, 1.0) * 1e-20).toFloat()
        else -> random.nextFloat() * 100f
    }

    fun point() = Point(coordinate(), coordinate())

    fun bounds(): Bounds {
        val a = coordinate(); val b = coordinate(); val c = coordinate(); val d = coordinate()
        return Bounds(minOf(a, b), minOf(c, d), maxOf(a, b), maxOf(c, d))
    }

    fun text(max: Int = 40): String = buildString {
        val alphabet = "abc xyz ÀÉ漢字\"\\[]{}"
        repeat(random.nextInt(1, max)) { append(alphabet[random.nextInt(alphabet.length)]) }
    }.trim().ifEmpty { "x" }

    fun item(id: ItemId = ItemId(id())): CanvasItem = when (random.nextInt(7)) {
        0 -> FreehandStroke(id, List(random.nextInt(1, 30)) { point() }, pick(), pick(), pick<PenKind>())
        1 -> ShapeItem(id, pick<ShapeKind>(), point(), point(), pick(), pick())
        2 -> TextItem(id, text(), bounds(), pick())
        3 -> LatexFormula(id, "\\frac{${random.nextInt()}}{2}", bounds(), pick())
        5 -> ImageItem(id, AssetId.of(random.nextBytes(8)), bounds())
        // Sound cards from before durations, and with one.
        6 -> SoundItem(id, AssetId.of(random.nextBytes(8)), "clip", bounds(), pick(), if (random.nextBoolean()) null else random.nextLong(0, 3_600_001))
        else -> FunctionGraph(
            id,
            List(random.nextInt(1, 7)) { GraphCurve("sin(x)*${random.nextInt(9)}", pick()) },
            GraphViewport(-random.nextDouble(1.0, 50.0), random.nextDouble(1.0, 50.0), -3.5, 1e-3),
            bounds(),
        )
    }

    fun changeId() = ChangeId(PeerId(id()), random.nextLong(1, Long.MAX_VALUE))

    fun change(): BoardChange = when (random.nextInt(5)) {
        0 -> BoardChange.Add(changeId(), item(), if (random.nextBoolean()) null else random.nextInt(0, 1000))
        1 -> BoardChange.Update(changeId(), item())
        2 -> BoardChange.Remove(changeId(), ItemId(id()))
        3 -> BoardChange.Reorder(changeId(), ItemId(id()), random.nextBoolean())
        else -> BoardChange.Clear(changeId())
    }

    fun seq() = Seq(random.nextLong(0, Long.MAX_VALUE))

    fun name(): DisplayName = DisplayName.parse(text(32).take(32)).getOrThrow()

    fun peer() = Peer(PeerId(id()), name(), pick(), random.nextBoolean(), random.nextInt(0, 64))

    fun liveEvent(): LiveEvent = when (random.nextInt(4)) {
        0 -> LiveEvent.StrokeProgress(random.nextInt(), List(random.nextInt(0, 20)) { point() }, pick(), pick())
        1 -> LiveEvent.Cursor(point())
        2 -> LiveEvent.Viewport(point(), random.nextFloat() * 10f + 0.01f)
        else -> LiveEvent.Laser(point(), random.nextBoolean())
    }

    /** A message a student may send. */
    fun fromStudent(): SyncMessage = when (random.nextInt(4)) {
        0 -> SyncMessage.Hello(random.nextInt(0, 5), PeerId(id()), name(), if (random.nextBoolean()) null else "1234", if (random.nextBoolean()) null else seq())
        1 -> SyncMessage.Op(change(), null)
        2 -> SyncMessage.Live(liveEvent())
        else -> SyncMessage.Heartbeat
    }

    /** A one-frame message the host may send (welcomes are covered by the link tests). */
    fun fromHost(): SyncMessage = when (random.nextInt(9)) {
        0 -> SyncMessage.Reject(pick<RejectReason>())
        1 -> SyncMessage.Op(change(), seq())
        2 -> SyncMessage.Ack(changeId(), if (random.nextBoolean()) null else seq())
        3 -> SyncMessage.Error(
            pick<ErrorCode>(),
            if (random.nextBoolean()) null else changeId(),
            if (random.nextBoolean()) null else ItemId(id()),
            if (random.nextBoolean()) null else item(),
        )
        4 -> SyncMessage.Presence(List(random.nextInt(0, 10)) { peer() })
        5 -> SyncMessage.Control(
            when (random.nextInt(5)) {
                0 -> ControlAction.Permission(random.nextBoolean())
                1 -> ControlAction.Spotlight(random.nextBoolean())
                2 -> ControlAction.Pointer(random.nextBoolean())
                3 -> ControlAction.Removed
                else -> ControlAction.Ended
            },
        )
        6 -> SyncMessage.LiveBatch(List(random.nextInt(0, 6)) { TaggedLiveEvent(PeerId(id()), liveEvent()) })
        else -> SyncMessage.Heartbeat
    }

    fun welcome(catchUp: SyncMessage.CatchUp) = SyncMessage.Welcome(
        role = SessionRole.Student,
        canDraw = random.nextBoolean(),
        presenceSlot = random.nextInt(0, 30),
        peers = List(random.nextInt(1, 5)) { peer() },
        title = BoardTitle.parse(text(80).take(80)).getOrThrow(),
        seq = seq(),
        catchUp = catchUp,
        assetToken = "0123456789abcdef0123456789abcdef",
        spotlight = random.nextBoolean(),
    )
}
