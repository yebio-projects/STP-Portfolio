package dto

import kotlinx.serialization.Serializable
import model.Graph
import model.Point

@Serializable
data class GraphDTO(
    val points: List<PointDTO>,
    val edges: List<EdgeDTO>
)

// Converts a Graph object to a GraphDTO.
fun Graph.toDTO(): GraphDTO {
    // Creates a Map<Point, Int> that assigns an ID to every Point object in the Graph.
    val pointIds = getPoints().withIndex().associate { (id, point) ->
        point to id
    }

    return GraphDTO(
        // Converts the Point List into a Point DTO List.
        points = getPoints().map { point ->
            point.toDTO(pointIds.getValue(point))
        },
        // Converts the Edge List into an Edge DTO List.
        edges = getEdges().map { edge ->
            edge.toDTO(pointIds)
        }
    )
}

// Converts a GraphDTO to a Graph object (by returning just the Graph of a GraphDomainResult object).
fun GraphDTO.toDomain(): Graph {
    return toDomainWithPoints().graph
}

// Defines a return container containing the Graph object and a Point lookup Map<Int, Point>.
internal data class GraphDomainResult(
    val graph: Graph,
    val pointsById: Map<Int, Point>
)

// Converts a Graph DTO into a GraphDomainResult (which includes a Graph and a lookup map).
internal fun GraphDTO.toDomainWithPoints(): GraphDomainResult {
    // Defines a new Graph object.
    val graph = Graph()
    // Converts every PointDTO into a Point and stores it by its saved ID.
    val pointsById = points.associate { pointDTO ->
        pointDTO.id to pointDTO.toDomain(graph)
    }

    // Converts each Edge DTO in the List to an Edge object and assigns it to the Graph.
    // Setting the start and end point is handled in Edge.toDomain().
    edges.forEach { edgeDTO ->
        graph.addEdge(edgeDTO.toDomain(pointsById, graph))
    }

    return GraphDomainResult(
        graph = graph,
        pointsById = pointsById
    )
}
