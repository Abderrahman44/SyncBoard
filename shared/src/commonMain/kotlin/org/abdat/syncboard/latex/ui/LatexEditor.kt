package org.abdat.syncboard.latex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.ColorSwatchRow
import org.abdat.syncboard.designsystem.components.CompactPresentation
import org.abdat.syncboard.designsystem.components.DraggableCard
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.components.KeyCap
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.SegmentedTabs
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.components.StemToolHost
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.latex.domain.LatexIssue
import org.abdat.syncboard.latex.domain.MathSymbol
import org.abdat.syncboard.latex.domain.SymbolCategory
import org.abdat.syncboard.latex.presentation.LatexEditorAction
import org.abdat.syncboard.latex.presentation.LatexEditorEvent
import org.abdat.syncboard.latex.presentation.LatexEditorUiState
import org.abdat.syncboard.latex.presentation.LatexEditorViewModel

private val Categories: ImmutableList<SymbolCategory> = SymbolCategory.entries.toImmutableList()
private val QuickInserts = listOf(MathSymbol("\\frac", "\\frac{}{}"), MathSymbol("\\sqrt", "\\sqrt{}"), MathSymbol("^", "^{}"), MathSymbol("_", "_{}"))

/** The LaTeX editor (REQ-3.3.1, REQ-3.3.2), presented by [StemToolHost] for the current layout. */
@Composable
fun LatexEditorTool(
    viewModel: LatexEditorViewModel,
    layoutMode: LayoutMode,
    editContext: EditContext,
    insertCenter: () -> Point,
    onDismiss: () -> Unit,
    onInserted: (BoardEdit.Added) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val latestOnInserted by rememberUpdatedState(onInserted)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event -> if (event is LatexEditorEvent.Inserted) latestOnInserted(event.edit) }
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current.density
    val insert = {
        // The formula is placed at the size it is rendered at 28sp on a 100 % board.
        val size = measurer.measure(latexToAnnotated(state.text), TextStyle(fontFamily = FontFamily.Serif, fontSize = 28.sp), softWrap = false).size
        viewModel.onAction(LatexEditorAction.Insert(editContext, insertCenter(), size.width / density + 8f, size.height / density + 4f))
    }
    StemToolHost(
        layoutMode = layoutMode,
        compactPresentation = CompactPresentation.Sheet,
        title = "Formula",
        onDismiss = onDismiss,
        expandedSize = DpSize(720.dp, 560.dp),
        primaryAction = { SbButton("Insert", insert, enabled = state.canInsert, loading = state.isInserting) },
        footerHint = { ShortcutHint() },
    ) {
        LatexEditorContent(state, viewModel::onAction, expanded = layoutMode == LayoutMode.Expanded, onSubmit = insert)
    }
}

@Composable
private fun LatexEditorContent(
    state: LatexEditorUiState,
    onAction: (LatexEditorAction) -> Unit,
    expanded: Boolean,
    onSubmit: () -> Unit,
) {
    val colors = SyncBoardTheme.colors
    var field by remember { mutableStateOf(TextFieldValue(state.text, TextRange(state.selectionStart, state.selectionEnd))) }
    // Symbol insertion changes the text in the ViewModel; mirror it (with its cursor) into the field.
    if (field.text != state.text) field = TextFieldValue(state.text, TextRange(state.selectionStart, state.selectionEnd))

    val input: @Composable (Modifier) -> Unit = { modifier ->
        SbTextField(
            value = field,
            onValueChange = {
                field = it
                onAction(LatexEditorAction.TextChanged(it.text, it.selection.start, it.selection.end))
            },
            modifier = modifier.onPreviewKeyEvent { event ->
                val submit = event.type == KeyEventType.KeyDown && event.key == Key.Enter && (event.isCtrlPressed || event.isMetaPressed)
                if (submit) onSubmit()
                submit
            },
            placeholder = "f(x) = x^2 + 1",
            isError = state.visibleIssue != null,
            mono = true,
            minLines = if (expanded) 5 else 2,
        )
    }
    val swatches = @Composable {
        ColorSwatchRow(
            InkColor.entries.map { colors.ink[it] }.toImmutableList(),
            InkColor.entries.map { it.name }.toImmutableList(),
            state.ink.ordinal,
            { onAction(LatexEditorAction.SelectInk(InkColor.entries[it])) },
        )
    }
    val tabs = @Composable {
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            SegmentedTabs(Categories, state.category, { onAction(LatexEditorAction.SelectCategory(it)) }, { it.name })
        }
    }

    val spacing = SyncBoardTheme.spacing
    if (expanded) {
        Column(Modifier.padding(spacing.cardPadding), verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
            Row(Modifier.fillMaxWidth().height(148.dp), horizontalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
                input(Modifier.weight(1f).fillMaxHeight())
                PreviewCard(state, Modifier.weight(1f).fillMaxHeight())
            }
            state.visibleIssue?.let { FieldError(it.message()) }
            swatches()
            tabs()
            SymbolGrid(state.symbols, columns = 10) { onAction(LatexEditorAction.InsertSymbol(it)) }
        }
    } else {
        val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        Column(
            Modifier.padding(horizontal = spacing.sheetHorizontal).padding(bottom = spacing.lg).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.itemGap),
        ) {
            PreviewCard(state, Modifier.fillMaxWidth().height(112.dp))
            input(Modifier.fillMaxWidth())
            state.visibleIssue?.let { FieldError(it.message()) }
            if (imeVisible) {
                // Keyboard up: the grid collapses behind one "Symbols" chip plus quick inserts.
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.clip(SyncBoardTheme.shapes.pill).clickable(role = Role.Button) { hideKeyboard(keyboard, focusManager) }) {
                        StatusChip("Symbols", ChipTone.Primary, icon = SbIcons.Keyboard)
                    }
                    QuickInserts.forEach { symbol ->
                        Box(Modifier.clip(SyncBoardTheme.shapes.pill).clickable(role = Role.Button) { onAction(LatexEditorAction.InsertSymbol(symbol)) }) {
                            StatusChip(symbol.label, ChipTone.Neutral)
                        }
                    }
                }
            } else {
                swatches()
                tabs()
                SymbolGrid(state.symbols, columns = 6) { onAction(LatexEditorAction.InsertSymbol(it)) }
            }
        }
    }
}

