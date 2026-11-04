package org.abdat.syncboard.assistant.data

import kotlin.test.Test
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.abdat.syncboard.assistant.application.ActiveBoard
import org.abdat.syncboard.assistant.application.AiEditJournal
import org.abdat.syncboard.assistant.application.AiGuard
import org.abdat.syncboard.assistant.application.BoardTools
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.assistant.domain.McpToken
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.latex.application.ValidateLatexUseCase

/**
 * A real MCP server for checking clients by hand (S7, tasks 1.3 and 7.3); skipped unless
 * `SYNCBOARD_MCP_HARNESS_SECONDS` is set. Example:
 *
 *     SYNCBOARD_MCP_HARNESS_SECONDS=300 SYNCBOARD_MCP_HARNESS_TOKEN=secret \
 *       ./gradlew :shared:jvmTest --tests '*McpManualHarnessTest*'
 *
 * It serves an in-memory board on 127.0.0.1:7781 (or `SYNCBOARD_MCP_HARNESS_PORT`) and prints
 * the board's items when it stops.
 *
 * To check the stdio bridge (mcp-stdio-bridge spec) against it, point a client at the packaged launcher
 * from `./gradlew :desktopApp:createDistributable` with `--mcp-stdio --port 7781` and
 * `SYNCBOARD_MCP_TOKEN=harness-token`. Starting the client before the harness shows only
 * `syncboard_status`; the board tools appear within 5 s of starting the harness.
 */
class McpManualHarnessTest {

    @Test
    fun `serve a board to real clients`() = runBlocking {
        val seconds = System.getenv("SYNCBOARD_MCP_HARNESS_SECONDS")?.toLongOrNull() ?: return@runBlocking
        val token = System.getenv("SYNCBOARD_MCP_HARNESS_TOKEN") ?: "harness-token"
        val port = System.getenv("SYNCBOARD_MCP_HARNESS_PORT")?.toIntOrNull() ?: 7781
        val board = BoardId("harness")
        val boards = InMemoryBoardRepository(now = System::currentTimeMillis, seed = false)
        val policy = AiPolicy()
        val tools = BoardTools(
            targets = { ActiveBoard.Target(board, EditContext(board, canEdit = true), live = false, null, Bounds(0f, 0f, 1200f, 700f)) },
            observeBoard = ObserveBoardUseCase(boards),
            addItem = AddItemUseCase(boards),
            updateItem = UpdateItemUseCase(boards),
            deleteItem = DeleteItemUseCase(boards),
            validateLatex = ValidateLatexUseCase(),
            parseExpression = ParseExpressionUseCase(),
            measurer = JvmItemMeasurer(),
            guard = AiGuard(policy, System::currentTimeMillis),
            journal = AiEditJournal(policy, System::currentTimeMillis),
            policy = policy,
        )
        val server = McpBoardServer(tools, version = "harness", now = System::currentTimeMillis, log = ::println)
        server.start(port, McpToken.hash(token))
        println("HARNESS ${server.state.value}")
        delay(seconds * 1000)
        println("HARNESS last call: ${server.lastCall.value}")
        boards.observeBoard(board).first().items.forEach { println("HARNESS item: $it") }
        server.stop()
    }
}
