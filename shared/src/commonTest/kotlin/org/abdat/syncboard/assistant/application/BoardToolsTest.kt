package org.abdat.syncboard.assistant.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.assistant.domain.ItemSpec
import org.abdat.syncboard.assistant.domain.ToolResult
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.TestItems
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.latex.application.ValidateLatexUseCase

/** Board tools against an in-memory board (board-tools spec scenarios, task 3.9). */
class BoardToolsTest {

    private var clock = 0L
    private val board = BoardId("b")
    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private var target: ActiveBoard.Target? = ActiveBoard.Target(board, EditContext(board, canEdit = true), live = false, null, null)
    private val policy = AiPolicy()
    private val guard = AiGuard(policy) { clock }
    private val journal = AiEditJournal(policy) { clock }

    private fun tools(limits: BoardLimits = BoardLimits()) = BoardTools(
        targets = { target },
        observeBoard = ObserveBoardUseCase(boards),
        addItem = AddItemUseCase(boards, limits),
        updateItem = UpdateItemUseCase(boards),
        deleteItem = DeleteItemUseCase(boards),
        validateLatex = ValidateLatexUseCase(),
        parseExpression = ParseExpressionUseCase(),
        measurer = ItemMeasurer.Estimating,
        guard = guard,
        journal = journal,
        policy = policy,
    )

    private val tools = tools()

    private suspend fun items(): List<CanvasItem> = boards.observeBoard(board).first().items

    private fun TestScope.journaled(): List<AiEdit> {
        val edits = mutableListOf<AiEdit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { journal.edits.toList(edits) }
        return edits
    }

    private fun text(s: String = "hello", x: Double = 0.0) = ItemSpec.Text(s, x, 0.0)

    private fun assertError(result: ToolResult, vararg parts: String) {
        assertTrue(result.isError, "expected an error, got: ${result.text}")
        parts.forEach { assertTrue(it in result.text, "\"$it\" missing from: ${result.text}") }
    }

    // Target board

    @Test
    fun `with nothing open every tool says to open a board`() = runTest {
        target = null
        assertError(tools.getBoard(), "Open a board first")
        assertError(tools.add(text()), "Open a board first")
        assertError(tools.deleteItem("x"), "Open a board first")
        assertEquals(emptyList(), items())
    }

    @Test
    fun `a read-only student cannot add`() = runTest {
        target = target!!.copy(context = EditContext(board, canEdit = false))
        assertError(tools.add(ItemSpec.Shape("Arrow", 0.0, 0.0, 10.0, 10.0)), "You can't draw on this board right now")
        assertEquals(emptyList(), items())
    }

    // Board summary

    @Test
    fun `get_board summarises ink and never sends points`() = runTest {
        repeat(3) { boards.upsert(board, TestItems.stroke("s$it", points = 50)) }
        val json = tools.getBoard().text
        assertTrue("\"ink\":{\"strokes\":3" in json, json)
        assertFalse("points" in json)
    }

    // Adding items

    @Test
    fun `add_latex puts the formula top-left at the given point`() = runTest {
        val result = tools.add(ItemSpec.Latex("\\frac{a}{b}", 100.0, 200.0))
        val formula = assertIs<LatexFormula>(items().single())
        assertFalse(result.isError)
        assertEquals("\\frac{a}{b}", formula.source)
        assertEquals(100f, formula.bounds.left)
        assertEquals(200f, formula.bounds.top)
        assertTrue(formula.id.value in result.text)
    }

    @Test
    fun `add_graph adds one graph with both curves and a fitted y range`() = runTest {
        tools.add(ItemSpec.Graph(listOf(ItemSpec.Graph.Curve("x^2"), ItemSpec.Graph.Curve("sin(x)")), 0.0, 0.0))
        val graph = assertIs<FunctionGraph>(items().single())
        assertEquals(listOf("x^2", "sin(x)"), graph.curves.map { it.source })
        assertEquals(listOf(InkColor.Red, InkColor.Blue), graph.curves.map { it.ink })
        assertTrue(graph.viewport.yMax > 90.0 && graph.viewport.yMin < 0.0, "${graph.viewport}")
    }

    @Test
    fun `add_text keeps the font size and color`() = runTest {
        tools.add(ItemSpec.Text("Homework", 5.0, 6.0, fontSize = 32.0, color = "blue"))
        val item = assertIs<TextItem>(items().single())
        assertEquals(32f, item.fontSize)
        assertEquals(InkColor.Blue, item.ink)
    }

    // Invalid input is an error result

