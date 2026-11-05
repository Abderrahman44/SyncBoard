package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock
import org.jetbrains.compose.resources.DrawableResource

/**
 * What a nearby session offers: [Locked] needs a PIN, [Joining] is connecting, [Failed] can be
 * retried and [Incompatible] cannot be joined by this app (another protocol version).
 */
enum class SessionCardStatus { Idle, Locked, Joining, Failed, Incompatible }

/** A session found on the LAN. Joining and failure are shown inline, never as a dialog. */
@Composable
fun SessionCard(
    title: String,
    subtitle: String,
    avatar: AvatarData,
    status: SessionCardStatus,
    onJoin: () -> Unit,
    modifier: Modifier = Modifier,
    live: Boolean = true,
    dense: Boolean = false,
    /** Replaces the Live chip: why the session can't be joined right now, or not by this app. */
    note: String? = null,
    /** Replaces "Couldn't reach host" when the failure has another cause. */
    failureText: String? = null,
) {
    val colors = SyncBoardTheme.colors
    val type = SyncBoardTheme.typography
    val spacing = SyncBoardTheme.spacing
    val failed = status == SessionCardStatus.Failed
    val incompatible = status == SessionCardStatus.Incompatible
    Row(
        modifier
            .fillMaxWidth()
            .block(
                SyncBoardTheme.shapes.lg,
                fill = if (incompatible) colors.surfaceVariant else colors.surface,
                shadowColor = if (failed) colors.error else Color.Unspecified,
                outlineColor = if (failed) colors.error else Color.Unspecified,
            )
            .padding(if (dense) spacing.sm else spacing.cardPadding),
        horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(avatar.label, avatar.color, size = if (dense) 32.dp else 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = if (dense) type.label.copy(fontSize = type.body.fontSize) else type.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (status == SessionCardStatus.Locked) SbIcon(SbIcons.Lock, "PIN required", tint = colors.onSurfaceMuted, size = 14.dp)
            }
            Text(subtitle, style = type.bodySmall, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            when (status) {
                SessionCardStatus.Joining -> Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = colors.primary)
                    Text("Joining…", style = type.caption, color = colors.primary)
                }
                SessionCardStatus.Failed -> Text(failureText ?: "Couldn't reach host", style = type.caption, color = colors.error)
                SessionCardStatus.Incompatible -> if (note != null) Text(note, style = type.caption, color = colors.onSurfaceMuted)
                SessionCardStatus.Idle, SessionCardStatus.Locked -> when {
                    note != null -> Text(note, style = type.caption, color = colors.onSurfaceMuted)
                    live && !dense -> StatusChip("Live", ChipTone.Live, dot = true, small = true, modifier = Modifier.padding(top = spacing.xs))
                }
            }
        }
        when (status) {
            SessionCardStatus.Incompatible -> Unit
            SessionCardStatus.Failed -> SbButton("Retry", onJoin, style = ButtonStyle.Secondary, icon = SbIcons.Refresh, size = ButtonSize.Small)
            SessionCardStatus.Joining -> SbButton("Join", onJoin, style = ButtonStyle.Live, enabled = false, size = ButtonSize.Small)
            SessionCardStatus.Locked -> SbButton("Join", onJoin, style = ButtonStyle.Secondary, icon = SbIcons.Lock, size = ButtonSize.Small)
            SessionCardStatus.Idle -> SbButton("Join", onJoin, style = ButtonStyle.Live, size = ButtonSize.Small)
        }
    }
}

/**
 * A saved board. The thumbnail is a slot so the board feature can render its own items; [menu]
 * (usually an overflow button) sits at the end of the title row and takes its own clicks.
 */
