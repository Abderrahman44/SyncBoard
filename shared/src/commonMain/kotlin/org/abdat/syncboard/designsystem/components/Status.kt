package org.abdat.syncboard.designsystem.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.jetbrains.compose.resources.DrawableResource

/** [Live] is teal with ink text, [Pin] is sun, [Dark] is ink. The rest are soft fills. */
enum class ChipTone { Neutral, Primary, Success, Warning, Error, Info, Live, Pin, Dark }

@Composable
fun StatusChip(
    text: String,
    tone: ChipTone,
    modifier: Modifier = Modifier,
    icon: DrawableResource? = null,
    dot: Boolean = false,
    pulsing: Boolean = false,
    small: Boolean = false,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val (container, content) = when (tone) {
        ChipTone.Neutral -> colors.surfaceVariant to colors.onSurface
        ChipTone.Primary -> colors.primaryContainer to colors.onPrimaryContainer
        ChipTone.Success -> colors.successContainer to colors.onSuccessContainer
        ChipTone.Warning -> colors.warningContainer to colors.onWarningContainer
        ChipTone.Error -> colors.errorContainer to colors.onErrorContainer
        ChipTone.Info -> colors.infoContainer to colors.onInfoContainer
        ChipTone.Live -> colors.accentQuiz to colors.onAccent
        ChipTone.Pin -> colors.accentGame to colors.onAccent
        ChipTone.Dark -> colors.inverseSurface to colors.onInverseSurface
    }
    Row(
        modifier
            .height(if (small) 20.dp else 28.dp)
            .clip(SyncBoardTheme.shapes.pill)
            .background(container)
            .border(1.5.dp, colors.outline, SyncBoardTheme.shapes.pill)
            .padding(horizontal = if (small) spacing.sm else spacing.md),
        horizontalArrangement = Arrangement.spacedBy(if (small) spacing.xs else spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            icon != null -> SbIcon(icon, null, tint = content, size = if (small) 12.dp else 14.dp)
            dot -> StatusDot(content, pulsing)
        }
        Text(text, style = if (small) SyncBoardTheme.typography.caption else SyncBoardTheme.typography.label, color = content, maxLines = 1)
    }
}

@Composable
private fun StatusDot(color: Color, pulsing: Boolean) {
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition()
        transition.animateFloat(1f, 0.35f, infiniteRepeatable(tween(800), RepeatMode.Reverse))
    } else null
    Box(
        Modifier
            .size(8.dp)
            // The pulse is read in the draw phase only, so it never recomposes the chip.
            .graphicsLayer { this.alpha = alpha?.value ?: 1f }
            .background(color, CircleShape),
    )
}

/** What the always-visible connection chip shows (quiet status, loud problems). */
sealed interface ConnectionChipState {
    data object LocalOnly : ConnectionChipState
    data object Connecting : ConnectionChipState
    data class Hosting(val peers: Int) : ConnectionChipState
    data class Live(val peers: Int) : ConnectionChipState
    data object Reconnecting : ConnectionChipState
    data object Offline : ConnectionChipState
    /** [label] says why, for example "Session ended"; the default is the plain permission case. */
    data class ViewOnly(val label: String = "View only") : ConnectionChipState
}

/** @param small the Compact variant that sits under the board title. */
@Composable
fun ConnectionChip(state: ConnectionChipState, modifier: Modifier = Modifier, small: Boolean = false) {
    when (state) {
        ConnectionChipState.LocalOnly -> StatusChip("On this device", ChipTone.Neutral, modifier, icon = SbIcons.Lock, small = small)
        ConnectionChipState.Connecting -> StatusChip("Connecting…", ChipTone.Neutral, modifier, dot = true, pulsing = true, small = small)
        is ConnectionChipState.Hosting -> StatusChip("Hosting · ${state.peers}", ChipTone.Primary, modifier, icon = SbIcons.Broadcast, small = small)
        is ConnectionChipState.Live -> StatusChip("Live · ${state.peers}", ChipTone.Live, modifier, dot = true, small = small)
        ConnectionChipState.Reconnecting -> StatusChip("Reconnecting…", ChipTone.Warning, modifier, dot = true, pulsing = true, small = small)
        ConnectionChipState.Offline -> StatusChip("Offline", ChipTone.Error, modifier, icon = SbIcons.WifiOff, small = small)
        is ConnectionChipState.ViewOnly -> StatusChip(state.label, ChipTone.Neutral, modifier, icon = SbIcons.Visibility, small = small)
    }
}

