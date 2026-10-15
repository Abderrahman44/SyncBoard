package org.abdat.syncboard.assistant.domain

/**
 * One item an agent asks for, as it arrived: names and numbers are checked by the board tools
 * (board-tools spec "Adding items"). `(x, y)` is the top-left corner in world units.
 */
sealed interface ItemSpec {
    data class Text(val text: String, val x: Double, val y: Double, val fontSize: Double? = null, val color: String? = null) : ItemSpec

    data class Latex(val source: String, val x: Double, val y: Double, val color: String? = null) : ItemSpec

    data class Graph(
        val curves: List<Curve>,
        val x: Double,
        val y: Double,
        val xMin: Double? = null,
        val xMax: Double? = null,
        val width: Double? = null,
        val height: Double? = null,
    ) : ItemSpec {
        data class Curve(val source: String, val color: String? = null)
    }

    data class Shape(
        val kind: String,
        val fromX: Double,
        val fromY: Double,
        val toX: Double,
        val toY: Double,
        val color: String? = null,
        val width: String? = null,
    ) : ItemSpec
}
