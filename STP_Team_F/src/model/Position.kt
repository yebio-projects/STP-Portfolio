package model

import kotlin.math.sqrt

data class Position(
    val x: Double,
    val y: Double
) {
    fun distanceTo(point: Point): Double {
        val dx = point.getX() - x
        val dy = point.getY() - y
        return sqrt(dx * dx + dy * dy)
    }

    fun interpolateTo(target: Point, t: Double): Position {
        val newX = x + (target.getX() - x) * t
        val newY = y + (target.getY() - y) * t
        return Position(newX, newY)
    }
}

fun Point.toPosition(): Position = Position(getX(), getY())