@Immutable
data class AvatarData(val key: String, val label: String, val color: Color)

/** Two-letter initials for an avatar: "Amina Haddad" → "AH", "Yacine" → "YA". */
fun initialsOf(name: String): String {
    val words = name.split(' ', '-', '.').filter { it.isNotBlank() && it.first().isLetter() }
    return when {
        words.size >= 2 -> "${words[0].first()}${words[1].first()}"
        words.size == 1 -> words[0].take(2)
        else -> "?"
    }.uppercase()
}

/**
 * A rounded square with a 2dp ink outline (1.5dp below 28dp); [round] makes it a circle, for
 * podiums.
 */
@Composable
fun Avatar(label: String, color: Color, modifier: Modifier = Modifier, size: Dp = 32.dp, round: Boolean = false) {
    val shape = if (round) CircleShape else RoundedCornerShape(size * 0.32f)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(color)
            .border(if (size < 28.dp) 1.5.dp else 2.dp, SyncBoardTheme.colors.outline, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = SyncBoardTheme.typography.title.copy(fontSize = (size.value * 0.36f).sp, lineHeight = (size.value * 0.5f).sp),
            color = Color.White,
            maxLines = 1,
        )
    }
}

/** Presence-colored avatars, overlapped by 30%; at most [max], then "+N". The outlines separate them. */
@Composable
fun PeerAvatarStack(
    avatars: ImmutableList<AvatarData>,
    modifier: Modifier = Modifier,
    max: Int = 3,
    onClick: (() -> Unit)? = null,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier
            .clip(SyncBoardTheme.shapes.md)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Participants", onClick = onClick) else Modifier)
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(-(32.dp * 0.3f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatars.take(max).forEach { Avatar(it.label, it.color) }
        if (avatars.size > max) Avatar("+${avatars.size - max}", colors.onSurfaceMuted)
    }
}

/** A peer row used in participant lists. */
@Composable
fun PersonRow(
    avatar: AvatarData,
    name: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier.padding(vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(avatar.label, avatar.color, size = 36.dp)
        Column(Modifier.weight(1f)) {
            Text(name, style = SyncBoardTheme.typography.label.copy(fontSize = SyncBoardTheme.typography.body.fontSize), maxLines = 1)
            Text(subtitle, style = SyncBoardTheme.typography.bodySmall, color = SyncBoardTheme.colors.onSurfaceMuted, maxLines = 1)
        }
        trailing()
    }
}

@Composable
private fun StatusPreviewContent() {
    val colors = SyncBoardTheme.colors
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConnectionChip(ConnectionChipState.Live(3))
            ConnectionChip(ConnectionChipState.Hosting(1))
            ConnectionChip(ConnectionChipState.Reconnecting)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConnectionChip(ConnectionChipState.Offline)
            ConnectionChip(ConnectionChipState.LocalOnly)
            ConnectionChip(ConnectionChipState.ViewOnly())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip("Success", ChipTone.Success, dot = true)
            StatusChip("Warning", ChipTone.Warning, dot = true)
            StatusChip("Error", ChipTone.Error, dot = true)
            StatusChip("Info", ChipTone.Info)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip("Live 4", ChipTone.Live, dot = true)
            StatusChip("PIN 4821", ChipTone.Pin)
            StatusChip("Round 2 / 3", ChipTone.Dark)
            StatusChip("Neutral", ChipTone.Neutral)
            StatusChip("Primary", ChipTone.Primary)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar("AH", colors.presence(0), size = 40.dp)
            Avatar("ML", colors.presence(1), size = 32.dp)
            Avatar("1", colors.presence(2), size = 32.dp, round = true)
            PeerAvatarStack(
                persistentListOf(
                    AvatarData("1", "AH", colors.presence(0)),
                    AvatarData("2", "ML", colors.presence(1)),
                    AvatarData("3", "ST", colors.presence(2)),
                    AvatarData("4", "BK", colors.presence(3)),
                ),
            )
        }
        PersonRow(
            avatar = AvatarData("1", "Amina Haddad", colors.presence(0)),
            name = "Amina Haddad (Host)",
            subtitle = "192.168.1.15 · Can draw",
        ) {
            StatusChip("Host", ChipTone.Info, small = true)
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun StatusPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    StatusPreviewContent()
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun StatusPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    StatusPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun StatusPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    StatusPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun StatusPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    StatusPreviewContent()
}
