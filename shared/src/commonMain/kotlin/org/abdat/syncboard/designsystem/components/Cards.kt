package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import org.jetbrains.compose.resources.DrawableResource

enum class SessionCardStatus { Idle, Connecting, Failed }

/** A session found on the LAN. Connecting and failure are shown inline, never as a dialog. */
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
    /** False hides Join, for a session this app cannot join (another protocol version). */
    joinable: Boolean = true,
    /** Shows a lock after the title: joining asks for a PIN. */
    locked: Boolean = false,
    /** Replaces "Couldn't reach host" when the failure has another cause. */
    failureText: String? = null,
) {
    val colors = SyncBoardTheme.colors
    val type = SyncBoardTheme.typography
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier
            .fillMaxWidth()
            .clip(SyncBoardTheme.shapes.lg)
            .background(colors.surface)
            .border(1.dp, if (status == SessionCardStatus.Failed) colors.error else colors.outline, SyncBoardTheme.shapes.lg)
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
                if (locked) SbIcon(SbIcons.Lock, "PIN required", tint = colors.onSurfaceMuted, size = 14.dp)
            }
            Text(subtitle, style = type.bodySmall, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            when (status) {
                SessionCardStatus.Connecting -> Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = colors.primary)
                    Text("Connecting…", style = type.caption, color = colors.primary)
                }
                SessionCardStatus.Failed -> Text(failureText ?: "Couldn't reach host", style = type.caption, color = colors.error)
                SessionCardStatus.Idle -> when {
                    note != null -> Text(note, style = type.caption, color = colors.onSurfaceMuted)
                    live && !dense -> StatusChip("Live", ChipTone.Success, dot = true, modifier = Modifier.padding(top = spacing.xs))
                }
            }
        }
        when {
            !joinable -> Unit
            status == SessionCardStatus.Failed -> SbButton("Retry", onJoin, style = ButtonStyle.Secondary, icon = SbIcons.Refresh)
            else -> SbButton("Join", onJoin, style = ButtonStyle.Tonal, enabled = status == SessionCardStatus.Idle)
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
    Column(
        modifier
            .clip(SyncBoardTheme.shapes.lg)
            .background(colors.surface)
            .border(1.dp, colors.outline, SyncBoardTheme.shapes.lg)
            .clickable(role = Role.Button, onClickLabel = "Open $title", onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().height(110.dp).background(colors.canvas)) {
            thumbnail()
            if (live) StatusChip("Live", ChipTone.Success, dot = true, modifier = Modifier.align(Alignment.TopEnd).padding(spacing.sm))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
        Row(
            Modifier.padding(start = spacing.md, end = if (menu == null) spacing.md else spacing.xxs, top = spacing.sm, bottom = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = SyncBoardTheme.typography.label.copy(fontSize = SyncBoardTheme.typography.body.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        Box(Modifier.size(72.dp).clip(SyncBoardTheme.shapes.pill).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            SbIcon(icon, null, tint = colors.primary, size = 32.dp)
        }
        Text(title, style = SyncBoardTheme.typography.titleSmall)
        Text(body, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted, textAlign = TextAlign.Center)
        Column(Modifier.padding(top = spacing.xs), verticalArrangement = Arrangement.spacedBy(spacing.inlineGap), horizontalAlignment = Alignment.CenterHorizontally, content = actions)
    }
}

/** Shown only when the user needs to know something (offline). */
@Composable
fun WarningBanner(
    text: String,
    icon: DrawableResource,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(modifier, shape = SyncBoardTheme.shapes.md, color = colors.warningContainer) {
        Row(
            Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SbIcon(icon, null, tint = colors.onWarningContainer, size = 20.dp)
            Text(text, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurface, modifier = Modifier.weight(1f, fill = false))
            action?.invoke()
        }
    }
}

@Composable
private fun CardsPreviewContent() {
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
            status = SessionCardStatus.Connecting,
            onJoin = {},
        )
        SessionCard(
            title = "Calculus II",
            subtitle = "Host connection timed out",
            avatar = AvatarData("3", "C2", colors.presence(2)),
            status = SessionCardStatus.Failed,
            onJoin = {},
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