    @Test
    fun `a curve written as y = x^2 is refused with the parser's position`() = runTest {
        val result = tools.add(ItemSpec.Graph(listOf(ItemSpec.Graph.Curve("y = x^2")), 0.0, 0.0))
        assertError(result, "curve 1", "Unknown name", "position 1", "x^2")
        assertEquals(emptyList(), items())
    }

    @Test
    fun `an unknown shape lists the allowed kinds`() = runTest {
        assertError(tools.add(ItemSpec.Shape("Star", 0.0, 0.0, 1.0, 1.0)), "Rectangle", "Ellipse", "Triangle", "Line", "Arrow", "Cube")
    }

    @Test
    fun `invalid LaTeX and coordinates change nothing`() = runTest {
        assertError(tools.add(ItemSpec.Latex("\\frac{a}{b", 0.0, 0.0)), "Invalid LaTeX", "closing brace")
        assertError(tools.add(ItemSpec.Text("t", Double.NaN, 0.0)), "Coordinates")
        assertError(tools.add(ItemSpec.Text("t", 1e9, 0.0)), "Coordinates")
        assertEquals(emptyList(), items())
    }

    // Several items in one call

    @Test
    fun `add_items adds nothing when one item is invalid`() = runTest {
        val result = tools.addItems(listOf(text("a"), ItemSpec.Latex("\\sqrt{", 0.0, 0.0), text("c")))
        assertError(result, "item 2", "Nothing was added")
        assertEquals(emptyList(), items())
    }

    @Test
    fun `add_items refuses more than 50 items`() = runTest {
        assertError(tools.addItems(List(51) { text("t$it") }), "1 to 50")
        assertError(tools.addItems(emptyList()), "1 to 50")
        assertEquals(emptyList(), items())
    }

    @Test
    fun `add_items adds in order as one undo step`() = runTest {
        val edits = journaled()
        tools.addItems(listOf(text("a"), ItemSpec.Latex("x^2", 0.0, 50.0), ItemSpec.Shape("Arrow", 0.0, 0.0, 9.0, 9.0)))
        assertEquals(listOf("TextItem", "LatexFormula", "ShapeItem"), items().map { it::class.simpleName })
        val batch = assertIs<BoardEdit.Batch>(edits.single().edit)
        assertEquals(3, batch.edits.size)
    }

    @Test
    fun `add_items removes what it added when the board fills up part-way`() = runTest {
        val small = tools(BoardLimits(maxItems = 2))
        assertError(small.addItems(listOf(text("a"), text("b"), text("c"))), "item 3", "full", "Nothing was added")
        assertEquals(emptyList(), items())
    }

    // The AI moves and deletes only its own items

    @Test
    fun `the AI can delete and move its own items`() = runTest {
        tools.add(text("mine"))
        val id = items().single().id.value
        assertFalse(tools.moveItem(id, 10.0, 5.0).isError)
        assertEquals(10f, items().single().bounds.left)
        assertFalse(tools.deleteItem(id).isError)
        assertEquals(emptyList(), items())
    }

    @Test
    fun `the teacher's ink is protected`() = runTest {
        boards.upsert(board, TestItems.stroke("teacher"))
        assertError(tools.deleteItem("teacher"), "Only items added by the AI")
        assertError(tools.moveItem("teacher", 1.0, 1.0), "Only items added by the AI")
        assertEquals(listOf("teacher"), items().map { it.id.value })
        assertError(tools.deleteItem("nope"), "No item with id nope")
    }

    // AI call rate

    @Test
    fun `a runaway agent is limited to 30 edits a minute`() = runTest {
        val results = List(40) { tools.add(text("t$it")) }
        assertEquals(30, results.count { !it.isError })
        assertError(results.last(), "Too many board edits", "wait 60 s")
        assertEquals(30, items().size)
        clock = 60_000
        assertFalse(tools.add(text("later")).isError)
        assertFalse(tools.getBoard().isError)
    }

    // Undo journal

    @Test
    fun `each add and delete is journaled for the open board`() = runTest {
        val edits = journaled()
        tools.add(ItemSpec.Shape("Ellipse", 0.0, 0.0, 5.0, 5.0))
        val shape = assertIs<ShapeItem>(items().single())
        assertEquals(ShapeKind.Ellipse, shape.kind)
        tools.deleteItem(shape.id.value)
        assertEquals(listOf("Added", "Removed"), edits.map { it.edit::class.simpleName })
        assertTrue(edits.all { it.boardId == board })
    }
}
