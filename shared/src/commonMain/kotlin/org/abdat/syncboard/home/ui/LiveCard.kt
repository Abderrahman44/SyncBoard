package org.abdat.syncboard.home.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock
import org.abdat.syncboard.discovery.domain.DiscoveryBlock
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeUiState
import org.abdat.syncboard.home.presentation.LiveCardMood
import org.jetbrains.compose.resources.DrawableResource

/**
 * The hub's top card (home-hub spec "Live card moods", design D1): one slot that always shows the
 * single best next step. Its height never changes between moods, so the grid below never jumps.
 */
@Composable
internal fun LiveCard(state: HomeUiState, onAction: (HomeAction) -> Unit, modifier: Modifier = Modifier) {
    val motion = SyncBoardTheme.motion
    val access = rememberLocalNetworkAccess()
    val mood = state.liveCard
    AnimatedContent(
        targetState = mood,
        modifier = modifier.fillMaxWidth().height(LiveCardHeight + BlockShadow),
        contentKey = { it::class },
        transitionSpec = { fadeIn(tween(motion.duration(180))) togetherWith fadeOut(tween(motion.duration(120))) },
        label = "liveCard",
    ) { shown ->
        when (shown) {
            is LiveCardMood.Live -> LiveMood(shown, onAction)
            LiveCardMood.FindClass -> MoodBlock(
                fill = SyncBoardTheme.colors.accentQuiz,
                content = SyncBoardTheme.colors.onAccent,
                icon = SbIcons.Wifi,
                title = "Find my class",
                body = "Turns on Nearby · your device asks first",
                // The permission prompt follows this tap, never app launch (design D9).
                onClick = { access.request(forHosting = false) { onAction(HomeAction.EnableNearby) } },
            )
            LiveCardMood.Looking -> MoodBlock(
                fill = SyncBoardTheme.colors.surface,
                content = SyncBoardTheme.colors.onSurface,
                title = "Looking around…",
                body = "Sessions on ${state.networkName ?: "this Wi-Fi"} appear here.",
                leading = { Radar() },
            )
            LiveCardMood.Quiet -> MoodBlock(
                fill = SyncBoardTheme.colors.primary,
                content = SyncBoardTheme.colors.onPrimary,
                icon = SbIcons.Broadcast,
                title = "Nobody's hosting yet",
                body = "Start one and students join from here.",
                action = { SbButton("Host one", { onAction(HomeAction.OpenHostForm) }, style = ButtonStyle.Secondary, size = ButtonSize.Small) },
            )
            is LiveCardMood.Blocked -> MoodBlock(
                fill = SyncBoardTheme.colors.errorContainer,
                content = SyncBoardTheme.colors.onErrorContainer,
                icon = SbIcons.WifiOff,
                title = "Can't see the Wi-Fi",
                body = if (shown.block == DiscoveryBlock.PermissionDenied) {
                    "SyncBoard needs local-network access to find sessions."
                } else {
                    "This device can't look for sessions right now. Join by IP instead."
                },
                action = when {
                    shown.block == DiscoveryBlock.PermissionDenied && access.canOpenSettings -> {
                        { SbButton("Open settings", access::openSettings, style = ButtonStyle.Secondary, size = ButtonSize.Small) }
                    }
                    else -> {
                        { SbButton("Type IP", { onAction(HomeAction.OpenJoin) }, style = ButtonStyle.Secondary, size = ButtonSize.Small) }
                    }
                },
            )
        }
    }
}

private val LiveCardHeight = 120.dp

