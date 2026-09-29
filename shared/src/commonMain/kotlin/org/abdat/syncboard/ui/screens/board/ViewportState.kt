package org.abdat.syncboard.ui.screens.board

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import org.abdat.syncboard.domain.model.Bounds
import org.abdat.syncboard.domain.model.Point
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Infinite pan and zoom of the board (REQ-3.2.5). One world unit is one dp at 100 %.
 * This is view state, so it lives in the UI layer, not in the ViewModel; readers use it in the
 * layout and draw phases, so panning never recomposes the screen.
 */
@Stable
class ViewportState(private val density: Float) {

    var offset: Offset by mutableStateOf(Offset.Zero)
        private set
    var scale: Float by mutableFloatStateOf(1f)
        private set
    var isInitialized: Boolean by mutableStateOf(false)
        private set

    /** Screen pixels per world unit. */
    val pxPerUnit: Float get() = density * scale

    val zoomPercent: Int get() = (scale * 100).roundToInt()

    fun toWorld(screen: Offset) = Point((screen.x - offset.x) / pxPerUnit, (screen.y - offset.y) / pxPerUnit)

    fun toScreen(point: Point) = Offset(point.x * pxPerUnit + offset.x, point.y * pxPerUnit + offset.y)

    fun toScreen(bounds: Bounds) = Rect(toScreen(Point(bounds.left, bounds.top)), toScreen(Point(bounds.right, bounds.bottom)))

    fun worldCenter(viewportSize: Size): Point = toWorld(Offset(viewportSize.width / 2f, viewportSize.height / 2f))

    fun panBy(delta: Offset) {
        offset += delta
    }

    /** Zooms around [focus] (screen px), keeping the point under it fixed. */
    fun zoomBy(factor: Float, focus: Offset) {
        val newScale = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        val applied = newScale / scale
        offset = focus - (focus - offset) * applied
        scale = newScale
    }

    fun zoomTo(newScale: Float, focus: Offset) = zoomBy(newScale / scale, focus)

    /** Fits [content] inside [viewportSize] minus the chrome [insets] (left, top, right, bottom px). */
    fun fit(content: Bounds?, viewportSize: Size, insets: Rect = Rect.Zero) {
        val availableWidth = viewportSize.width - insets.left - insets.right
        val availableHeight = viewportSize.height - insets.top - insets.bottom
        if (content == null || content.width <= 0f || content.height <= 0f || availableWidth <= 0f || availableHeight <= 0f) {
            scale = 1f
            offset = Offset(insets.left + DEFAULT_MARGIN * density, insets.top + DEFAULT_MARGIN * density)
        } else {
            val fitScale = min(availableWidth / (content.width * density), availableHeight / (content.height * density))
            scale = fitScale.coerceIn(MIN_SCALE, MAX_FIT_SCALE)
            val w = content.width * pxPerUnit
            val h = content.height * pxPerUnit
            offset = Offset(
                insets.left + (availableWidth - w) / 2f - content.left * pxPerUnit,
                insets.top + (availableHeight - h) / 2f - content.top * pxPerUnit,
            )
        }
        isInitialized = true
    }

    companion object {
        const val MIN_SCALE = 0.2f
        const val MAX_SCALE = 5f
        private const val MAX_FIT_SCALE = 1.25f
        private const val DEFAULT_MARGIN = 32f
    }
}

@Composable
fun rememberViewportState(): ViewportState {
    val density = LocalDensity.current.density
    return remember(density) { ViewportState(density) }
}

/** Union of all item bounds, or `null` for an empty board. */
fun contentBounds(bounds: List<Bounds>): Bounds? {
    if (bounds.isEmpty()) return null
    return Bounds(bounds.minOf { it.left }, bounds.minOf { it.top }, bounds.maxOf { it.right }, bounds.maxOf { it.bottom }).inflate(24f)
}
