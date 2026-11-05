package org.abdat.syncboard.board.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.alexzhirkevich.qrose.options.QrBrush
import io.github.alexzhirkevich.qrose.options.solid
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.jetbrains.compose.resources.stringResource
import syncboard.shared.generated.resources.Res
import syncboard.shared.generated.resources.join_info_firewall_hint
import syncboard.shared.generated.resources.join_info_qr_description
import syncboard.shared.generated.resources.join_info_scan
import syncboard.shared.generated.resources.join_info_title

/**
 * The host's join link as a QR code (join-link spec, design D8). Always black on white with a
 * quiet zone, whatever the theme: phone cameras need contrast, not a dark mode.
 */
@Composable
internal fun JoinQrCode(link: String, sessionTitle: String, showFirewallHint: Boolean, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val painter = rememberQrCodePainter(link) {
        colors {
            dark = QrBrush.solid(Color.Black)
            light = QrBrush.solid(Color.White)
        }
    }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Text(stringResource(Res.string.join_info_title), style = SyncBoardTheme.typography.titleSmall)
        Image(
            painter = painter,
            contentDescription = stringResource(Res.string.join_info_qr_description, sessionTitle),
            modifier = Modifier
                .size(208.dp)
                .clip(SyncBoardTheme.shapes.md)
                .background(Color.White)
                .padding(spacing.md), // quiet zone
        )
        Text(
            stringResource(Res.string.join_info_scan),
            style = SyncBoardTheme.typography.caption,
            color = colors.onSurfaceMuted,
            textAlign = TextAlign.Center,
        )
        if (showFirewallHint) {
            Text(
                stringResource(Res.string.join_info_firewall_hint),
                style = SyncBoardTheme.typography.bodySmall,
                color = colors.warning,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** The join QR alone, small, for the People panel's Invite block (screen 13). Same contrast rules. */
@Composable
internal fun JoinQrImage(link: String, sessionTitle: String, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 104.dp) {
    val painter = rememberQrCodePainter(link) {
        colors {
            dark = QrBrush.solid(Color.Black)
            light = QrBrush.solid(Color.White)
        }
    }
    Image(
        painter = painter,
        contentDescription = stringResource(Res.string.join_info_qr_description, sessionTitle),
        modifier = modifier
            .size(size)
            .clip(SyncBoardTheme.shapes.md)
            .background(Color.White)
            .padding(SyncBoardTheme.spacing.xs), // quiet zone
    )
}
