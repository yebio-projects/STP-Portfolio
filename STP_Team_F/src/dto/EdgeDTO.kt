package dto

import kotlinx.serialization.Serializable
import model.Edge
import model.Graph
import model.Point

@Serializable
data class EdgeDTO(
    val startPointId: Int,
    val endPointId: Int,
    val weight: Double
)

// Converts an Edge object to an Edge DTO.
fun Edge.toDTO(pointIds: Map<Point, Int>): EdgeDTO {
    return EdgeDTO(
        // Gets the point IDs of the start and end point using the given Map<Point, Int>.
        startPointId = pointIds.getValue(getStartPoint()),
        endPointId = pointIds.getValue(getEndPoint()),
        weight = getWeight()
    )
}

// Converts an Edge DTO to an Edge object.
fun EdgeDTO.toDomain(pointsById: Map<Int, Point>, graph: Graph): Edge {
    return Edge(
        // Gets the start and end Point objects using a Map<Int, Point>.
        // The Point objects are looked up from the Map<Int, Point> created while loading GraphDTO.
        startPoint = pointsById.getValue(startPointId),
        endPoint = pointsById.getValue(endPointId),
        weight = weight,
        // Because an Edge is implemented into a graph, the graph has to exist beforehand.
        graph = graph
    )
}
