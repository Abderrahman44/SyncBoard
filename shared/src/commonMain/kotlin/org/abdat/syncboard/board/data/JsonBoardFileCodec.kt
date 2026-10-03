package org.abdat.syncboard.board.data

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import org.abdat.syncboard.board.application.BoardFileCodec
import org.abdat.syncboard.board.domain.BoardFile
import org.abdat.syncboard.board.domain.BoardFileError
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.session.domain.SessionLimits

/** The `.syncboard` file format: the same item DTOs as storage, wrapped with a header. */
@Serializable
class BoardFileDto(
    val format: String,
    val schemaVersion: Long,
    val title: String,
    val items: List<ItemDto>,
)

/** Read first, so a newer file is reported as newer instead of as unreadable items. */
@Serializable
private class BoardFileHeaderDto(val format: String, val schemaVersion: Long)

class JsonBoardFileCodec(
    private val mapper: ItemMapper = ItemMapper(),
    private val limits: BoardLimits = BoardLimits(),
    private val maxJsonDepth: Int = SessionLimits().maxJsonDepth,
) : BoardFileCodec {

    override fun export(file: BoardFile): ByteArray {
        val dto = BoardFileDto(FORMAT, BOARD_SCHEMA_VERSION, file.title.value, file.items.map(mapper::toDto))
        return StorageJson.encodeToString(BoardFileDto.serializer(), dto).encodeToByteArray()
    }

    override fun import(bytes: ByteArray): Result<BoardFile> {
        // Characters: strict UTF-8, then a bounded nesting depth.
        val text = try {
            bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("﻿")
        } catch (_: CharacterCodingException) {
            return unreadable()
        }
        if (!jsonDepthWithin(text, maxJsonDepth)) return unreadable()

        // Syntax: a SyncBoard file this build can read.
        val header = decode(text, BoardFileHeaderDto.serializer()) ?: return unreadable()
        if (header.format != FORMAT) return unreadable()
        if (header.schemaVersion > BOARD_SCHEMA_VERSION) return Result.failure(BoardFileError.NewerVersion())
        val dto = decode(text, BoardFileDto.serializer()) ?: return unreadable()

        // Meaning: every item through the storage mapper; one bad item fails the whole file.
        if (dto.items.size > limits.maxItems) return invalid()
        val items = ArrayList<CanvasItem>(dto.items.size)
        for (item in dto.items) items += mapper.toItem(item).getOrElse { return invalid() }
        val title = BoardTitle.parse(dto.title).getOrDefault(BoardTitle.UNTITLED)
        return Result.success(BoardFile(title, items))
    }

    private fun <T> decode(text: String, serializer: kotlinx.serialization.KSerializer<T>): T? = try {
        StorageJson.decodeFromString(serializer, text)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun unreadable() = Result.failure<BoardFile>(BoardFileError.Unreadable())

    private fun invalid() = Result.failure<BoardFile>(BoardFileError.InvalidContent())

    companion object {
        const val FORMAT = "syncboard"
    }
}

/**
 * True when no object or array in [text] nests deeper than [max]. A linear scan that skips
 * strings, run before decoding so a hostile file can't exhaust the decoder.
 */
internal fun jsonDepthWithin(text: String, max: Int): Boolean {
    var depth = 0
    var inString = false
    var escaped = false
    for (c in text) {
        if (inString) {
            when {
                escaped -> escaped = false
                c == '\\' -> escaped = true
                c == '"' -> inString = false
            }
            continue
        }
        when (c) {
            '"' -> inString = true
            '{', '[' -> if (++depth > max) return false
            '}', ']' -> depth--
        }
    }
    return true
}
