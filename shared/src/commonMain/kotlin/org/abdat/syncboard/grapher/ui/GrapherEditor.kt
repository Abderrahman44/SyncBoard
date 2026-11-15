package org.abdat.syncboard.grapher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ColorDot
import org.abdat.syncboard.designsystem.components.CompactPresentation
import org.abdat.syncboard.designsystem.components.DraggableCard
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.HorizontalRule
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.StemToolHost
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.grapher.presentation.ExpressionRowUi
import org.abdat.syncboard.grapher.presentation.GrapherAction
import org.abdat.syncboard.grapher.presentation.GrapherEvent
import org.abdat.syncboard.grapher.presentation.GrapherUiState
import org.abdat.syncboard.grapher.presentation.GrapherViewModel
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point

/**
 * The function grapher (REQ-3.3.3, REQ-3.3.4). Expanded: expression list beside the plot in a
 * floating card. Compact: full screen, plot on top so curves stay visible while typing.
 */
@Composable
fun GrapherTool(
    viewModel: GrapherViewModel,
    layoutMode: LayoutMode,
    editContext: EditContext,
    insertCenter: () -> Point,
    onDismiss: () -> Unit,
    onInserted: (BoardEdit.Added) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val latestOnInserted by rememberUpdatedState(onInserted)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event -> if (event is GrapherEvent.Inserted) latestOnInserted(event.edit) }
    }
    val expanded = layoutMode == LayoutMode.Expanded
    val onAction = viewModel::onAction
    StemToolHost(
        layoutMode = layoutMode,
        compactPresentation = CompactPresentation.FullScreen,
        title = "Graph",
        onDismiss = onDismiss,
        expandedSize = DpSize(760.dp, 520.dp),
        primaryAction = {
            SbButton(
                if (expanded) "Insert graph" else "Insert",
                { onAction(GrapherAction.Insert(editContext, insertCenter())) },
                enabled = state.canInsert,
                loading = state.isInserting,
            )
        },
    ) {
        GrapherContent(state, onAction, expanded = expanded)
    }
}

@Composable
internal fun GrapherContent(
    state: GrapherUiState,
    onAction: (GrapherAction) -> Unit = {},
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    if (expanded) {
        Row(modifier.fillMaxSize()) {
            ExpressionList(state, onAction, Modifier.width(260.dp).fillMaxHeight())
            Box(Modifier.width(1.dp).fillMaxHeight().background(SyncBoardTheme.colors.outlineVariant))
            PlotWithControls(state, onAction, Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(modifier.fillMaxSize()) {
            PlotWithControls(state, onAction, Modifier.fillMaxWidth().weight(1f))
            HorizontalRule()
            ExpressionList(state, onAction, Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun PlotWithControls(state: GrapherUiState, onAction: (GrapherAction) -> Unit, modifier: Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val curves = remember(state.rows, colors) {
        state.rows.mapNotNull { row -> row.expression?.let { PlotCurve(it, colors.ink[row.ink]) } }.toImmutableList()
    }
    Box(modifier) {
        FunctionPlot(state.viewport, curves, Modifier.fillMaxSize())
        FloatingSurface(Modifier.align(Alignment.TopEnd).padding(spacing.sm), shape = SyncBoardTheme.shapes.md) {
            Column(Modifier.padding(spacing.xxs)) {
                SbIconButton(SbIcons.Add, "Zoom in", { onAction(GrapherAction.ZoomIn) }, size = 36.dp)
                SbIconButton(SbIcons.Remove, "Zoom out", { onAction(GrapherAction.ZoomOut) }, size = 36.dp)
                SbIconButton(SbIcons.Fit, "Reset view", { onAction(GrapherAction.ResetView) }, size = 36.dp)
            }
        }
    }
}

@Composable
private fun ExpressionList(state: GrapherUiState, onAction: (GrapherAction) -> Unit, modifier: Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        state.rows.forEach { row -> ExpressionRow(row, onAction) }
        if (state.canAddRow) {
            Row(
                Modifier
                    .clip(SyncBoardTheme.shapes.md)
                    .clickable(role = Role.Button) { onAction(GrapherAction.AddRow) }
                    .padding(horizontal = spacing.sm, vertical = spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SbIcon(SbIcons.Add, null, tint = colors.primary, size = 18.dp)
                Text("Add function", style = SyncBoardTheme.typography.label, color = colors.primary)
            }
        }
        Text(
            "Up to ${state.maxRows} functions of x, e.g. sqrt(x), 2sin(x), |x| - 1.",
            style = SyncBoardTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
    }
}

@Composable
private fun ExpressionRow(row: ExpressionRowUi, onAction: (GrapherAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap), verticalAlignment = Alignment.CenterVertically) {
            ColorDot(colors.ink[row.ink])
            SbTextField(
                value = row.source,
                onValueChange = { onAction(GrapherAction.ChangeSource(row.id, it)) },
                modifier = Modifier.weight(1f),
                placeholder = "f(x)",
                isError = row.error != null,
                mono = true,
            )
            SbIconButton(SbIcons.Close, "Remove", { onAction(GrapherAction.RemoveRow(row.id)) }, size = 32.dp, tint = colors.onSurfaceMuted)
        }
        row.error?.let { FieldError(it, Modifier.padding(start = spacing.lg)) }
    }
}

private fun sampleGrapherState() = GrapherUiState(
    rows = persistentListOf(
        ExpressionRowUi(
            id = 1,
            source = "sin(x)",
            ink = InkColor.Blue,
            expression = { x -> kotlin.math.sin(x) },
            error = null,
        ),
        ExpressionRowUi(
            id = 2,
            source = "x^2 - 2",
            ink = InkColor.Red,
            expression = { x -> x * x - 2.0 },
            error = null,
        ),
    ),
    viewport = GraphViewport(),
    isInserting = false,
)

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GrapherEditorPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas), contentAlignment = Alignment.Center) {
        DraggableCard(
            title = "Graph",
            onClose = {},
            size = DpSize(760.dp, 520.dp),
            footer = {
                Spacer(Modifier.weight(1f))
                SbButton("Cancel", onClick = {}, style = ButtonStyle.Ghost)
                SbButton("Insert graph", onClick = {}, style = ButtonStyle.Primary)
            },
        ) {
            GrapherContent(sampleGrapherState(), onAction = {}, expanded = true)
        }
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GrapherEditorPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas), contentAlignment = Alignment.Center) {
        DraggableCard(
            title = "Graph",
            onClose = {},
            size = DpSize(760.dp, 520.dp),
            footer = {
                Spacer(Modifier.weight(1f))
                SbButton("Cancel", onClick = {}, style = ButtonStyle.Ghost)
                SbButton("Insert graph", onClick = {}, style = ButtonStyle.Primary)
            },
        ) {
            GrapherContent(sampleGrapherState(), onAction = {}, expanded = true)
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GrapherEditorPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SyncBoardTheme.colors.surface)
            .padding(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SbIconButton(SbIcons.Close, "Close", onClick = {})
            Text("Graph", style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 8.dp))
            SbButton("Insert", onClick = {})
        }
        GrapherContent(sampleGrapherState(), onAction = {}, expanded = false, modifier = Modifier.weight(1f))
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GrapherEditorPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SyncBoardTheme.colors.surface)
            .padding(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SbIconButton(SbIcons.Close, "Close", onClick = {})
            Text("Graph", style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 8.dp))
            SbButton("Insert", onClick = {})
        }
        GrapherContent(sampleGrapherState(), onAction = {}, expanded = false, modifier = Modifier.weight(1f))
    }
}