@Composable
fun BoardCard(
    title: String,
    subtitle: String,
    live: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menu: (@Composable () -> Unit)? = null,
    thumbnail: @Composable BoxScope.() -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .pressableBlock(interaction, SyncBoardTheme.shapes.lg, fill = colors.surface, pressedFill = colors.primaryContainer)
            .clip(SyncBoardTheme.shapes.lg)
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = "Open $title", onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().height(110.dp).background(colors.canvas)) {
            thumbnail()
            if (live) StatusChip("Live", ChipTone.Live, dot = true, small = true, modifier = Modifier.align(Alignment.TopEnd).padding(spacing.sm))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outlineVariant))
        Row(
            Modifier.padding(start = spacing.md, end = if (menu == null) spacing.md else spacing.xxs, top = spacing.sm, bottom = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = SyncBoardTheme.typography.titleSmall.copy(fontSize = SyncBoardTheme.typography.body.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted, maxLines = 1)
            }
            menu?.invoke()
        }
    }
}

/** Every empty state offers the next step (simplicity principle 6). */
@Composable
fun EmptyState(
    icon: DrawableResource,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Column(
        modifier.padding(horizontal = spacing.xl, vertical = spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Box(Modifier.size(72.dp + BlockShadow).block(SyncBoardTheme.shapes.xl, fill = colors.primaryContainer), contentAlignment = Alignment.Center) {
            SbIcon(icon, null, tint = colors.primary, size = 32.dp)
        }
        Text(title, style = SyncBoardTheme.typography.titleSmall)
        Text(body, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted, textAlign = TextAlign.Center)
        Column(Modifier.padding(top = spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.inlineGap), horizontalAlignment = Alignment.CenterHorizontally, content = actions)
    }
}

@Composable
internal fun CardsPreviewContent() {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val colors = SyncBoardTheme.colors
        val avatar = AvatarData("1", "ML", colors.presence(0))
        SessionCard(
            title = "Linear Algebra 101",
            subtitle = "Hosted by Marie · 192.168.1.42:8080",
            avatar = avatar,
            status = SessionCardStatus.Idle,
            onJoin = {},
        )
        SessionCard(
            title = "Physics Workshop",
            subtitle = "Connecting to peer…",
            avatar = AvatarData("2", "PW", colors.presence(1)),
            status = SessionCardStatus.Joining,
            onJoin = {},
        )
        SessionCard(
            title = "Calculus II",
            subtitle = "Host connection timed out",
            avatar = AvatarData("3", "C2", colors.presence(2)),
            status = SessionCardStatus.Failed,
            onJoin = {},
        )
        SessionCard(
            title = "Chemistry lab",
            subtitle = "Rami's laptop · 6 people",
            avatar = AvatarData("4", "RL", colors.presence(4)),
            status = SessionCardStatus.Locked,
            onJoin = {},
        )
        SessionCard(
            title = "Old protocol",
            subtitle = "Sara's Pixel 8 · 4 people",
            avatar = AvatarData("5", "SP", colors.presence(5)),
            status = SessionCardStatus.Incompatible,
            onJoin = {},
            note = "Needs a newer SyncBoard",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) {
                BoardCard(
                    title = "Vectors & Planes",
                    subtitle = "Edited 2 h ago",
                    live = true,
                    onClick = {},
                ) {
                    Box(Modifier.size(40.dp).align(Alignment.Center).background(colors.primaryContainer, SyncBoardTheme.shapes.sm))
                }
            }
            Box(Modifier.weight(1f)) {
                BoardCard(
                    title = "Complex Analysis",
                    subtitle = "Edited yesterday",
                    live = false,
                    onClick = {},
                    menu = { SbIconButton(SbIcons.More, "More actions for Complex Analysis", {}, size = 36.dp) },
                ) {
                    Box(Modifier.size(40.dp).align(Alignment.Center).background(colors.surfaceVariant, SyncBoardTheme.shapes.sm))
                }
            }
        }
        WarningBanner(
            text = "Offline — your edits are saved and will sync when reconnected",
            icon = SbIcons.Refresh,
        )
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun CardsPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    CardsPreviewContent()
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun CardsPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    CardsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun CardsPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    CardsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun CardsPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    CardsPreviewContent()
}