/** Coral: the busiest joinable session, its people count, and Join (screen 01). */
@Composable
private fun LiveMood(mood: LiveCardMood.Live, onAction: (HomeAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val session = mood.session.session
    val ink = colors.onAccent
    Row(
        Modifier.fillMaxSize().block(SyncBoardTheme.shapes.xl, fill = colors.accentLive).padding(end = BlockShadow, bottom = BlockShadow).padding(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            StatusChip("LIVE · ${session.participantCount}", ChipTone.Dark, dot = true, pulsing = true, small = true)
            Text(session.name.value, style = SyncBoardTheme.typography.title, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                session.hostName.value + if (mood.session.requiresPin) " · PIN" else "",
                style = SyncBoardTheme.typography.bodySmall,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (mood.more > 0) {
                Text(
                    "+${mood.more} more",
                    style = SyncBoardTheme.typography.label,
                    color = ink,
                    modifier = Modifier.clickable(role = Role.Button, onClickLabel = "See all sessions") { onAction(HomeAction.OpenJoin) },
                )
            }
        }
        SbButton("Join", { onAction(HomeAction.Join(session.id)) }, style = ButtonStyle.Secondary, loading = mood.session.status == org.abdat.syncboard.home.presentation.JoinStatus.Connecting)
    }
}

/** One non-live mood: an icon block (or [leading]), a title, one line and at most one action. */
@Composable
private fun MoodBlock(
    fill: Color,
    content: Color,
    title: String,
    body: String,
    icon: DrawableResource? = null,
    leading: (@Composable () -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val frame = if (onClick != null) {
        Modifier
            .pressableBlock(interaction, SyncBoardTheme.shapes.xl, fill = fill, pressedFill = fill)
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = title, onClick = onClick)
    } else {
        Modifier.block(SyncBoardTheme.shapes.xl, fill = fill)
    }
    Row(
        Modifier.fillMaxSize().then(frame).padding(end = BlockShadow, bottom = BlockShadow).padding(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        when {
            leading != null -> leading()
            icon != null -> Box(
                Modifier.size(52.dp).block(SyncBoardTheme.shapes.md, shadow = 0.dp, fill = colors.surface),
                contentAlignment = Alignment.Center,
            ) { SbIcon(icon, null, tint = colors.onSurface, size = 26.dp) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Text(title, style = SyncBoardTheme.typography.titleSmall, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(body, style = SyncBoardTheme.typography.bodySmall, color = content, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        action?.invoke()
    }
}

/** A radar sweep while scanning; static rings with reduced motion. Accent colors only, so both themes work. */
@Composable
private fun Radar(modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val reduce = SyncBoardTheme.motion.reduceMotion
    val sweep = if (reduce) {
        0.6f
    } else {
        val transition = rememberInfiniteTransition()
        val value by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2_000, easing = LinearEasing), RepeatMode.Restart))
        value
    }
    Box(
        modifier.size(52.dp).block(SyncBoardTheme.shapes.md, shadow = 0.dp, fill = colors.accentQuiz),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(40.dp)) {
            val center = Offset(size.width / 2, size.height / 2)
            val max = size.minDimension / 2
            val ring = Stroke(width = 2.dp.toPx())
            drawCircle(colors.onAccent.copy(alpha = 0.35f), radius = max * 0.45f, center = center, style = ring)
            drawCircle(colors.onAccent.copy(alpha = 0.35f), radius = max * 0.9f, center = center, style = ring)
            // The expanding ping.
            drawCircle(colors.onAccent.copy(alpha = 1f - sweep), radius = max * sweep, center = center, style = ring)
            drawCircle(colors.onAccent, radius = 3.dp.toPx(), center = center)
        }
    }
}

// ── Previews: one per mood, light and dark ──────────────────────────────────

private fun moodState(mood: String): HomeUiState {
    val base = sampleHomeStatePopulated()
    return when (mood) {
        "blocked" -> base.copy(discoveryBlocked = DiscoveryBlock.PermissionDenied)
        "find" -> base.copy(nearbyEnabled = false)
        "looking" -> base.copy(sessions = persistentListOf(), isScanning = true)
        "quiet" -> base.copy(sessions = persistentListOf(), scanFoundNothing = true)
        else -> base
    }
}

@Composable
private fun LiveCardPreviews(dark: Boolean) = SyncBoardPreview(dark, LayoutMode.Compact) {
    Column(
        Modifier.background(SyncBoardTheme.colors.chrome).padding(SyncBoardTheme.spacing.screenHorizontal),
        verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap),
    ) {
        listOf("live", "find", "looking", "quiet", "blocked").forEach { LiveCard(moodState(it), {}) }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = 760)
@Composable
private fun LiveCardMoodsLight() = LiveCardPreviews(dark = false)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = 760)
@Composable
private fun LiveCardMoodsDark() = LiveCardPreviews(dark = true)
