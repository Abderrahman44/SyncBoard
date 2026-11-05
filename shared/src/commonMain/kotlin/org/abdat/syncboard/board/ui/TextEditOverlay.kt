package org.abdat.syncboard.board.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.presentation.BoardAction
import org.abdat.syncboard.board.presentation.TextEditState
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/**
 * The in-place text editor (text-editing spec, design D1): a text field laid over the canvas at the
 * box's top-left corner, at the board's zoom, in the same style the canvas uses for text. It reports
 * every change with its measured size in world units; the ViewModel commits.
 */
@Composable
internal fun TextEditOverlay(edit: TextEditState, viewport: ViewportState, onAction: (BoardAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val density = LocalDensity.current
    val focus = remember { FocusRequester() }
    // One editor session per item (or per new box); its caret starts at the end.
    var value by remember(edit.itemId, edit.anchor) {
        mutableStateOf(TextFieldValue(edit.text, TextRange(edit.text.length)))
    }
    val scale = viewport.pxPerUnit
    val ink = colors.ink[edit.ink]
    val style = SyncBoardTheme.typography.boardText
        .forBoardText(with(density) { (edit.fontSize * scale).toSp() })
        .copy(color = ink)
    val frame = colors.primary
    val topLeft = viewport.toScreen(edit.anchor)

    LaunchedEffect(edit.itemId, edit.anchor) { focus.requestFocus() }

    Box(
        Modifier
            .offset { IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()) }
            // Never wrap at the screen edge: the canvas draws text unwrapped, so the editor must too.
            .wrapContentSize(Alignment.TopStart, unbounded = true),
    ) {
        BasicTextField(
            value = value,
            onValueChange = { next -> if (next.text.length <= MAX_TEXT_LENGTH) value = next },
            textStyle = style,
            cursorBrush = SolidColor(ink),
            onTextLayout = { layout ->
                onAction(
                    BoardAction.TextEditChanged(
                        text = layout.layoutInput.text.text,
                        width = layout.size.width / scale,
                        height = layout.size.height / scale,
                    ),
                )
            },
            modifier = Modifier
                .width(IntrinsicSize.Max)
                .widthIn(min = spacing.xxs)
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    val command = event.isCtrlPressed || event.isMetaPressed
                    if (event.type == KeyEventType.KeyDown && command && event.key == Key.Enter) {
                        onAction(BoardAction.CommitTextEdit)
                        true
                    } else {
                        false
                    }
                }
                .drawBehind {
                    val inset = spacing.xs.toPx()
                    drawRect(
                        frame,
                        topLeft = Offset(-inset, -inset),
                        size = Size(size.width + 2 * inset, size.height + 2 * inset),
                        style = Stroke(1.dp.toPx()),
                    )
                },
        )
    }
}

private val MAX_TEXT_LENGTH = BoardLimits().maxTextLength
