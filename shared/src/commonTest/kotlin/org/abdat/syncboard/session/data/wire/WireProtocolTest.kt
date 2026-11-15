package org.abdat.syncboard.session.data.wire

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.abdat.syncboard.board.data.BoundsDto
import org.abdat.syncboard.board.data.StrokeDto
import org.abdat.syncboard.board.data.TextDto
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.session.application.RawFrame
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.FeedEntry
import org.abdat.syncboard.session.domain.FeedEntryKind
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.GameSettingsWire
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.session.domain.PublicGameState
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.RevealInfo
import org.abdat.syncboard.session.domain.RoundOutcome
import org.abdat.syncboard.session.domain.ScoreLine
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.domain.SyncMessage

/** The wire-protocol scenarios: format, tolerant decoding, gate order and mapper rules (task 2.6). */
class WireProtocolTest {

    private val codec = ProtocolCodec()
    private val mapper = WireMapper()
    private val gate = InboundGate()

    private fun frame(text: String) = RawFrame.Text(text, text.encodeToByteArray().size)

    private fun encode(message: SyncMessage) = codec.encode(mapper.toWire(message))

    private fun hostReads(text: String) = gate.screen(frame(text), LinkSide.Host)

    private fun studentReads(text: String) = gate.screen(frame(text), LinkSide.Student)

    private fun GateResult.code(): ErrorCode? = (this as? GateResult.Reply)?.code

    private fun GateResult.message(): SyncMessage = ((this as GateResult.Pass).inbound as Inbound.Message).message

    // ---- format ----

