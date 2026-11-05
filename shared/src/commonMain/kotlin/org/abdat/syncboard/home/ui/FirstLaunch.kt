package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeUiState
import org.jetbrains.compose.resources.DrawableResource

/**
 * The welcome block (screen 02): sun fill with two decorative blocks, coral and violet. They use
 * accent tokens only, so the dark theme needs no variant.
 */
@Composable
internal fun WelcomeBlock(modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Box(modifier.fillMaxWidth().heightIn(min = 200.dp).block(SyncBoardTheme.shapes.xl, fill = colors.accentGame)) {
        Box(
            Modifier
                .matchParentSize()
                .padding(end = BlockShadow, bottom = BlockShadow)
                .clip(SyncBoardTheme.shapes.xl),
        ) {
            // Decorations: a coral disc peeking from the top corner, a tilted violet square at the bottom.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 18.dp, y = (-18).dp)
                    .size(72.dp)
                    .clip(SyncBoardTheme.shapes.pill)
                    .background(colors.accentLive)
                    .border(2.dp, colors.onAccent, SyncBoardTheme.shapes.pill),
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-56).dp, y = 14.dp)
                    .size(44.dp)
                    .rotate(18f)
                    .clip(SyncBoardTheme.shapes.sm)
                    .background(colors.primary)
                    .border(2.dp, colors.onAccent, SyncBoardTheme.shapes.sm),
            )
        }
        Column(Modifier.padding(end = BlockShadow, bottom = BlockShadow).padding(spacing.lg), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text("Hi! Let's fill\nthis board.", style = SyncBoardTheme.typography.display, color = colors.onAccent)
            Text(
                "Everyone on the same Wi-Fi draws together. No account, no internet.",
                style = SyncBoardTheme.typography.body,
                color = colors.onAccent,
                modifier = Modifier.padding(end = 48.dp),
            )
        }
    }
}

/** The four first-launch cards (home-hub spec "First launch"). */
@Composable
internal fun FirstLaunchCards(onAction: (HomeAction) -> Unit, columns: Int, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val access = rememberLocalNetworkAccess()
    val cards = listOf(
        FirstCard("Find my class", "Turns on Nearby · your device asks first", SbIcons.Wifi, colors.accentQuiz) {
            access.request(forHosting = false) { onAction(HomeAction.EnableNearby) }
        },
        FirstCard("New board", "Draw offline, saved on this device", SbIcons.Add, colors.primary) { onAction(HomeAction.NewBoard) },
        FirstCard("Play Draw & Guess", "Built-in decks, 2+ players", SbIcons.Palette, colors.surface) { onAction(HomeAction.OpenHostGameForm) },
        FirstCard("Open the sample board", "Kinematics with formulas and a graph", SbIcons.Formula, colors.surface) { onAction(HomeAction.OpenSample) },
    )
    val gap = SyncBoardTheme.spacing.blockGap
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        cards.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { FirstLaunchCard(it, Modifier.weight(1f)) }
            }
        }
    }
}

private class FirstCard(val title: String, val body: String, val icon: DrawableResource, val fill: Color, val onClick: () -> Unit)

@Composable
private fun FirstLaunchCard(card: FirstCard, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val content = when (card.fill) {
        colors.primary -> colors.onPrimary
        colors.surface -> colors.onSurface
        else -> colors.onAccent
    }
    val muted = if (card.fill == colors.surface) colors.onSurfaceMuted else content
    Row(
        modifier
            .heightIn(min = 88.dp + BlockShadow)
            .pressableBlock(interaction, SyncBoardTheme.shapes.lg, fill = card.fill, pressedFill = card.fill)
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = card.title, onClick = card.onClick)
            .padding(end = BlockShadow, bottom = BlockShadow)
            .padding(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Box(Modifier.size(52.dp).block(SyncBoardTheme.shapes.md, shadow = 0.dp, fill = colors.surface), contentAlignment = Alignment.Center) {
            SbIcon(card.icon, null, tint = colors.onSurface, size = 26.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(card.title, style = SyncBoardTheme.typography.titleSmall, color = content, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(card.body, style = SyncBoardTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Phones: welcome above the four cards. */
@Composable
internal fun FirstLaunchCompact(onAction: (HomeAction) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.md)) {
        WelcomeBlock()
        FirstLaunchCards(onAction, columns = 1)
    }
}

/** Desktop: welcome on the left, the cards in a 2×2 grid on the right (roadmap §3.1). */
@Composable
internal fun FirstLaunchExpanded(onAction: (HomeAction) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.lg), verticalAlignment = Alignment.Top) {
        WelcomeBlock(Modifier.weight(1f))
        FirstLaunchCards(onAction, columns = 2, modifier = Modifier.weight(1.4f))
    }
}

internal fun sampleFirstLaunchState(): HomeUiState = sampleHomeStateEmpty().copy(nearbyEnabled = false)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun FirstLaunchPreviewLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { HomeScreenContent(sampleFirstLaunchState()) }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun FirstLaunchPreviewDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { HomeScreenContent(sampleFirstLaunchState()) }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun FirstLaunchPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { HomeScreenContent(sampleFirstLaunchState()) }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun FirstLaunchPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { HomeScreenContent(sampleFirstLaunchState()) }
