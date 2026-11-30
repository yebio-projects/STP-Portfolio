package dto

import kotlinx.serialization.Serializable
import model.Point
import model.RoadNetwork

@Serializable
data class RoadNetworkDTO(
    val graph: GraphDTO?,
    val vehicles: List<VehicleDTO>
)

// Converts a RoadNetwork object to a RoadNetwork DTO.
fun RoadNetwork.toDTO(): RoadNetworkDTO {
    val graph = getGraph()
    // For the Graph assigned to the RoadNetwork, create a Map<Point, Int> that assigns each Point an ID.
    // IDs are assigned from the current order of graph.getPoints().
    val pointIds = graph?.getPoints()?.withIndex()?.associate { (id, point) ->
        point to id
    } ?: emptyMap()

    return RoadNetworkDTO(
        graph = graph?.toDTO(),
        // Transforms every Vehicle in the RoadNetwork into a Vehicle DTO, using the Map constructed beforehand.
        vehicles = getVehicles().map { vehicle ->
            vehicle.toDTO(pointIds)
        }
    )
}

// Converts a RoadNetwork DTO to a RoadNetwork object.
fun RoadNetworkDTO.toDomain(): RoadNetwork {
    val roadNetwork = RoadNetwork()
    // Declares a lookup map for Point objects.
    val pointsById: Map<Int, Point>

    if (graph != null) {
        // Returns a GraphDomainResult for the given Graph DTO.
        val graphDomain = graph.toDomainWithPoints()
        // Splits the GraphDomainResult into a Graph and a Map<Int, Point> to look up the Points.
        roadNetwork.setGraph(graphDomain.graph)
        pointsById = graphDomain.pointsById
    } else {
        // If the Graph is null, the lookup Map is an empty Map.
        pointsById = emptyMap()
    }

    // Converts every Vehicle DTO from the List into a Vehicle object and assigns it to the RoadNetwork object.
    vehicles.forEach { vehicleDTO ->
        vehicleDTO.toDomain(pointsById, roadNetwork)
    }

    return roadNetwork
}
