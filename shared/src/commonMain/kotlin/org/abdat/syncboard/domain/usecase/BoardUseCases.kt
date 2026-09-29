package org.abdat.syncboard.domain.usecase

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.domain.history.BoardEdit
import org.abdat.syncboard.domain.model.BoardContent
import org.abdat.syncboard.domain.model.BoardId
import org.abdat.syncboard.domain.model.BoardSummary
import org.abdat.syncboard.domain.model.CanvasItem
import org.abdat.syncboard.domain.model.ItemId
import org.abdat.syncboard.domain.model.Point
import org.abdat.syncboard.domain.model.SyncBoardError
import org.abdat.syncboard.domain.repository.BoardRepository

/** Who edits which board. Every mutation checks [canEdit] so read-only students cannot write. */
data class EditContext(val boardId: BoardId, val canEdit: Boolean)

private fun readOnly() = Result.failure<Nothing>(SyncBoardError.ReadOnly())

class ObserveBoardsUseCase(private val boards: BoardRepository) {
    operator fun invoke(): Flow<List<BoardSummary>> = boards.observeBoards()
}

class ObserveBoardUseCase(private val boards: BoardRepository) {
    operator fun invoke(boardId: BoardId): Flow<BoardContent> = boards.observeBoard(boardId)
}

class CreateBoardUseCase(private val boards: BoardRepository) {
    suspend operator fun invoke(title: String = "Untitled board"): BoardId = boards.createBoard(title.ifBlank { "Untitled board" })
}

/** Adds a new item; the id is assigned here so callers never invent ids. */
class AddItemUseCase(private val boards: BoardRepository) {
    suspend operator fun invoke(context: EditContext, build: (ItemId) -> CanvasItem): Result<BoardEdit.Added> {
        if (!context.canEdit) return readOnly()
        val item = build(boards.newItemId())
        boards.upsert(context.boardId, item)
        return Result.success(BoardEdit.Added(item))
    }
}

class UpdateItemUseCase(private val boards: BoardRepository) {
    suspend operator fun invoke(context: EditContext, item: CanvasItem): Result<Unit> {
        if (!context.canEdit) return readOnly()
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

/** Applies the inverse (undo) or the original (redo) of a recorded [BoardEdit]. */
class ApplyEditUseCase(private val boards: BoardRepository) {

    suspend fun undo(context: EditContext, edit: BoardEdit): Result<Unit> {
        if (!context.canEdit) return readOnly()
        when (edit) {
            is BoardEdit.Added -> boards.remove(context.boardId, edit.item.id)
            is BoardEdit.Removed -> boards.insert(context.boardId, edit.item, edit.index)
            is BoardEdit.Changed -> boards.upsert(context.boardId, edit.before)
            is BoardEdit.Batch -> edit.edits.asReversed().forEach { undo(context, it) }
        }
        return Result.success(Unit)
    }

    suspend fun redo(context: EditContext, edit: BoardEdit): Result<Unit> {
        if (!context.canEdit) return readOnly()
        when (edit) {
            is BoardEdit.Added -> boards.upsert(context.boardId, edit.item)
            is BoardEdit.Removed -> boards.remove(context.boardId, edit.item.id)
            is BoardEdit.Changed -> boards.upsert(context.boardId, edit.after)
            is BoardEdit.Batch -> edit.edits.forEach { redo(context, it) }
        }
        return Result.success(Unit)
    }
}