    @Test
    fun `a student's add encodes as the golden op`() {
        val stroke = FreehandStroke(ItemId("a1"), listOf(Point(0f, 0f), Point(1f, 1f), Point(2f, 2f)), InkColor.Black, StrokeWidth.Thin)
        val text = encode(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("s1"), 17), stroke, null), null))
        assertEquals(
            """{"type":"op","pv":3,"change":{"kind":"add","id":{"peer":"s1","n":17},""" +
                """"item":{"type":"stroke","id":"a1","points":[0.0,0.0,1.0,1.0,2.0,2.0],"ink":"Black","width":"Thin","kind":"Pen"}}}""",
            text,
        )
    }

    @Test
    fun `an image item travels as its asset id only`() {
        val asset = AssetId.of("photo".encodeToByteArray())
        val image = ImageItem(ItemId("i1"), asset, Bounds(0f, 0f, 10f, 20f))
        val text = encode(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("s1"), 3), image, null), null))
        assertTrue(text.contains(""""item":{"type":"image","id":"i1","asset":"${asset.value}","bounds":{"left":0.0,"top":0.0,"right":10.0,"bottom":20.0}}"""))
    }

    @Test
    fun `a welcome needs a valid asset token`() {
        fun head(token: String) =
            """{"type":"welcome","pv":3,"role":"Student","canDraw":true,"slot":1,"peers":[],"title":"T","seq":0,"catchUp":"board","count":0,"assetToken":"$token"}"""
        assertIs<GateResult.Pass>(studentReads(head("0123456789abcdef0123456789abcdef")))
        assertEquals(ErrorCode.INVALID, studentReads(head("0123456789ABCDEF0123456789ABCDEF")).code())
        assertEquals(ErrorCode.INVALID, studentReads(head("short")).code())
    }

    @Test
    fun `every message round trips`() {
        val samples = WireSamples(seed = 42)
        repeat(500) {
            val student = samples.fromStudent()
            assertEquals(student, hostReads(encode(student)).message())
            val host = samples.fromHost()
            assertEquals(host, studentReads(encode(host)).message())
        }
    }

    @Test
    fun `enum names on the wire are pinned`() {
        // A renamed constant is a protocol change: bump pv and update this test together.
        assertEquals(listOf("Black", "Red", "Blue", "Green", "Purple", "Amber"), InkColor.entries.map { it.name })
        assertEquals(listOf("Hairline", "Thin", "Medium", "Bold", "Heavy"), StrokeWidth.entries.map { it.name })
        assertEquals(listOf("Pen", "Highlighter"), PenKind.entries.map { it.name })
        assertEquals(listOf("Rectangle", "Ellipse", "Triangle", "Line", "Arrow", "Cube"), ShapeKind.entries.map { it.name })
        assertEquals(listOf("Host", "Student"), SessionRole.entries.map { it.name })
        assertEquals(listOf("BAD_PIN", "VERSION_MISMATCH", "SESSION_FULL", "REMOVED", "SESSION_ENDED"), RejectReason.entries.map { it.name })
        assertEquals(listOf("LOCKED", "INVALID", "TOO_LARGE", "RATE_LIMITED", "NOT_APPLICABLE"), ErrorCode.entries.map { it.name })
        assertEquals(
            setOf("hello", "welcome", "snapshot_chunk", "reject", "op", "ack", "error", "presence", "control", "live", "hb", "game", "quiz"),
            WireType.all,
        )
    }

    @Test
    fun `the largest allowed stroke encodes under 1 MiB`() {
        val limits = BoardLimits()
        // Long float spellings at the coordinate limit and near zero.
        val points = List(limits.maxPointsPerStroke) { i ->
            Point(-limits.maxCoordinate + i * 0.5f, -1.2345678e-30f * (1 + i % 7))
        }
        val stroke = FreehandStroke(ItemId("x".repeat(64)), points, InkColor.Purple, StrokeWidth.Hairline, PenKind.Highlighter)
        val text = encode(SyncMessage.Op(BoardChange.Update(ChangeId(PeerId("p".repeat(64)), Long.MAX_VALUE), stroke), Seq(Long.MAX_VALUE)))
        assertTrue(text.encodeToByteArray().size < SessionLimits().maxMessageBytes, "size ${text.length}")
        assertEquals(stroke, (studentReads(text).message() as SyncMessage.Op).change.let { (it as BoardChange.Update).item })
    }

    // ---- tolerant decoding ----

    @Test
    fun `an unknown type is dropped without a reply`() {
        assertEquals(GateResult.Drop, hostReads("""{"type":"sticker","pv":1}"""))
        assertEquals(GateResult.Drop, studentReads("""{"type":"sticker","pv":1,"x":[1,2]}"""))
    }

    @Test
    fun `an extra field is ignored`() {
        val ack = studentReads("""{"type":"ack","pv":1,"id":{"peer":"s1","n":3},"seq":9,"note":"x"}""").message()
        assertEquals(SyncMessage.Ack(ChangeId(PeerId("s1"), 3), Seq(9)), ack)
    }

    @Test
    fun `broken frames are invalid`() {
        listOf(
            "", "not json", "[]", "42", """{"pv":1}""", """{"type":7}""", """{"type":"ack","pv":1}""",
            """{"type":"op","pv":1,"change":{"kind":"spin","id":{"peer":"a","n":1}}}""", """{"type":"hb","pv":1""",
        ).forEach { assertEquals(ErrorCode.INVALID, hostReads(it).code(), it) }
    }

    // ---- depth ----

    private fun nested(arrays: Int) = """{"type":"hb","pv":1,"x":${"[".repeat(arrays)}${"]".repeat(arrays)}}"""

    @Test
    fun `depth 32 passes and 33 fails`() {
        assertEquals(32, JsonDepth.scan(nested(31), 32))
        assertEquals(SyncMessage.Heartbeat, hostReads(nested(31)).message())
        assertEquals(33, JsonDepth.scan(nested(32), 32))
        assertEquals(ErrorCode.INVALID, hostReads(nested(32)).code())
        assertEquals(ErrorCode.INVALID, hostReads(nested(100_000)).code())
    }

    @Test
    fun `brackets inside strings and escaped quotes do not count`() {
        val noisy = "[[[[{{{{\\\"]]]]\\\\" + "[".repeat(100)
        val text = """{"type":"hello","pv":1,"peerId":"s1","name":"${noisy}"}"""
        assertEquals(1, JsonDepth.scan(text, 32))
        assertIs<GateResult.Reply>(hostReads(text)) // the name breaks no depth rule, but it is too long
        val ok = """{"type":"hello","pv":1,"peerId":"s1","name":"[{\"]}\\"}"""
        assertEquals(1, JsonDepth.scan(ok, 32))
        assertEquals("[{\"]}\\", (hostReads(ok).message() as SyncMessage.Hello).name.value)
    }

    // ---- gate order ----

    private class CountingCodec : ProtocolCodec() {
        var decodes = 0
        override fun decode(text: String): Decoded {
            decodes++
            return super.decode(text)
        }
    }

    @Test
    fun `an oversized frame is too large without decoding`() {
        val counting = CountingCodec()
        val gate = InboundGate(codec = counting)
        val limit = SessionLimits().maxMessageBytes
        val text = """{"type":"hb","pv":1,"x":"${"a".repeat(limit)}"}"""
        assertEquals(ErrorCode.TOO_LARGE, gate.screen(RawFrame.Text(text, limit + 1), LinkSide.Host).code())
        assertEquals(0, counting.decodes)
        // The size is the one received, not the text's: exactly 1 MiB still passes the size step.
        gate.screen(RawFrame.Text("""{"type":"hb","pv":1}""", limit), LinkSide.Host)
        assertEquals(1, counting.decodes)
    }

    @Test
    fun `a binary frame is invalid before anything else`() {
        val counting = CountingCodec()
        val gate = InboundGate(codec = counting)
        assertEquals(ErrorCode.INVALID, gate.screen(RawFrame.Binary(10), LinkSide.Host).code())
        assertEquals(ErrorCode.INVALID, gate.screen(RawFrame.Binary(10 shl 20), LinkSide.Student).code())
        assertEquals(0, counting.decodes)
    }

    // ---- mapper rules ----

    private fun op(item: String, n: Long = 1, peer: String = "s1", seq: String = "") =
        """{"type":"op","pv":1,"change":{"kind":"add","id":{"peer":"$peer","n":$n},"item":$item}$seq}"""

    private val stroke = """{"type":"stroke","id":"a1","points":[0,0,1,1],"ink":"Black","width":"Thin","kind":"Pen"}"""

    @Test
    fun `the mapper refuses bad values`() {
        assertIs<GateResult.Pass>(hostReads(op(stroke)))
        val refused = mapOf(
            "odd point count" to op(stroke.replace("[0,0,1,1]", "[0,0,1]")),
            "empty stroke" to op(stroke.replace("[0,0,1,1]", "[]")),
            "id over 64" to op(stroke.replace("\"a1\"", "\"${"a".repeat(65)}\"")),
            "id with a bad character" to op(stroke.replace("\"a1\"", "\"a/1\"")),
            "peer over 64" to op(stroke, peer = "p".repeat(65)),
            "n = 0" to op(stroke, n = 0),
            "unknown ink" to op(stroke.replace("Black", "Pink")),
            "unknown width" to op(stroke.replace("Thin", "Fat")),
            "negative index" to op(stroke).replace("}}", "},\"index\":-1}"),
            "student op with seq" to op(stroke, seq = ",\"seq\":3"),
            "blank name" to """{"type":"hello","pv":1,"peerId":"s1","name":"   "}""",
            "name with a line break" to """{"type":"hello","pv":1,"peerId":"s1","name":"a\nb"}""",
            "student sends ack" to """{"type":"ack","pv":1,"id":{"peer":"s1","n":3}}""",
            "student sends welcome" to """{"type":"welcome","pv":1,"role":"Student","canDraw":true,"slot":1,"peers":[],"title":"t","seq":0,"catchUp":"board","count":0}""",
            "two live events" to """{"type":"live","pv":1,"events":[{"kind":"cursor","x":1,"y":2},{"kind":"cursor","x":1,"y":2}]}""",
            "live stroke without points" to """{"type":"live","pv":1,"events":[{"kind":"stroke","key":1,"ink":"Black","width":"Thin"}]}""",
            "live cursor out of range" to """{"type":"live","pv":1,"events":[{"kind":"cursor","x":1e30,"y":2}]}""",
        )
        refused.forEach { (case, text) -> assertEquals(ErrorCode.INVALID, hostReads(text).code(), case) }
    }

    @Test
    fun `items that break board limits are too large`() {
        val huge = """{"type":"text","id":"t1","text":"${"a".repeat(10_001)}","bounds":{"left":0,"top":0,"right":1,"bottom":1},"ink":"Red"}"""
        assertEquals(ErrorCode.TOO_LARGE, hostReads(op(huge)).code())
        val far = stroke.replace("[0,0,1,1]", "[0,0,1,2e7]")
        assertEquals(ErrorCode.TOO_LARGE, hostReads(op(far)).code())
    }

    @Test
    fun `non-finite values are refused`() {
        // JSON has no NaN, so a NaN never gets past the parser…
        assertEquals(ErrorCode.INVALID, hostReads(op(stroke.replace("[0,0,1,1]", "[0,0,NaN,1]"))).code())
        // …and a DTO built in code with one is refused by the mapper.
        val dto = OpMsg(change = AddChange(WireChangeId("s1", 1), StrokeDto("a1", floatArrayOf(0f, Float.NaN), "Black", "Thin", "Pen")))
        assertTrue(mapper.fromStudent(dto).isFailure)
        val text = OpMsg(change = AddChange(WireChangeId("s1", 1), TextDto("t", "x", BoundsDto(0f, 0f, Float.POSITIVE_INFINITY, 1f), "Red")))
        assertTrue(mapper.fromStudent(text).isFailure)
    }

    @Test
    fun `host-only messages are checked as the host's`() {
        assertEquals(ErrorCode.INVALID, studentReads("""{"type":"hello","pv":1,"peerId":"s1","name":"a"}""").code())
        assertEquals(ErrorCode.INVALID, studentReads(op(stroke)).code(), "a relay without seq")
        assertIs<GateResult.Pass>(studentReads(op(stroke, seq = ",\"seq\":3")))
        assertEquals(ErrorCode.INVALID, studentReads(op(stroke, seq = ",\"seq\":-1")).code(), "negative seq")
        assertEquals(ErrorCode.INVALID, studentReads("""{"type":"live","pv":1,"events":[{"kind":"cursor","x":1,"y":2}]}""").code(), "no from")
        assertEquals(ErrorCode.INVALID, studentReads("""{"type":"reject","pv":1,"reason":"NOPE"}""").code())
        assertEquals(ErrorCode.INVALID, studentReads("""{"type":"control","pv":1,"action":"permission"}""").code())
        val badTitle = """{"type":"welcome","pv":1,"role":"Student","canDraw":true,"slot":1,"peers":[],"title":" ","seq":0,"catchUp":"board","count":0,"assetToken":"0123456789abcdef0123456789abcdef"}"""
        assertEquals(ErrorCode.INVALID, studentReads(badTitle).code())
        assertIs<GateResult.Pass>(studentReads(badTitle.replace("\" \"", "\"Algebra\"")))
    }

    @Test
    fun `a forged live sender is dropped`() {
        val live = hostReads("""{"type":"live","pv":1,"events":[{"from":"someone-else","kind":"cursor","x":1,"y":2}]}""").message()
        assertEquals(SyncMessage.Live(org.abdat.syncboard.session.domain.LiveEvent.Cursor(Point(1f, 2f))), live)
    }

    @Test
    fun `viewport and laser and spotlight controls map on the wire and reject bad values`() {
        // Spotlight and pointer controls round-trip
        val spotlightOn = SyncMessage.Control(SyncMessage.ControlAction.Spotlight(true))
        assertEquals("""{"type":"control","pv":3,"action":"spotlight","on":true}""", encode(spotlightOn))
        assertEquals(spotlightOn, studentReads(encode(spotlightOn)).message())

        val pointerOn = SyncMessage.Control(SyncMessage.ControlAction.Pointer(true))
        assertEquals("""{"type":"control","pv":3,"action":"pointer","on":true}""", encode(pointerOn))
        assertEquals(pointerOn, studentReads(encode(pointerOn)).message())

        // Welcome spotlight flag round-trips and defaults to false when omitted
        val welcomeWithSpotlight = """{"type":"welcome","pv":3,"role":"Student","canDraw":true,"slot":1,"peers":[],"title":"Algebra","seq":0,"catchUp":"board","count":0,"assetToken":"0123456789abcdef0123456789abcdef","spotlight":true}"""
        val headOn = (studentReads(welcomeWithSpotlight) as GateResult.Pass).inbound as Inbound.WelcomeHead
        assertEquals(true, headOn.welcome.spotlight)

        val welcomeDefault = """{"type":"welcome","pv":3,"role":"Student","canDraw":true,"slot":1,"peers":[],"title":"Algebra","seq":0,"catchUp":"board","count":0,"assetToken":"0123456789abcdef0123456789abcdef"}"""
        val headDefault = (studentReads(welcomeDefault) as GateResult.Pass).inbound as Inbound.WelcomeHead
        assertEquals(false, headDefault.welcome.spotlight)

        // Viewport and laser live events round-trip
        val viewport = org.abdat.syncboard.session.domain.LiveEvent.Viewport(Point(100f, -200f), 1.5f)
        val laser = org.abdat.syncboard.session.domain.LiveEvent.Laser(Point(12f, 34f), down = true)
        val batch = SyncMessage.LiveBatch(
            listOf(
                org.abdat.syncboard.session.domain.TaggedLiveEvent(PeerId("host"), viewport),
                org.abdat.syncboard.session.domain.TaggedLiveEvent(PeerId("s1"), laser),
            ),
        )
        assertEquals(batch, studentReads(encode(batch)).message())
        assertEquals(SyncMessage.Live(laser), hostReads(encode(SyncMessage.Live(laser))).message())

        // Unknown live event kinds in a host batch are skipped without dropping known events
        val mixedBatch = """{"type":"live","pv":3,"events":[{"from":"host","kind":"future_widget","x":1},{"from":"s1","kind":"laser","x":5,"y":6,"down":false}]}"""
        assertEquals(
            SyncMessage.LiveBatch(
                listOf(org.abdat.syncboard.session.domain.TaggedLiveEvent(PeerId("s1"), org.abdat.syncboard.session.domain.LiveEvent.Laser(Point(5f, 6f), down = false))),
            ),
            studentReads(mixedBatch).message(),
        )

        // Bad viewport and laser frames are rejected by the gate and mapper
        val badLiveFrames = listOf(
            """{"type":"live","pv":3,"events":[{"kind":"viewport","cx":0,"cy":0,"zoom":0}]}""",
            """{"type":"live","pv":3,"events":[{"kind":"viewport","cx":0,"cy":0,"zoom":-1}]}""",
            """{"type":"live","pv":3,"events":[{"kind":"viewport","cx":0,"cy":0,"zoom":1001}]}""",
            """{"type":"live","pv":3,"events":[{"kind":"viewport","cx":1e30,"cy":0,"zoom":1}]}""",
            """{"type":"live","pv":3,"events":[{"kind":"laser","x":1,"y":2}]}""",
            """{"type":"live","pv":3,"events":[{"kind":"laser","x":1e30,"y":2,"down":true}]}""",
        )
        badLiveFrames.forEach { bad -> assertEquals(ErrorCode.INVALID, hostReads(bad).code(), bad) }
        assertEquals(ErrorCode.INVALID, studentReads("""{"type":"control","pv":3,"action":"spotlight"}""").code())
        assertEquals(ErrorCode.INVALID, studentReads("""{"type":"control","pv":3,"action":"pointer"}""").code())

        // Non-finite floats in Viewport and Laser DTOs are rejected by the mapper
        assertTrue(mapper.fromStudent(LiveMsg(events = listOf(WireLiveEvent(kind = "viewport", cx = Float.NaN, cy = 0f, zoom = 1f)))).isFailure)
        assertTrue(mapper.fromStudent(LiveMsg(events = listOf(WireLiveEvent(kind = "viewport", cx = 0f, cy = 0f, zoom = Float.POSITIVE_INFINITY)))).isFailure)
        assertTrue(mapper.fromStudent(LiveMsg(events = listOf(WireLiveEvent(kind = "laser", x = Float.NaN, y = 0f, down = true)))).isFailure)
    }

    // ---- game protocol tests ----

    @Test
    fun `golden guess`() {
        val guess = SyncMessage.Game(GameMessage.Guess("zebra"))
        assertEquals(
            """{"type":"game","pv":3,"kind":"guess","text":"zebra"}""",
            encode(guess),
        )
    }

    @Test
    fun `golden choose_word`() {
        val choose = SyncMessage.Game(GameMessage.ChooseWord("telescope"))
        assertEquals(
            """{"type":"game","pv":3,"kind":"choose_word","text":"telescope"}""",
            encode(choose),
        )
    }

    @Test
    fun `golden secret`() {
        val secret = SyncMessage.Game(GameMessage.Secret(round = 0, name = "giraffe", picture = ObjectPicture.Emoji("🦒")))
        assertEquals(
            """{"type":"game","pv":3,"kind":"secret","name":"giraffe","emoji":"🦒"}""",
            encode(secret),
        )
    }

    @Test
    fun `golden game welcome`() {
        val welcome = SyncMessage.Welcome(
            role = SessionRole.Student,
            canDraw = false,
            presenceSlot = 1,
            peers = emptyList(),
            title = org.abdat.syncboard.board.domain.BoardTitle.UNTITLED,
            seq = Seq.ZERO,
            catchUp = SyncMessage.CatchUp.Changes(emptyList()),
            assetToken = "0123456789abcdef0123456789abcdef",
            kind = SessionKind.Game,
        )
        val text = codec.encode(mapper.welcomeHead(welcome, 0))
        assertTrue(text.contains(""""kind":"game""""))
    }

    @Test
    fun `round trip for every GameMessage`() {
        val settings = GameSettingsWire(rounds = 8, seconds = 60, deck = "builtin-en", hostPlays = true)
        val score = ScoreLine(PeerId("p1"), DisplayName.parse("Ada").getOrThrow(), 100, true)
        val feedEntry = FeedEntry(FeedEntryKind.Guessed, PeerId("p1"), "Ada guessed it!")

        // 1. State - Lobby
        val stateLobby = SyncMessage.Game(
            GameMessage.State(
                PublicGameState(
                    phase = GamePhase.Lobby,
                    settings = settings,
                    scores = listOf(score),
                    feed = listOf(feedEntry),
                )
            )
        )
        assertEquals(stateLobby, studentReads(encode(stateLobby)).message())

        // 1b. State - Choosing
        val stateChoosing = SyncMessage.Game(
            GameMessage.State(
                PublicGameState(
                    phase = GamePhase.Choosing,
                    settings = settings.copy(customWords = true),
                    round = 1,
                    remaining = 15000L,
                    drawer = PeerId("p1"),
                    scores = listOf(score),
                    feed = listOf(FeedEntry(FeedEntryKind.DrawerSkipped, PeerId("p1"), "Ada took too long")),
                )
            )
        )
        assertEquals(stateChoosing, studentReads(encode(stateChoosing)).message())

        // 2. State - Round
        val stateRound = SyncMessage.Game(
            GameMessage.State(
                PublicGameState(
                    phase = GamePhase.Round,
                    settings = settings,
                    round = 1,
                    remaining = 45000L,
                    drawer = PeerId("p1"),
                    hint = "_ _ _ _",
                    scores = listOf(score),
                    feed = listOf(feedEntry),
                )
            )
        )
        assertEquals(stateRound, studentReads(encode(stateRound)).message())

        // 3. State - Reveal
        val revealInfo = RevealInfo(
            name = "giraffe",
            picture = ObjectPicture.Emoji("🦒"),
            outcome = RoundOutcome.Guessed,
            guesser = PeerId("p1"),
            points = 88,
            drawerPoints = 50,
        )
        val stateReveal = SyncMessage.Game(
            GameMessage.State(
                PublicGameState(
                    phase = GamePhase.Reveal,
                    settings = settings,
                    round = 1,
                    remaining = 5000L,
                    scores = listOf(score),
                    feed = listOf(feedEntry),
                    reveal = revealInfo,
                )
            )
        )
        assertEquals(stateReveal, studentReads(encode(stateReveal)).message())

        // 4. State - Podium
        val statePodium = SyncMessage.Game(
            GameMessage.State(
                PublicGameState(
                    phase = GamePhase.Podium,
                    settings = settings,
                    round = 8,
                    scores = listOf(score),
                    feed = listOf(feedEntry),
                )
            )
        )
        assertEquals(statePodium, studentReads(encode(statePodium)).message())

        // 5. Feed
        val feed = SyncMessage.Game(GameMessage.Feed(feedEntry))
        assertEquals(feed, studentReads(encode(feed)).message())

        // 6. Secret (with round, with asset, with emoji, with none)
        val secretEmoji = SyncMessage.Game(GameMessage.Secret(round = 2, name = "giraffe", picture = ObjectPicture.Emoji("🦒")))
        assertEquals(secretEmoji, studentReads(encode(secretEmoji)).message())

        val assetId = AssetId.of("photo".encodeToByteArray())
        val secretAsset = SyncMessage.Game(GameMessage.Secret(round = 3, name = "camera", picture = ObjectPicture.Asset(assetId)))
        assertEquals(secretAsset, studentReads(encode(secretAsset)).message())

        val secretNone = SyncMessage.Game(GameMessage.Secret(round = 4, name = "wind", picture = null))
        assertEquals(secretNone, studentReads(encode(secretNone)).message())

        // 7. Close
        val close = SyncMessage.Game(GameMessage.Close("girafe is close!"))
        assertEquals(close, studentReads(encode(close)).message())

        // 8. Guess (Student -> Host)
        val guess = SyncMessage.Game(GameMessage.Guess("elephant"))
        assertEquals(guess, hostReads(encode(guess)).message())

        // 9. ClearRequest (Student -> Host)
        val clear = SyncMessage.Game(GameMessage.ClearRequest)
        assertEquals(clear, hostReads(encode(clear)).message())

        // 10. ChooseWord (Student -> Host)
        val chooseWord = SyncMessage.Game(GameMessage.ChooseWord("telescope"))
        assertEquals(chooseWord, hostReads(encode(chooseWord)).message())
    }

    @Test
    fun `choose_word with single character or empty is invalid`() {
        val shortWordFrame = """{"type":"game","pv":3,"kind":"choose_word","text":"a"}"""
        val result = hostReads(shortWordFrame)
        assertEquals(ErrorCode.INVALID, result.code())
    }

    @Test
    fun `choose_word sent to student is invalid`() {
        val chooseWordFrame = """{"type":"game","pv":3,"kind":"choose_word","text":"telescope"}"""
        val result = studentReads(chooseWordFrame)
        assertEquals(ErrorCode.INVALID, result.code())
    }

    @Test
    fun `secret sent to the host is invalid and link stays open`() {
        val secretFrame = """{"type":"game","pv":3,"kind":"secret","name":"giraffe","emoji":"🦒"}"""
        val result = hostReads(secretFrame)
        assertEquals(ErrorCode.INVALID, result.code())
    }

    @Test
    fun `unknown kind in welcome maps to Board`() {
        val welcomeWithUnknown = """{"type":"welcome","pv":3,"role":"Student","canDraw":true,"slot":1,"peers":[],"title":"Algebra","seq":0,"catchUp":"board","count":0,"assetToken":"0123456789abcdef0123456789abcdef","kind":"dance"}"""
        val pass = studentReads(welcomeWithUnknown) as GateResult.Pass
        val head = pass.inbound as Inbound.WelcomeHead
        assertEquals(SessionKind.Board, head.welcome.kind)
    }

    @Test
    fun `an unknown game kind is ignored without reply`() {
        val unknownGameFrame = """{"type":"game","pv":3,"kind":"dance","tempo":120}"""
        assertEquals(GateResult.Drop, hostReads(unknownGameFrame))
        assertEquals(GateResult.Drop, studentReads(unknownGameFrame))
    }

    @Test
    fun `an older decoder ignores the game type`() {
        val olderCodec = ProtocolCodec()
        val olderGate = InboundGate(codec = olderCodec)
        // If older build did not have "game" in WireType.all:
        class PreGameCodec : ProtocolCodec() {
            override fun decode(text: String): Decoded {
                val decoded = super.decode(text)
                return if (decoded is Decoded.Message && decoded.msg is GameMsg) Decoded.UnknownType("game") else decoded
            }
        }
        val preGameGate = InboundGate(codec = PreGameCodec())
        val stateFrame = """{"type":"game","pv":3,"kind":"state","phase":"lobby"}"""
        assertEquals(GateResult.Drop, preGameGate.screen(frame(stateFrame), LinkSide.Student))
    }
}
