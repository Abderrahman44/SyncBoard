package org.abdat.syncboard.domain.repository

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.domain.model.BoardContent
import org.abdat.syncboard.domain.model.BoardId
import org.abdat.syncboard.domain.model.BoardSession
import org.abdat.syncboard.domain.model.BoardSummary
import org.abdat.syncboard.domain.model.CanvasItem
import org.abdat.syncboard.domain.model.HostAddress
import org.abdat.syncboard.domain.model.IndexedItem
import org.abdat.syncboard.domain.model.ItemId
import org.abdat.syncboard.domain.model.LocalDevice
import org.abdat.syncboard.domain.model.NearbySessions
import org.abdat.syncboard.domain.model.PeerId
import org.abdat.syncboard.domain.model.Session
import org.abdat.syncboard.domain.model.SessionId

/*
 * Ports of the domain layer. The data layer provides the adapters: in-memory fakes today,
 * then mDNS discovery, a Ktor host/client and Room persistence in later changes.
 */

/** mDNS discovery of `_whiteboard._tcp` services (SRS REQ-3.1.2, REQ-3.1.3). */
interface DiscoveryRepository {
    fun nearbySessions(): Flow<NearbySessions>
}

interface DeviceRepository {
    fun localDevice(): LocalDevice
}

/** Hosting, joining and observing a LAN session (SRS §3.1, §3.4). */
interface SessionRepository {
    suspend fun host(name: String, studentsCanDraw: Boolean, boardId: BoardId): Result<Session>
    suspend fun join(sessionId: SessionId): Result<Session>
    suspend fun joinByAddress(address: HostAddress): Result<Session>
    fun observeBoardSession(sessionId: SessionId): Flow<BoardSession>
    suspend fun setPeerCanDraw(sessionId: SessionId, peerId: PeerId, canDraw: Boolean)
    suspend fun leave(sessionId: SessionId)
}

/** Local board storage; every mutation becomes a delta for sync once networking lands. */
interface BoardRepository {
    fun observeBoards(): Flow<List<BoardSummary>>
    fun observeBoard(boardId: BoardId): Flow<BoardContent>
    suspend fun createBoard(title: String): BoardId
    fun newItemId(): ItemId
    suspend fun upsert(boardId: BoardId, item: CanvasItem)
    suspend fun insert(boardId: BoardId, item: CanvasItem, index: Int)
    suspend fun remove(boardId: BoardId, itemId: ItemId): IndexedItem?
    suspend fun moveToEdge(boardId: BoardId, itemId: ItemId, toFront: Boolean)
}
