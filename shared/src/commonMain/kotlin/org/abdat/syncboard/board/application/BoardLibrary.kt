package org.abdat.syncboard.board.application

import kotlinx.coroutines.flow.first
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.assetId
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.BoardId

/** Library management beyond [BoardRepository.observeBoards] (REQ-3.9.2). */
interface BoardLibrary {
    suspend fun rename(id: BoardId, title: BoardTitle)

    /** Copies the board with fresh item ids, under [title]. Returns the new board's id. */
    suspend fun duplicate(id: BoardId, title: BoardTitle): BoardId

    /** Removes the board, its items and any unsaved edits. The UI confirms first. */
    suspend fun delete(id: BoardId)

    /** The board as the user sees it now, including unsaved edits; null if it doesn't exist. */
    suspend fun content(id: BoardId): BoardContent?

    /** Stores a new board with a new id and fresh item ids, in one write. */
    suspend fun importBoard(title: BoardTitle, items: List<CanvasItem>): BoardId
}

/**
 * Saves board edits in the background (REQ-3.9.1). The repository reports each changed board;
 * the coordinator decides when to write. [flushNow] writes everything pending immediately.
 */
interface AutosaveCoordinator {
    fun onChanged(boardId: BoardId)
    suspend fun flushNow()
}

/** Writes every unsaved edit now: on background, board close, session end and window close. */
class FlushBoardsUseCase(private val autosave: AutosaveCoordinator) {
    suspend operator fun invoke() = autosave.flushNow()
}

/** Fails with [org.abdat.syncboard.kernel.InvalidText] when [rawTitle] breaks the title rules. */
class RenameBoardUseCase(private val library: BoardLibrary) {
    suspend operator fun invoke(id: BoardId, rawTitle: String): Result<BoardTitle> {
        val title = BoardTitle.parse(rawTitle).getOrElse { return Result.failure(it) }
        library.rename(id, title)
        return Result.success(title)
    }
}

class DuplicateBoardUseCase(private val library: BoardLibrary) {
    suspend operator fun invoke(id: BoardId, title: BoardTitle): BoardId = library.duplicate(id, title)
}

/** Deletes a board, then the images and sounds no other board uses (board-assets spec). */
class DeleteBoardUseCase(
    private val library: BoardLibrary,
    private val collectAssets: CollectUnusedAssetsUseCase? = null,
) {
    suspend operator fun invoke(id: BoardId) {
        library.delete(id)
        collectAssets?.invoke()
    }
}

/**
 * Deletes every asset that no item on any board on this device references. Run only at app start
 * and after a board is deleted, never while a board is open, so undo can always bring back a
 * deleted picture with its asset (board-assets spec).
 */
class CollectUnusedAssetsUseCase(
    private val boards: BoardRepository,
    private val library: BoardLibrary,
    private val assets: AssetStore,
    private val decks: DeckAssets? = null,
) {
    suspend operator fun invoke(): Int {
        val referenced = HashSet<AssetId>()
        for (summary in boards.observeBoards().first()) {
            library.content(summary.id)?.items?.mapNotNullTo(referenced) { it.assetId }
        }
        decks?.referenced()?.let { referenced.addAll(it) }
        return assets.retainOnly(referenced)
    }
}
