package org.abdat.syncboard.board.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.presentation.Tool
import org.abdat.syncboard.board.presentation.ToolOptions
import org.abdat.syncboard.board.presentation.ViewOnlyReason
import org.abdat.syncboard.designsystem.components.AvatarData
import org.abdat.syncboard.designsystem.components.ConnectionChipState
import org.abdat.syncboard.designsystem.components.initialsOf
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardColors
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.SessionRole
import org.jetbrains.compose.resources.DrawableResource

/* Presentation → UI mapping for the board: labels, icons and component states. */

internal val Tool.label: String
    get() = when (this) {
        Tool.Select -> "Select"
        Tool.Pan -> "Pan"
        Tool.Pen -> "Pen"
        Tool.Shapes -> "Shapes"
        Tool.Text -> "Text"
        Tool.Formula -> "Formula"
        Tool.Graph -> "Graph"
        Tool.Insert -> "Insert"
        Tool.Eraser -> "Eraser"
        Tool.Laser -> "Laser"
    }

/** Shapes shows the last-used shape, so repeating it takes one tap (design.md risks). */
internal fun Tool.icon(options: ToolOptions): DrawableResource = when (this) {
    Tool.Select -> SbIcons.Select
    Tool.Pan -> SbIcons.Hand
    Tool.Pen -> if (options.penKind == PenKind.Highlighter) SbIcons.Highlighter else SbIcons.Pen
    Tool.Shapes -> options.shape.icon
    Tool.Text -> SbIcons.Text
    Tool.Formula -> SbIcons.Formula
    Tool.Graph -> SbIcons.Graph
    Tool.Insert -> SbIcons.Add
    Tool.Eraser -> SbIcons.Eraser
    Tool.Laser -> SbIcons.Laser
}

internal val ShapeKind.icon: DrawableResource
    get() = when (this) {
        ShapeKind.Rectangle -> SbIcons.Square
        ShapeKind.Ellipse -> SbIcons.Circle
        ShapeKind.Triangle -> SbIcons.Triangle
        ShapeKind.Line -> SbIcons.Line
        ShapeKind.Arrow -> SbIcons.Arrow
        ShapeKind.Cube -> SbIcons.Cube
    }

internal val ShapeKind.label: String get() = name

internal val InkColor.label: String get() = name

internal val InkLabels: ImmutableList<String> = InkColor.entries.map { it.label }.toImmutableList()

internal fun SyncBoardColors.inkSwatches() = InkColor.entries.map { ink[it] }.toImmutableList()

/** Visual thickness of each `StrokeWidth` in the width picker. */
internal val StrokeWidthPreview: ImmutableList<Dp> = persistentListOf(1.5.dp, 3.dp, 5.dp, 7.dp, 10.dp)

internal fun connectionChipState(
    connection: ConnectionStatus?,
    role: SessionRole?,
    canEdit: Boolean,
    viewOnly: ViewOnlyReason? = null,
): ConnectionChipState = when {
    role == null -> ConnectionChipState.LocalOnly
    viewOnly == ViewOnlyReason.SessionEnded -> ConnectionChipState.ViewOnly("Session ended")
    viewOnly == ViewOnlyReason.OutboxFull -> ConnectionChipState.ViewOnly("View only · syncing")
    !canEdit && connection is ConnectionStatus.Live -> ConnectionChipState.ViewOnly()
    else -> when (connection) {
        null, ConnectionStatus.Connecting -> ConnectionChipState.Connecting
        is ConnectionStatus.Hosting -> ConnectionChipState.Hosting(connection.peerCount)
        is ConnectionStatus.Live -> ConnectionChipState.Live(connection.peerCount)
        is ConnectionStatus.Reconnecting -> ConnectionChipState.Reconnecting
        ConnectionStatus.Offline -> ConnectionChipState.Offline
    }
}

internal fun Peer.avatar(colors: SyncBoardColors) = AvatarData(id.value, initialsOf(name.value), colors.presence(presenceSlot))

internal fun Peer.subtitle(): String = when {
    role == SessionRole.Host -> "Host"
    canDraw -> "Can draw"
    else -> "View only"
}

/**
 * The view-only dock's sentence (board-chrome spec "View-only dock"): why this student can't draw.
 * [hostName] names the host when known, so "Ms. Haddad turned drawing off" reads like a person did it.
 */
internal fun viewOnlyMessageOf(reason: ViewOnlyReason?, hostName: String?): String? = when (reason) {
    null -> null
    ViewOnlyReason.DrawingOff -> "${hostName ?: "The host"} turned drawing off"
    ViewOnlyReason.SessionEnded -> "Session ended"
    ViewOnlyReason.OutboxFull -> "Waiting to sync your edits"
}
