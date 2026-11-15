package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.EmptyState
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeUiState
import org.abdat.syncboard.home.presentation.NearbySessionUi
import org.abdat.syncboard.home.presentation.QuickFindResults
import org.abdat.syncboard.home.presentation.quickFind
import org.jetbrains.compose.resources.DrawableResource

/**
 * Quick find (home-hub spec, design D10): one field over the boards and sessions Home already has.
 * Compact: the header becomes a field and the results cover the hub. Expanded: a 560dp dialog near
 * the top of the window. Back and Esc close it first; picking a result closes it and acts.
 */
@Composable
internal fun QuickFind(
    state: HomeUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    onAction: (HomeAction) -> Unit,
    layoutMode: LayoutMode,
) {
    val results = remember(state.boards, state.sessions, query) { quickFind(state, query) }
    val pick: (HomeAction) -> Unit = { onClose(); onAction(it) }
    when (layoutMode) {
        LayoutMode.Compact -> {
            NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = onClose)
            Column(
                Modifier
                    .fillMaxSize()
                    .background(SyncBoardTheme.colors.chrome)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding()
                    .padding(horizontal = SyncBoardTheme.spacing.screenHorizontal, vertical = SyncBoardTheme.spacing.screenVertical),
                verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.md),
            ) {
                QuickFindField(query, onQueryChange, onClose, results, pick)
                QuickFindResultsList(results, query, pick, Modifier.weight(1f))
            }
        }
        LayoutMode.Expanded -> Dialog(onDismissRequest = onClose) {
            FloatingSurface(Modifier.width(QuickFindDialogWidth), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
                Column(Modifier.padding(SyncBoardTheme.spacing.lg), verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.md)) {
                    QuickFindField(query, onQueryChange, onClose, results, pick)
                    QuickFindResultsList(results, query, pick, Modifier.heightIn(max = 420.dp))
                }
            }
        }
    }
}

private val QuickFindDialogWidth = 560.dp

/** The field takes focus at once; Enter picks the first result, Esc closes. */
@Composable
private fun QuickFindField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    results: QuickFindResults,
    pick: (HomeAction) -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val first = results.boards.firstOrNull()?.let { HomeAction.OpenBoard(it.id) }
        ?: results.sessions.firstOrNull()?.let { HomeAction.Join(it.session.id) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
        SbTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) { onClose(); true } else false
                },
            placeholder = "Find a board or a session",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { first?.let(pick) }),
        )
        SbIconButton(SbIcons.Close, "Close Quick find", onClose, style = ButtonStyle.Secondary)
    }
}

@Composable
private fun QuickFindResultsList(results: QuickFindResults, query: String, pick: (HomeAction) -> Unit, modifier: Modifier = Modifier) {
    val spacing = SyncBoardTheme.spacing
    if (results.isEmpty) {
        EmptyState(SbIcons.Search, "Nothing called “${query.trim()}”", "Try another word, or start a new board.", modifier.fillMaxWidth()) {
            SbButton("New board", { pick(HomeAction.NewBoard) }, style = ButtonStyle.Secondary, icon = SbIcons.Add)
        }
        return
    }
    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.sm), contentPadding = PaddingValues(bottom = BlockShadow)) {
        if (results.boards.isNotEmpty()) {
            item(key = "boards") { SectionLabel("Boards") }
            items(results.boards, key = { "b-" + it.id.value }) { board -> BoardResult(board, pick) }
        }
        if (results.sessions.isNotEmpty()) {
            item(key = "sessions") { SectionLabel("Nearby sessions") }
            items(results.sessions, key = { "s-" + it.session.id.value }) { session -> SessionResult(session, pick) }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = SyncBoardTheme.typography.caption, color = SyncBoardTheme.colors.onSurfaceMuted, modifier = Modifier.padding(top = SyncBoardTheme.spacing.xs))
}

@Composable
private fun BoardResult(board: BoardSummary, pick: (HomeAction) -> Unit) =
    ResultRow(SbIcons.Grid, board.title.value, editedLabel(board.editedAtEpochMillis)) { pick(HomeAction.OpenBoard(board.id)) }

@Composable
private fun SessionResult(item: NearbySessionUi, pick: (HomeAction) -> Unit) {
    val session = item.session
    val detail = "${session.hostName.value} · ${session.participantCount} ${if (session.participantCount == 1) "person" else "people"}" +
        if (item.requiresPin) " · PIN" else ""
    ResultRow(if (item.requiresPin) SbIcons.Lock else SbIcons.Wifi, session.name.value, detail) { pick(HomeAction.Join(session.id)) }
}

@Composable
private fun ResultRow(icon: DrawableResource, title: String, detail: String, onClick: () -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .pressableBlock(interaction, SyncBoardTheme.shapes.md, fill = colors.surface, pressedFill = colors.primaryContainer)
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = title, onClick = onClick)
            .padding(end = BlockShadow, bottom = BlockShadow)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Box(Modifier.size(36.dp).block(SyncBoardTheme.shapes.sm, shadow = 0.dp, fill = colors.surfaceVariant), contentAlignment = Alignment.Center) {
            SbIcon(icon, null, tint = colors.onSurface, size = 18.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = SyncBoardTheme.typography.body, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ── Previews ────────────────────────────────────────────────────────────────

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun QuickFindPreviewResultsLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    QuickFind(sampleHomeStatePopulated(), "", {}, {}, {}, LayoutMode.Compact)
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun QuickFindPreviewResultsDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    QuickFind(sampleHomeStatePopulated(), "vec", {}, {}, {}, LayoutMode.Compact)
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun QuickFindPreviewNoMatchLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    QuickFind(sampleHomeStatePopulated(), "zebra", {}, {}, {}, LayoutMode.Compact)
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun QuickFindPreviewNoMatchDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    QuickFind(sampleHomeStatePopulated(), "zebra", {}, {}, {}, LayoutMode.Compact)
}
