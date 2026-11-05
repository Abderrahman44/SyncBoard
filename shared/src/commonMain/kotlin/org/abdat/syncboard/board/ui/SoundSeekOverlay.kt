package org.abdat.syncboard.board.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.presentation.BoardAction
import org.abdat.syncboard.board.presentation.PlaybackState
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/**
 * The seek bar of the loaded sound card (sound-seeking spec, design D1): a slider over the card's
 * [SoundItem.seekArea], placed through the viewport so it follows pan and zoom. Dragging moves
 * [drag], which the card's time label shows; releasing or tapping the track seeks. Arrow keys step
 * 5 s. Nothing shows when the card is under 28 dp tall on screen or the clip's length is unknown.
 */
@Composable
internal fun SoundSeekOverlay(
    card: SoundItem,
    playback: PlaybackState,
    viewport: ViewportState,
    drag: MutableState<Long?>,
    onAction: (BoardAction) -> Unit,
) {
    val duration = playback.durationMillis?.takeIf { it > 0 } ?: return
    val density = LocalDensity.current
    val area = viewport.toScreen(card.seekArea)
    if (card.bounds.height * viewport.pxPerUnit < with(density) { MIN_CARD_HEIGHT.toPx() }) return
    val colors = SyncBoardTheme.colors
    val accent = colors.ink[card.ink]
    val seek = { millis: Long -> onAction(BoardAction.SeekSound(card.id, millis.coerceIn(0, duration))) }

    Box(
        Modifier
            .offset { IntOffset(area.left.roundToInt(), area.top.roundToInt()) }
            .width(with(density) { area.width.toDp() })
            // The slider keeps its full touch height, centred on the strip, wider than the strip itself.
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Int.MAX_VALUE))
                val strip = area.height.roundToInt()
                layout(placeable.width, strip) { placeable.place(0, (strip - placeable.height) / 2) }
            },
        contentAlignment = Alignment.Center,
    ) {
        Slider(
            value = (drag.value ?: playback.positionMillis).coerceIn(0, duration).toFloat(),
            onValueChange = { drag.value = it.toLong() },
            onValueChangeFinished = {
                drag.value?.let(seek)
                drag.value = null
            },
            valueRange = 0f..duration.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = colors.outlineVariant,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val step = when (event.key) {
                        Key.DirectionRight -> KEY_STEP_MILLIS
                        Key.DirectionLeft -> -KEY_STEP_MILLIS
                        else -> return@onPreviewKeyEvent false
                    }
                    seek(playback.positionMillis + step)
                    true
                },
        )
    }
}

private val MIN_CARD_HEIGHT = 28.dp
private const val KEY_STEP_MILLIS = 5_000L
