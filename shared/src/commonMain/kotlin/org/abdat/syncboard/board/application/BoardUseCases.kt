package org.abdat.syncboard.board.application

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.assetId
import org.abdat.syncboard.board.domain.check
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point

/** Who edits which board. Every mutation checks [canEdit] so read-only students cannot write. */
data class EditContext(val boardId: BoardId, val canEdit: Boolean)

private fun readOnly() = Result.failure<Nothing>(BoardError.ReadOnly())

class ObserveBoardsUseCase(private val boards: BoardRepository) {
    operator fun invoke(): Flow<List<BoardSummary>> = boards.observeBoards()
}

class ObserveBoardUseCase(private val boards: BoardRepository) {
    operator fun invoke(boardId: BoardId): Flow<BoardContent> = boards.observeBoard(boardId)
}

class CreateBoardUseCase(private val boards: BoardRepository) {
    suspend operator fun invoke(title: BoardTitle = BoardTitle.UNTITLED): BoardId = boards.createBoard(title)
}

/**
 * Adds a new item; the id is assigned here so callers never invent ids. A media item needs its
 * asset in [assets] and must keep the board's distinct media within its budget (domain-limits spec).
 */
class AddItemUseCase(
    private val boards: BoardRepository,
    private val limits: BoardLimits = BoardLimits(),
    private val assets: AssetStore? = null,
    private val assetLimits: AssetLimits = AssetLimits(),
) {
    suspend operator fun invoke(context: EditContext, build: (ItemId) -> CanvasItem): Result<BoardEdit.Added> {
        if (!context.canEdit) return readOnly()
        val item = build(boards.newItemId())
        limits.check(item)?.let { return Result.failure(it) }
        val items = boards.observeBoard(context.boardId).first().items
        if (items.size >= limits.maxItems) {
            return Result.failure(BoardError.TooLarge(BoardError.TooLarge.Limit.Items))
        }
        item.assetId?.let { asset -> checkMedia(asset, items)?.let { return Result.failure(it) } }
        boards.upsert(context.boardId, item)
        return Result.success(BoardEdit.Added(item))
    }

    /** Distinct assets count once, so a duplicate of a picture already on the board is free. */
    private suspend fun checkMedia(asset: AssetId, items: List<CanvasItem>): BoardError? {
        val store = assets ?: return BoardError.MissingAsset()
        if (!store.has(asset)) return BoardError.MissingAsset()
        val distinct = items.mapNotNullTo(HashSet()) { it.assetId } + asset
        val total = store.sizes(distinct).values.sum()
        return if (total > assetLimits.maxBoardAssetBytes) BoardError.TooLarge(BoardError.TooLarge.Limit.BoardAssets) else null
    }
}

/**
 * Replaces an item that is on the board. An item that is gone (someone else deleted it, for
 * example mid-drag) is left gone: the update is skipped, so a drag never brings it back.
 */
class UpdateItemUseCase(
    private val boards: BoardRepository,
    private val limits: BoardLimits = BoardLimits(),
    /** Set on the host only: a student's update must not point at an asset the host lacks. */
    private val assets: AssetStore? = null,
) {
    suspend operator fun invoke(context: EditContext, item: CanvasItem): Result<Unit> {
        if (!context.canEdit) return readOnly()
        limits.check(item)?.let { return Result.failure(it) }
        if (assets != null && item.assetId?.let { assets.has(it) } == false) return Result.failure(BoardError.MissingAsset())
        if (boards.observeBoard(context.boardId).first().items.none { it.id == item.id }) return Result.success(Unit)
        boards.upsert(context.boardId, item)
        return Result.success(Unit)
    }
}

class DeleteItemUseCase(private val boards: BoardRepository) {
    suspend operator fun invoke(context: EditContext, itemId: ItemId): Result<BoardEdit.Removed?> {
        if (!context.canEdit) return readOnly()
        val removed = boards.remove(context.boardId, itemId)
        return Result.success(removed?.let { BoardEdit.Removed(it.item, it.index) })
    }
}

