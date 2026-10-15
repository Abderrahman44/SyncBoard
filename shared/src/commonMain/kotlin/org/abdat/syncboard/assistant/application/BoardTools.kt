package org.abdat.syncboard.assistant.application

import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.assistant.domain.Box
import org.abdat.syncboard.assistant.domain.BoardView
import org.abdat.syncboard.assistant.domain.ItemSpec
import org.abdat.syncboard.assistant.domain.ToolResult
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.GraphCurve
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.grapher.domain.MathExpression
import org.abdat.syncboard.grapher.domain.ParseResult
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.TextRules
import org.abdat.syncboard.latex.application.ValidateLatexUseCase

/** Where board tools act; [ActiveBoard] in the app, a lambda in tests. */
fun interface BoardTargets {
    fun target(): ActiveBoard.Target?
}

/**
 * The board as an AI agent may see and change it (board-tools spec). Independent of MCP: the MCP
 * adapter maps JSON onto these calls, and an in-app agent could call them directly (design D2).
 *
 * Every edit goes through the board use cases, so limits, read-only, sync and saving apply as for
 * a human edit. Edit calls run one at a time under [lock], which keeps the rate limit, the
 * all-or-nothing `add_items` and the undo grouping simple.
 */
class BoardTools(
    private val targets: BoardTargets,
    private val observeBoard: ObserveBoardUseCase,
    private val addItem: AddItemUseCase,
    private val updateItem: UpdateItemUseCase,
    private val deleteItem: DeleteItemUseCase,
    private val validateLatex: ValidateLatexUseCase,
    private val parseExpression: ParseExpressionUseCase,
    private val measurer: ItemMeasurer,
    private val guard: AiGuard,
    private val journal: AiEditJournal,
    private val policy: AiPolicy = AiPolicy(),
    private val limits: BoardLimits = BoardLimits(),
) {

    private val lock = Mutex()

    suspend fun getBoard(): ToolResult {
        val target = targets.target() ?: return ToolResult.error(AiWording.NO_TARGET)
        val content = observeBoard(target.boardId).first()
        val view = BoardView.of(content, target.visibleArea, target.live, target.participants, policy)
        return ToolResult(BoardViewJson.encode(view))
    }

    suspend fun add(spec: ItemSpec): ToolResult = edit { target ->
        when (val prepared = prepare(spec)) {
            is Prepared.Bad -> ToolResult.error(prepared.message)
            is Prepared.Ok -> addItem(target.context, prepared.build).fold(
                onSuccess = { added ->
                    guard.own(target.boardId, added.item.id)
                    journal.record(target.boardId, added)
                    ToolResult("added ${describe(added.item)}")
                },
                onFailure = { ToolResult.error(AiWording.board(it, limits)) },
            )
        }
    }

    /** All or nothing: every spec is checked first, and a failure part-way removes what this call added. */
    suspend fun addItems(specs: List<ItemSpec>): ToolResult = edit { target ->
        if (specs.isEmpty() || specs.size > policy.maxBatchItems) {
            return@edit ToolResult.error("add_items takes 1 to ${policy.maxBatchItems} items; nothing was added")
        }
        val prepared = specs.map(::prepare)
        val problems = prepared.withIndex().mapNotNull { (i, p) -> (p as? Prepared.Bad)?.let { "item ${i + 1}: ${it.message}" } }
        if (problems.isNotEmpty()) return@edit ToolResult.error(problems.joinToString("\n") + "\nNothing was added.")
        val added = mutableListOf<BoardEdit.Added>()
        for ((i, p) in prepared.withIndex()) {
            val result = addItem(target.context, (p as Prepared.Ok).build)
            val edit = result.getOrNull()
            if (edit == null) {
                added.asReversed().forEach { deleteItem(target.context, it.item.id) }
                val reason = AiWording.board(result.exceptionOrNull()!!, limits)
                return@edit ToolResult.error("item ${i + 1}: $reason. Nothing was added.")
            }
            added += edit
        }
        added.forEach { guard.own(target.boardId, it.item.id) }
        journal.record(target.boardId, BoardEdit.Batch(added))
        ToolResult("added ${added.size} items:\n" + added.joinToString("\n") { describe(it.item) })
    }

    suspend fun moveItem(id: String, dx: Double, dy: Double): ToolResult = edit { target ->
        val before = ownedItem(target, id) { return@edit it }
        if (!fits(dx) || !fits(dy)) return@edit ToolResult.error(AiWording.board(coordinates(), limits))
        val after = before.translate(dx.toFloat(), dy.toFloat())
        updateItem(target.context, after).fold(
            onSuccess = {
                journal.record(target.boardId, BoardEdit.Changed(before, after))
                ToolResult("moved ${describe(after)}")
            },
            onFailure = { ToolResult.error(AiWording.board(it, limits)) },
        )
    }

    suspend fun deleteItem(id: String): ToolResult = edit { target ->
        val item = ownedItem(target, id) { return@edit it }
        deleteItem(target.context, item.id).fold(
            onSuccess = { removed ->
                guard.forget(target.boardId, item.id)
                removed?.let { journal.record(target.boardId, it) }
                ToolResult("deleted $id")
            },
            onFailure = { ToolResult.error(AiWording.board(it, limits)) },
        )
    }

    /** The shared preamble of every edit tool: a target, permission, then the rate limit (board-tools spec). */
    private suspend fun edit(block: suspend (ActiveBoard.Target) -> ToolResult): ToolResult = lock.withLock {
        val target = targets.target() ?: return@withLock ToolResult.error(AiWording.NO_TARGET)
        if (!target.context.canEdit) return@withLock ToolResult.error(AiWording.READ_ONLY)
        guard.tryEdit()?.let { return@withLock ToolResult.error(AiWording.rateLimited(it)) }
        block(target)
    }

    private suspend inline fun ownedItem(target: ActiveBoard.Target, id: String, fail: (ToolResult) -> Nothing): CanvasItem {
        val item = observeBoard(target.boardId).first().items.firstOrNull { it.id.value == id }
            ?: fail(ToolResult.error(AiWording.noItem(id)))
        if (!guard.owns(target.boardId, item.id)) fail(ToolResult.error(AiWording.NOT_OWNED))
        return item
    }

    private sealed interface Prepared {
        class Ok(val build: (ItemId) -> CanvasItem) : Prepared
        class Bad(val message: String) : Prepared
    }

    private fun prepare(spec: ItemSpec): Prepared = when (spec) {
        is ItemSpec.Text -> prepareText(spec)
        is ItemSpec.Latex -> prepareLatex(spec)
        is ItemSpec.Graph -> prepareGraph(spec)
        is ItemSpec.Shape -> prepareShape(spec)
    }

    private fun prepareText(spec: ItemSpec.Text): Prepared {
        if (!fits(spec.x) || !fits(spec.y)) return bad(AiWording.board(coordinates(), limits))
        val text = TextRules.boardText(spec.text)
        if (text.isBlank()) return bad("Text is empty")
        val fontSize = spec.fontSize?.toFloat() ?: TextItem.DEFAULT_FONT_SIZE
        if (!(fontSize >= limits.minFontSize && fontSize <= limits.maxFontSize)) {
            return bad("Font size must be between ${limits.minFontSize.toInt()} and ${limits.maxFontSize.toInt()}")
        }
        val ink = color(spec.color) ?: return bad(colorNames())
        val size = measurer.text(text, fontSize)
        val bounds = Bounds(spec.x.toFloat(), spec.y.toFloat(), spec.x.toFloat() + size.width, spec.y.toFloat() + size.height)
        return Prepared.Ok { id -> TextItem(id, text, bounds, ink, fontSize) }
    }

    private fun prepareLatex(spec: ItemSpec.Latex): Prepared {
        if (!fits(spec.x) || !fits(spec.y)) return bad(AiWording.board(coordinates(), limits))
        val source = spec.source.trim()
        validateLatex(source)?.let { return bad(AiWording.latex(it)) }
        val ink = color(spec.color) ?: return bad(colorNames())
        val size = measurer.formula(source)
        val bounds = Bounds(spec.x.toFloat(), spec.y.toFloat(), spec.x.toFloat() + size.width, spec.y.toFloat() + size.height)
        return Prepared.Ok { id -> LatexFormula(id, source, bounds, ink) }
    }

    private fun prepareGraph(spec: ItemSpec.Graph): Prepared {
        val numbers = listOfNotNull(spec.x, spec.y, spec.xMin, spec.xMax, spec.width, spec.height)
        if (!numbers.all(::fits)) return bad(AiWording.board(coordinates(), limits))
        if (spec.curves.isEmpty() || spec.curves.size > limits.maxGraphCurves) {
            return bad("A graph needs 1 to ${limits.maxGraphCurves} curves")
        }
        val xMin = spec.xMin ?: DEFAULT_X_MIN
        val xMax = spec.xMax ?: DEFAULT_X_MAX
        if (xMin >= xMax) return bad("xMin must be less than xMax")
        val width = spec.width?.toFloat() ?: GRAPH_WIDTH
        val height = spec.height?.toFloat() ?: GRAPH_HEIGHT
        if (width < MIN_GRAPH_SIDE || height < MIN_GRAPH_SIDE) return bad("width and height must be at least ${MIN_GRAPH_SIDE.toInt()}")
        val curves = mutableListOf<GraphCurve>()
        val expressions = mutableListOf<MathExpression>()
        for ((i, curve) in spec.curves.withIndex()) {
            val source = curve.source.trim()
            when (val parsed = parseExpression(source)) {
                is ParseResult.Failure -> return bad(AiWording.curve(i + 1, parsed.message, parsed.position))
                is ParseResult.Success -> expressions += parsed.expression
            }
            val ink = if (curve.color == null) CURVE_INKS[i % CURVE_INKS.size] else color(curve.color) ?: return bad(colorNames())
            curves += GraphCurve(source, ink)
        }
        val viewport = viewport(expressions, xMin, xMax)
        val bounds = Bounds(spec.x.toFloat(), spec.y.toFloat(), spec.x.toFloat() + width, spec.y.toFloat() + height)
        return Prepared.Ok { id -> FunctionGraph(id, curves, viewport, bounds) }
    }

    private fun prepareShape(spec: ItemSpec.Shape): Prepared {
        if (!listOf(spec.fromX, spec.fromY, spec.toX, spec.toY).all(::fits)) return bad(AiWording.board(coordinates(), limits))
        val kind = ShapeKind.entries.firstOrNull { it.name.equals(spec.kind.trim(), ignoreCase = true) }
            ?: return bad(AiWording.names("shape kind", ShapeKind.entries.map { it.name }))
        val ink = color(spec.color) ?: return bad(colorNames())
        val width = if (spec.width == null) StrokeWidth.Medium
        else StrokeWidth.entries.firstOrNull { it.name.equals(spec.width.trim(), ignoreCase = true) }
            ?: return bad(AiWording.names("width", StrokeWidth.entries.map { it.name }))
        val from = Point(spec.fromX.toFloat(), spec.fromY.toFloat())
        val to = Point(spec.toX.toFloat(), spec.toY.toFloat())
        return Prepared.Ok { id -> ShapeItem(id, kind, from, to, ink, width) }
    }

    /**
     * The y-range is computed, not asked for: sampling the curves is exact where a model guesses.
     * The 2nd–98th percentile keeps an asymptote (tan x) from flattening the rest.
     */
    private fun viewport(expressions: List<MathExpression>, xMin: Double, xMax: Double): GraphViewport {
        val ys = expressions.flatMap { f ->
            (0..SAMPLES).map { f.evaluate(xMin + (xMax - xMin) * it / SAMPLES) }
        }.filter { it.isFinite() }.sorted()
        if (ys.isEmpty()) return GraphViewport(xMin, xMax)
        var low = ys[(ys.size * 0.02).toInt()]
        var high = ys[((ys.size - 1) * 0.98).toInt()]
        if (high - low < 1e-9) { low -= 1.0; high += 1.0 }
        val pad = (high - low) * 0.1
        return GraphViewport(xMin, xMax, low - pad, high + pad)
    }

    private fun color(name: String?): InkColor? =
        if (name == null) InkColor.Black else InkColor.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    private fun colorNames() = AiWording.names("color", InkColor.entries.map { it.name })

    private fun fits(value: Double) = value.isFinite() && abs(value) <= limits.maxCoordinate

    private fun coordinates() = BoardError.TooLarge(BoardError.TooLarge.Limit.Coordinates)

    private fun bad(message: String) = Prepared.Bad(message)

    private fun describe(item: CanvasItem): String {
        val b = Box.of(item.bounds)
        return "${item.id.value} at [${b.left}, ${b.top}, ${b.right}, ${b.bottom}]"
    }

    private companion object {
        const val DEFAULT_X_MIN = -10.0
        const val DEFAULT_X_MAX = 10.0
        const val GRAPH_WIDTH = 360f
        const val GRAPH_HEIGHT = 270f
        const val MIN_GRAPH_SIDE = 40f
        const val SAMPLES = 400

        /** The grapher's order, so AI graphs look like hand-made ones. */
        val CURVE_INKS = listOf(InkColor.Red, InkColor.Blue, InkColor.Purple, InkColor.Green, InkColor.Amber, InkColor.Black)
    }
}
