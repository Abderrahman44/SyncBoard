package org.abdat.syncboard.board.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.app.di.SAMPLE_BOARD
import org.abdat.syncboard.board.application.BoardFileSource
import org.abdat.syncboard.board.application.ImportBoardUseCase
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.LatexFormula

/**
 * The first-launch sample (redesign-home-blocks D8) is a bundled `.syncboard` file opened through
 * the normal import, so a board-format change that breaks it must fail here, not on a judge's phone.
 */
class SampleBoardTest {

    private val bytes = File("src/commonMain/composeResources/$SAMPLE_BOARD").readBytes()

    @Test
    fun `the bundled sample decodes with a formula and a graph`() {
        val file = JsonBoardFileCodec().import(bytes).getOrThrow()
        assertTrue(file.items.any { it is LatexFormula }, "the sample needs a formula")
        assertTrue(file.items.any { it is FunctionGraph }, "the sample needs a graph")
    }

    @Test
    fun `the bundled sample imports into the library`() = runTest {
        val boards = InMemoryBoardRepository(now = { 0L })
        val source = object : BoardFileSource {
            override val sizeBytes: Long get() = bytes.size.toLong()
            override suspend fun readBytes(): ByteArray = bytes
        }
        val id = ImportBoardUseCase(JsonBoardFileCodec(), boards).invoke(source).getOrThrow()
        assertTrue(boards.observeBoards().first().any { it.id == id && it.title.value == "Kinematics lab (sample)" })
    }
}
