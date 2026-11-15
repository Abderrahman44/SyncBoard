package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.DialogShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.jetbrains.compose.resources.DrawableResource

private const val ToastMillis = 4_000L
private const val ToastWithActionMillis = 8_000L

/**
 * A short message on an ink block with a violet shadow. It calls [onDismiss] by itself after 4s
 * (8s when it has an action, so there is time to use it). The screen places it: top on Compact,
 * bottom-center on Expanded.
 */
@Composable
fun SbToast(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: DrawableResource? = null,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val currentDismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(message, actionLabel) {
        delay(if (actionLabel != null) ToastWithActionMillis else ToastMillis)
        currentDismiss()
    }
    Row(
        modifier
            .block(SyncBoardTheme.shapes.md, fill = colors.inverseSurface, shadowColor = colors.primary)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) SbIcon(icon, null, tint = colors.onInverseSurface, size = 18.dp)
        Text(message, style = SyncBoardTheme.typography.bodySmall, color = colors.onInverseSurface, modifier = Modifier.weight(1f, fill = false))
        if (actionLabel != null && onAction != null) {
            SbButton(actionLabel, onAction, style = ButtonStyle.Game, size = ButtonSize.Small)
        }
    }
}

enum class BannerTone { Warning, Info }

/** A soft-filled banner that stays until the situation changes. [body] is optional. */
@Composable
fun SbBanner(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    tone: BannerTone = BannerTone.Warning,
    icon: DrawableResource? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val (fill, content) = when (tone) {
        BannerTone.Warning -> colors.warningContainer to colors.onWarningContainer
        BannerTone.Info -> colors.infoContainer to colors.onInfoContainer
    }
    Row(
        modifier
            .block(SyncBoardTheme.shapes.md, fill = fill)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) SbIcon(icon, null, tint = content, size = 20.dp)
        Column(Modifier.weight(1f, fill = false)) {
            Text(title, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurface)
            if (body != null) Text(body, style = SyncBoardTheme.typography.caption, color = colors.onSurface)
        }
        action?.invoke()
    }
}

/** Shown only when the user needs to know something (offline). */
@Composable
fun WarningBanner(
    text: String,
    icon: DrawableResource,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) = SbBanner(text, modifier, tone = BannerTone.Warning, icon = icon, action = action)

/**
 * A confirmation on a block dialog (chrome fill, 6dp shadow, at most 480dp wide). Actions sit at
 * the end and the confirming one is last: with [danger] it is a Danger button.
 */
@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
    icon: DrawableResource? = null,
    cancelLabel: String = "Cancel",
) {
    Dialog(onDismissRequest = onDismiss) {
        ConfirmCard(title, body, confirmLabel, onConfirm, onDismiss, Modifier, danger, icon, cancelLabel)
    }
}

@Composable
private fun ConfirmCard(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier,
    danger: Boolean,
    icon: DrawableResource?,
    cancelLabel: String,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Column(
        modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .block(SyncBoardTheme.shapes.xl, shadow = DialogShadow, fill = colors.chrome)
            .padding(spacing.dialogPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        // Screen 16: an icon block (coral for danger), the title, the body, then the two buttons,
        // which wrap to two rows rather than clip on a narrow phone.
        if (icon != null) {
            Box(
                Modifier.size(48.dp).block(SyncBoardTheme.shapes.md, fill = if (danger) colors.accentLive else colors.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { SbIcon(icon, null, tint = if (danger) colors.onAccent else colors.onPrimaryContainer, size = 26.dp) }
        }
        Text(title, style = SyncBoardTheme.typography.title)
        Text(body, style = SyncBoardTheme.typography.body, color = colors.onSurfaceMuted)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.blockGap, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(spacing.blockGap),
        ) {
            SbButton(cancelLabel, onDismiss, style = ButtonStyle.Secondary)
            SbButton(confirmLabel, onConfirm, style = if (danger) ButtonStyle.Danger else ButtonStyle.Primary)
        }
    }
}

/** The dialog body without the platform window, for previews and the gallery. */
@Composable
internal fun ConfirmDialogSample(danger: Boolean, modifier: Modifier = Modifier) {
    ConfirmCard(
        title = if (danger) "End session?" else "Save a copy?",
        body = if (danger) "Everyone is disconnected and keeps a view-only copy." else "The board stays on this device.",
        confirmLabel = if (danger) "End session" else "Save",
        onConfirm = {}, onDismiss = {}, modifier = modifier, danger = danger,
        icon = if (danger) SbIcons.Warning else null, cancelLabel = "Cancel",
    )
}

/** A static bottom sheet (top corners, ink edge, handle) for the gallery; the live one is [SbBottomSheet]. */
@Composable
internal fun SheetSample() {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val shape = (SyncBoardTheme.shapes.sheet as? androidx.compose.foundation.shape.CornerBasedShape)
        ?.copy(bottomStart = androidx.compose.foundation.shape.ZeroCornerSize, bottomEnd = androidx.compose.foundation.shape.ZeroCornerSize)
        ?: SyncBoardTheme.shapes.sheet
    Column(
        Modifier.fillMaxWidth().block(shape, shadow = 0.dp, fill = colors.chrome).padding(spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(width = 38.dp, height = 5.dp).background(colors.outline.copy(alpha = 0.25f), SyncBoardTheme.shapes.pill),
        )
        Text("Insert", style = SyncBoardTheme.typography.titleSmall)
        Text("Pick what to add to the board.", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
    }
}

@Composable
internal fun FeedbackPreviewContent() {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.sectionGap)) {
        SbToast("Board saved to this device", onDismiss = {}, icon = SbIcons.Check)
        SbToast("Ada left the session", onDismiss = {}, actionLabel = "Undo", onAction = {})
        SbBanner("Offline", body = "Your edits are saved and sync when you reconnect.", tone = BannerTone.Warning, icon = SbIcons.WifiOff)
        SbBanner("Update available", tone = BannerTone.Info, icon = SbIcons.Info)
        ConfirmDialogSample(danger = false)
        ConfirmDialogSample(danger = true)
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun FeedbackPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { FeedbackPreviewContent() }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun FeedbackPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { FeedbackPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun FeedbackPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { FeedbackPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun FeedbackPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { FeedbackPreviewContent() }
