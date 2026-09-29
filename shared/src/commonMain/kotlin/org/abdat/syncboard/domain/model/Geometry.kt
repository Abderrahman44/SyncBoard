package org.abdat.syncboard.domain.model

import kotlin.math.max
import kotlin.math.min

/** A point in board (world) coordinates. Kept free of UI types so the domain stays platform-neutral. */
data class Point(val x: Float, val y: Float) {
    operator fun plus(other: Point) = Point(x + other.x, y + other.y)
    operator fun minus(other: Point) = Point(x - other.x, y - other.y)

    fun scaledFrom(anchor: Point, factor: Float) = Point(anchor.x + (x - anchor.x) * factor, anchor.y + (y - anchor.y) * factor)
}

data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val center: Point get() = Point((left + right) / 2f, (top + bottom) / 2f)

    operator fun contains(point: Point): Boolean =
        point.x in left..right && point.y in top..bottom

    fun inflate(amount: Float) = Bounds(left - amount, top - amount, right + amount, bottom + amount)

    fun translate(dx: Float, dy: Float) = Bounds(left + dx, top + dy, right + dx, bottom + dy)

    /** Uniform scale around [anchor]; the result never collapses below [minSize]. */
    fun scale(anchor: Point, factor: Float, minSize: Float = 8f): Bounds {
        val safe = max(factor, minSize / max(min(width, height), 0.001f))
        return Bounds(
            left = anchor.x + (left - anchor.x) * safe,
            top = anchor.y + (top - anchor.y) * safe,
            right = anchor.x + (right - anchor.x) * safe,
            bottom = anchor.y + (bottom - anchor.y) * safe,
        )
    }

    companion object {
        fun around(points: List<Point>): Bounds {
            if (points.isEmpty()) return Bounds(0f, 0f, 0f, 0f)
            var l = points[0].x; var t = points[0].y; var r = l; var b = t
            for (p in points) {
                l = min(l, p.x); t = min(t, p.y); r = max(r, p.x); b = max(b, p.y)
            }
            return Bounds(l, t, r, b)
        }

        fun of(center: Point, width: Float, height: Float) = Bounds(
            center.x - width / 2f, center.y - height / 2f, center.x + width / 2f, center.y + height / 2f,
        )
    }
}
