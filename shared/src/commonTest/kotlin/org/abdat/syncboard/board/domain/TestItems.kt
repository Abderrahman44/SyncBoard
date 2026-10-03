package org.abdat.syncboard.board.domain

import kotlin.random.Random
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point

/** Small item builders shared by the sync tests. */
object TestItems {

    fun text(id: String, x: Float = 0f, text: String = "t", ink: InkColor = InkColor.Black): TextItem =
        TextItem(ItemId(id), text, Bounds(x, 0f, x + 10f, 10f), ink)

    fun stroke(id: String, points: Int = 3, x: Float = 0f): FreehandStroke =
        FreehandStroke(ItemId(id), List(points) { Point(x + it, it.toFloat()) }, InkColor.Blue, StrokeWidth.Thin)

    /** A random item of a random type, with the given id. */
    fun random(random: Random, id: ItemId): CanvasItem {
        val x = random.nextInt(-500, 500).toFloat()
        val y = random.nextInt(-500, 500).toFloat()
        val ink = InkColor.entries[random.nextInt(InkColor.entries.size)]
        return when (random.nextInt(3)) {
            0 -> FreehandStroke(id, List(random.nextInt(2, 8)) { Point(x + it, y + it) }, ink, StrokeWidth.Thin)
            1 -> ShapeItem(id, ShapeKind.entries[random.nextInt(ShapeKind.entries.size)], Point(x, y), Point(x + 40f, y + 30f), ink, StrokeWidth.Medium)
            else -> TextItem(id, "t${random.nextInt(100)}", Bounds(x, y, x + 20f, y + 10f), ink)
        }
    }

    /** The same item moved and recolored at random; its type never changes. */
    fun mutate(random: Random, item: CanvasItem): CanvasItem =
        item.translate(random.nextInt(-50, 50).toFloat(), random.nextInt(-50, 50).toFloat())
            .recolor(InkColor.entries[random.nextInt(InkColor.entries.size)])
}
