package org.abdat.syncboard.board.application

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.domain.Asset
import org.abdat.syncboard.board.domain.BoardFile
import org.abdat.syncboard.board.domain.BoardFileError
import org.abdat.syncboard.board.domain.FileLimits
import org.abdat.syncboard.board.domain.assetId
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.BoardId

/**
 * Anti-corruption layer for `.syncboard` files. [import] checks characters → syntax → meaning
 * (domain_design §9.3); the size check happens before, in [ImportBoardUseCase].
 */
interface BoardFileCodec {
    fun export(file: BoardFile): ByteArray

    /** Fails with a [BoardFileError]. */
    fun import(bytes: ByteArray): Result<BoardFile>
}

/** A file the user picked. Lets the size be checked before a single byte is read. */
interface BoardFileSource {
    val sizeBytes: Long
    suspend fun readBytes(): ByteArray
}

/** A board encoded for saving or sharing. */
class ExportedBoard(val fileName: String, val bytes: ByteArray)

/** Imports a `.syncboard` file as a new board (REQ-3.9.4). Fails with a [BoardFileError]. */
class ImportBoardUseCase(
    private val codec: BoardFileCodec,
    private val library: BoardLibrary,
    private val limits: FileLimits = FileLimits(),
    /** Decoding a large file is CPU work; tests pass their own dispatcher. */
    private val cpu: CoroutineDispatcher = Dispatchers.Default,
    /** Where the file's images and sounds go; null on builds without media, which refuse them. */
    private val assets: AssetStore? = null,
) {
    suspend operator fun invoke(source: BoardFileSource): Result<BoardId> {
        if (source.sizeBytes !in 0..limits.maxBytes) return Result.failure(BoardFileError.TooLarge())
        val bytes = try {
            source.readBytes()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.failure(BoardFileError.Unreadable())
        }
        // The reported size can be wrong (a file that grew); never decode more than the limit.
        if (bytes.size > limits.maxBytes) return Result.failure(BoardFileError.TooLarge())
        val file = withContext(cpu) { codec.import(bytes) }.getOrElse { return Result.failure(it) }
        if (file.assets.isNotEmpty()) {
            val store = assets ?: return Result.failure(BoardFileError.InvalidContent())
            // Assets first, so no saved item ever points at a missing asset (board-assets spec).
            file.assets.forEach { store.put(it.bytes, it.type) }
        }
        return Result.success(library.importBoard(file.title, file.items))
    }
}

/** Encodes a board, including its unsaved edits, as a `.syncboard` file. Null if the board is gone. */
class ExportBoardUseCase(
    private val codec: BoardFileCodec,
    private val library: BoardLibrary,
    private val cpu: CoroutineDispatcher = Dispatchers.Default,
    private val assets: AssetStore? = null,
) {
    /**
     * A media item whose asset this device does not hold (a student who never fetched it) is left
     * out, since the file must carry every asset its items use.
     */
    suspend operator fun invoke(id: BoardId): ExportedBoard? {
        val board = library.content(id) ?: return null
        val held = LinkedHashMap<AssetId, Asset>()
        for (asset in board.items.mapNotNullTo(LinkedHashSet()) { it.assetId }) {
            assets?.get(asset)?.let { held[asset] = it }
        }
        val items = board.items.filter { item -> item.assetId.let { it == null || it in held } }
        val bytes = withContext(cpu) { codec.export(BoardFile(board.title, items, held.values.toList())) }
        return ExportedBoard(fileName(board.title.value), bytes)
    }

    companion object {
        const val EXTENSION = "syncboard"

        /** The title with anything outside `A–Z a–z 0–9 space _ -` replaced, so every OS accepts it. */
        fun fileName(title: String): String =
            title.map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == ' ' || it == '_' || it == '-') it else '_' }
                .joinToString("") + ".$EXTENSION"
    }
}
