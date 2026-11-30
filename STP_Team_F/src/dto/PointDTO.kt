package dto

import kotlinx.serialization.Serializable
import model.Graph
import model.Point

@Serializable
data class PointDTO(
    val id: Int,
    val x: Double,
    val elevation: Int = 0,
    val y: Double
)

// Converts a Point object to a Point DTO.
// The ID is typically assigned by a Map<Point, Int> created before in Graph.toDTO().
fun Point.toDTO(id: Int): PointDTO {
    return PointDTO(
        id = id,
        x = getX(),
        elevation = getElevation(),
        y = getY()
    )
}

// Converts a Point DTO to a Point object.
fun PointDTO.toDomain(graph: Graph): Point {
    return Point(
        x = x,
        y = y,
        elevation = elevation,
        graph = graph
    )
}
