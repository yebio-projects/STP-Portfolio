package dto

import kotlinx.serialization.Serializable
import model.Point
import model.RoadNetwork
import model.Vehicle

@Serializable
data class VehicleDTO(
    val type: VehicleTypeDTO,
    val currentPointId: Int,
    val color: String,
    val id: Int,
    val pathPointIds: List<Int>
)

// Converts a Vehicle object to a Vehicle DTO.
fun Vehicle.toDTO(pointIds: Map<Point, Int>): VehicleDTO {
    return VehicleDTO(
        type = getType().toDTO(),
        currentPointId = pointIds.getValue(getCurrentPoint()),
        color = getColor(),
        id = getId(),
        // Creates an ordered List of all the point IDs of the Points on the path.
        // The ID is typically assigned by a Map<Point, Int> created in RoadNetwork.toDTO().
        pathPointIds = getPath().map { point ->
            pointIds.getValue(point)
        }
    )
}

// Converts a Vehicle DTO to a Vehicle object.
fun VehicleDTO.toDomain(pointsById: Map<Int, Point>, roadNetwork: RoadNetwork): Vehicle {
    return Vehicle(
        type = type.toDomain(),
        currentPoint = pointsById.getValue(currentPointId),
        color = color,
        id = id,
        // The RoadNetwork object has to exist already to implement a Vehicle from a DTO.
        roadNetwork = roadNetwork,
        // The path is reconstructed from pathPointIds using the given Map<Int, Point>.
        // Conversion to MutableList in order to fit the Vehicle class.
        path = pathPointIds.map { pointId ->
            pointsById.getValue(pointId)
        }.toMutableList(),
        targetTransition = null
    )
}