class DuplicateItemUseCase(private val addItem: AddItemUseCase) {
    suspend operator fun invoke(context: EditContext, item: CanvasItem, offset: Float = 24f): Result<BoardEdit.Added> =
        addItem(context) { id -> item.translate(offset, offset).withId(id) }
}

class ReorderItemUseCase(private val boards: BoardRepository) {
    suspend operator fun invoke(context: EditContext, itemId: ItemId, toFront: Boolean): Result<Unit> {
        if (!context.canEdit) return readOnly()
        boards.moveToEdge(context.boardId, itemId, toFront)
        return Result.success(Unit)
    }
}

/** Object eraser: removes every item whose bounds the eraser path touches, as one undo step. */
class EraseItemsUseCase(private val boards: BoardRepository) {
    suspend operator fun invoke(
        context: EditContext,
        items: List<CanvasItem>,
        path: List<Point>,
        radius: Float,
    ): Result<BoardEdit.Batch?> {
        if (!context.canEdit) return readOnly()
        val hit = items.filter { item -> path.any { it in item.bounds.inflate(radius) } }
        val removed = hit.mapNotNull { boards.remove(context.boardId, it.id) }
            .sortedBy { it.index }
            .map { BoardEdit.Removed(it.item, it.index) }
        return Result.success(if (removed.isEmpty()) null else BoardEdit.Batch(removed))
    }
}

/**
 * Applies the inverse (undo) or the original (redo) of a recorded [BoardEdit].
 *
 * Skip rule (domain_design §5.5): a part is applied only where the board still matches the state
 * the edit (or the undo) left, so undo never overwrites a change someone else made since. Skipped
 * parts are not errors.
 */
class ApplyEditUseCase(private val boards: BoardRepository) {

    suspend fun undo(context: EditContext, edit: BoardEdit): Result<Unit> {
        if (!context.canEdit) return readOnly()
        undo(context.boardId, edit, snapshot(context.boardId))
        return Result.success(Unit)
    }

    suspend fun redo(context: EditContext, edit: BoardEdit): Result<Unit> {
        if (!context.canEdit) return readOnly()
        redo(context.boardId, edit, snapshot(context.boardId))
        return Result.success(Unit)
    }

    /** The board's items by id, read once and kept up to date as the parts of a batch apply. */
    private suspend fun snapshot(boardId: BoardId): MutableMap<ItemId, CanvasItem> =
        boards.observeBoard(boardId).first().items.associateByTo(mutableMapOf()) { it.id }

    private suspend fun undo(boardId: BoardId, edit: BoardEdit, current: MutableMap<ItemId, CanvasItem>) {
        when (edit) {
            is BoardEdit.Added -> if (edit.item.id in current) {
                boards.remove(boardId, edit.item.id)
                current.remove(edit.item.id)
            }
            is BoardEdit.Removed -> if (edit.item.id !in current) {
                boards.insert(boardId, edit.item, edit.index)
                current[edit.item.id] = edit.item
            }
            is BoardEdit.Changed -> if (current[edit.after.id] == edit.after) {
                boards.upsert(boardId, edit.before)
                current[edit.before.id] = edit.before
            }
            is BoardEdit.Batch -> edit.edits.asReversed().forEach { undo(boardId, it, current) }
        }
    }

    private suspend fun redo(boardId: BoardId, edit: BoardEdit, current: MutableMap<ItemId, CanvasItem>) {
        when (edit) {
            is BoardEdit.Added -> if (edit.item.id !in current) {
                boards.upsert(boardId, edit.item)
                current[edit.item.id] = edit.item
            }
            is BoardEdit.Removed -> if (edit.item.id in current) {
                boards.remove(boardId, edit.item.id)
                current.remove(edit.item.id)
            }
            is BoardEdit.Changed -> if (current[edit.before.id] == edit.before) {
                boards.upsert(boardId, edit.after)
                current[edit.after.id] = edit.after
            }
            is BoardEdit.Batch -> edit.edits.forEach { redo(boardId, it, current) }
        }
    }
}