private fun hideKeyboard(keyboard: SoftwareKeyboardController?, focusManager: FocusManager) {
    keyboard?.hide()
    focusManager.clearFocus()
}

@Composable
private fun PreviewCard(state: LatexEditorUiState, modifier: Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Box(
        modifier
            .clip(SyncBoardTheme.shapes.lg)
            .border(1.dp, colors.outline, SyncBoardTheme.shapes.lg)
            .background(colors.surface)
            .padding(spacing.md),
    ) {
        Text("PREVIEW", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted, modifier = Modifier.align(Alignment.TopStart))
        Text(
            latexToAnnotated(state.previewSource),
            style = TextStyle(fontFamily = FontFamily.Serif, fontSize = 30.sp, color = colors.ink[state.ink]),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .align(Alignment.Center)
                .horizontalScroll(rememberScrollState())
                .alpha(if (state.visibleIssue != null) 0.4f else 1f),
        )
    }
}

@Composable
private fun SymbolGrid(symbols: ImmutableList<MathSymbol>, columns: Int, onInsert: (MathSymbol) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        symbols.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                row.forEach { symbol ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(SyncBoardTheme.shapes.sm)
                            .background(colors.surfaceVariant)
                            .clickable(role = Role.Button, onClickLabel = "Insert ${symbol.latex.trim()}") { onInsert(symbol) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(symbol.label, style = TextStyle(fontFamily = FontFamily.Serif, fontSize = 17.sp, color = colors.onSurface))
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ShortcutHint() {
    val style = SyncBoardTheme.typography.caption
    val muted = SyncBoardTheme.colors.onSurfaceMuted
    Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Text("Drag the header to move ·", style = style, color = muted)
        KeyCap("Esc")
        Text("cancel ·", style = style, color = muted)
        KeyCap("Ctrl")
        KeyCap("Enter")
        Text("insert", style = style, color = muted)
    }
}

/** Inline wording for a LaTeX problem (shown under the field, never as a dialog). */
internal fun LatexIssue.message(): String = when (this) {
    LatexIssue.Empty -> "Type a formula"
    is LatexIssue.MissingClosingBrace -> if (count == 1) "Missing closing brace }" else "Missing $count closing braces }"
    is LatexIssue.UnexpectedClosingBrace -> "Unexpected } at position $position"
    is LatexIssue.IncompleteCommand -> "Incomplete command after \\ at position $position"
    is LatexIssue.MissingScript -> if (symbol == '^') "Missing exponent after ^" else "Missing subscript after _"
    is LatexIssue.TooLong -> "Formula is too long (max ${max.withThousands()} characters)"
}

/** 5000 → "5,000". */
private fun Int.withThousands(): String = toString().reversed().chunked(3).joinToString(",").reversed()

private fun sampleLatexState() = LatexEditorUiState(
    text = "\\int_{0}^{\\infty} e^{-x^2} dx = \\frac{\\sqrt{\\pi}}{2}",
    selectionStart = 0,
    selectionEnd = 0,
    ink = InkColor.Blue,
    category = SymbolCategory.Greek,
    issue = null,
    previewSource = "\\int_{0}^{\\infty} e^{-x^2} dx = \\frac{\\sqrt{\\pi}}{2}",
)

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun LatexEditorPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas), contentAlignment = Alignment.Center) {
        DraggableCard(
            title = "Formula",
            onClose = {},
            size = DpSize(720.dp, 560.dp),
            footer = {
                ShortcutHint()
                Spacer(Modifier.weight(1f))
                SbButton("Cancel", onClick = {}, style = ButtonStyle.Ghost)
                SbButton("Insert", onClick = {}, style = ButtonStyle.Primary)
            },
        ) {
            LatexEditorContent(sampleLatexState(), onAction = {}, expanded = true, onSubmit = {})
        }
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun LatexEditorPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas), contentAlignment = Alignment.Center) {
        DraggableCard(
            title = "Formula",
            onClose = {},
            size = DpSize(720.dp, 560.dp),
            footer = {
                ShortcutHint()
                Spacer(Modifier.weight(1f))
                SbButton("Cancel", onClick = {}, style = ButtonStyle.Ghost)
                SbButton("Insert", onClick = {}, style = ButtonStyle.Primary)
            },
        ) {
            LatexEditorContent(sampleLatexState(), onAction = {}, expanded = true, onSubmit = {})
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun LatexEditorPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(SyncBoardTheme.shapes.xl)
                .background(SyncBoardTheme.colors.surface)
                .padding(top = 10.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(SyncBoardTheme.shapes.pill)
                    .background(SyncBoardTheme.colors.outline)
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Formula", style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                SbButton("Insert", onClick = {})
            }
            LatexEditorContent(sampleLatexState(), onAction = {}, expanded = false, onSubmit = {})
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun LatexEditorPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(SyncBoardTheme.shapes.xl)
                .background(SyncBoardTheme.colors.surface)
                .padding(top = 10.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(SyncBoardTheme.shapes.pill)
                    .background(SyncBoardTheme.colors.outline)
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Formula", style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                SbButton("Insert", onClick = {})
            }
            LatexEditorContent(sampleLatexState(), onAction = {}, expanded = false, onSubmit = {})
        }
    }
}

