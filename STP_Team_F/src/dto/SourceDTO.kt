package dto

import kotlinx.serialization.Serializable
import model.Graph
import model.Source

@Serializable
data class SourceDTO(
    val x: Double,
    val y: Double,
    val elevation:Int = 0,
    val direction: Double,
    val spawnCount: Int,
    val vehicleSpawnQueue: List<VehicleTypeDTO> = emptyList(),
    val vehicleTypeParameters: List<VehicleTypeDTO> = emptyList(),
    val screenX: Double = -1.0,
    val screenY: Double = -1.0
)

// Converts a Source object to a Source DTO.
fun Source.toDTO(): SourceDTO {
    return SourceDTO(
        x = getX(),
        y = getY(),
        elevation=getElevation(),
        direction = getDirection(),
        spawnCount = getSpawnCount(),
        vehicleSpawnQueue = getVehicleSpawnQueue().map { it.toDTO() },
        vehicleTypeParameters = getVehicleTypeParametersList().map { it.toDTO() },
        screenX = getScreenX(),
        screenY = getScreenY()
    )
}

// Converts a Source DTO to a Source object.
fun SourceDTO.toDomain(graph: Graph): Source {
    return Source(
        x = x,
        y = y,
        elevation=elevation,
        direction = direction,
        spawnCount = spawnCount,
        graph = graph,
        vehicleSpawnQueue = vehicleSpawnQueue.map { it.toDomain() }.toMutableList(),
        vehicleTypeParametersList = vehicleTypeParameters.map { it.toDomain() }.toMutableList(),
        screenX = if (screenX >= 0.0) screenX else x,
        screenY = if (screenY >= 0.0) screenY else y
    )
}
