package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.application.HostedGame
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.SyncMessage

/** Media between devices over the session, through the real host routes (asset-transfer spec). */
class AssetTransferTest {

    private val box = Bounds(0f, 0f, 100f, 80f)

    private fun png(seed: Int) = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(64) { (it * seed).toByte() }

    private suspend fun TestScope.awaitUntil(bed: LanTestbed, what: String, condition: suspend () -> Boolean) {
        repeat(600) {
            if (condition()) return
            bed.advance(100)
        }
        fail("Timed out: $what")
    }

    @Test
    fun `a student's picture reaches the host and the other students`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        val author = bed.device("phone", "10.0.0.2")
        val viewer = bed.device("tablet", "10.0.0.3")
        val joinedA = author.sessions.joinByAddress(hosted.address).getOrThrow()
        val joinedV = viewer.sessions.joinByAddress(hosted.address).getOrThrow()

        val asset = author.assets.put(png(3), MediaType.Png)
        assertNotNull(author.add(joinedA.boardId) { ImageItem(it, asset, box) })

        awaitUntil(bed, "the picture is everywhere") {
            host.board(board).items.size == 1 && viewer.board(joinedV.boardId).items.size == 1 && viewer.assets.has(asset)
        }
        assertTrue(host.assets.has(asset))
        // The upload came first; the viewer fetched it after the relay.
        assertEquals(listOf("put phone ${asset.value.take(8)}", "get tablet ${asset.value.take(8)}"), bed.assetLog)
        assertEquals(emptyMap(), viewer.sessions.observeAssetFetches(joinedV.id).first())
    }

    @Test
    fun `a picture added offline goes up after the reconnect and before the change`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        bed.advance(500)

        bed.net.partition("phone")
        bed.net.disconnect("phone")
        bed.assetOffline += "phone"
        val asset = student.assets.put(png(5), MediaType.Png)
        student.add(joined.boardId) { ImageItem(it, asset, box) }
        bed.advance(2_000)
        assertTrue(host.board(board).items.isEmpty())

        bed.net.heal()
        bed.assetOffline -= "phone"
        awaitUntil(bed, "the picture arrives") { host.board(board).items.size == 1 }
        assertTrue(host.assets.has(asset))
    }

    @Test
    fun `a change naming an asset the host lacks is refused`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        bed.advance(500)

        // Straight into the session board, past the local asset check: nothing to upload.
        val forged = AssetId.of(png(9))
        student.router.upsert(joined.boardId, ImageItem(org.abdat.syncboard.kernel.ItemId("forged"), forged, box))
        assertEquals(1, student.board(joined.boardId).items.size)
        awaitUntil(bed, "the student's copy is rolled back") { student.board(joined.boardId).items.isEmpty() }
        assertTrue(host.board(board).items.isEmpty())
    }

    @Test
    fun `a student marks missing media and keeps it marked when the host lacks it`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val board = host.newBoard()
        // The host's own picture, then its asset lost: students can never fetch it.
        val asset = host.assets.put(png(7), MediaType.Png)
        host.add(board) { ImageItem(it, asset, box) }
        host.assets.retainOnly(emptySet())
        val hosted = host.host(board).getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()

        awaitUntil(bed, "the fetch gives up") {
            student.sessions.observeAssetFetches(joined.id).first()[asset] == AssetFetchState.Failed
        }
        // One try and three retries.
        assertEquals(4, bed.assetLog.count { it.startsWith("get phone") })
        assertFalse(student.assets.has(asset))
    }

    @Test
    fun `an asset token works only while its link is open`() = runTest {
        val h = SyncHarness(this, seed = 3).apply { startHost() }
        val raw = h.RawPeer("s9").connect().hello()
        val token = assertNotNull(raw.last<SyncMessage.Welcome>()).assetToken
        assertEquals(raw.label, h.host.assetAccess(token)?.peerId?.value)
        assertNull(h.host.assetAccess("0".repeat(32)))
        raw.link.close(org.abdat.syncboard.session.application.CloseCode.NORMAL)
        h.advance(500)
        assertNull(h.host.assetAccess(token))
    }

    @Test
    fun `drawer downloads the secret picture`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val secretBytes = png(42)
        val secretAsset = host.assets.put(secretBytes, MediaType.Png)
        var hostedGameRef: HostedGame? = null
        val hosted = host.hostGame { game ->
            hostedGameRef = game
            object : HostGameHooks {
                override fun admitted(peer: Peer) {}
                override fun left(peerId: PeerId) {}
                override fun removed(peerId: PeerId) {}
                override fun received(from: Peer, message: GameMessage) {}
            }
        }.getOrThrow()

        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        bed.advance(500)

        assertFalse(student.assets.has(secretAsset))

        val secretMsg = GameMessage.Secret(
            round = 1,
            name = "Cat",
            picture = ObjectPicture.Asset(secretAsset),
        )
        val me = student.sessions.observeBoardSession(joined.id).first().localPeerId
        hostedGameRef?.send(me, secretMsg)

        awaitUntil(bed, "the drawer downloads the secret picture") {
            student.assets.has(secretAsset)
        }
        assertTrue(student.assets.has(secretAsset))
        assertTrue(bed.assetLog.any { it.startsWith("get phone") && it.contains(secretAsset.value.take(8)) })
    }
}
