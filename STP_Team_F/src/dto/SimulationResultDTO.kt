package dto

import kotlinx.serialization.Serializable
import model.SimpleSimulationResult

@Serializable
data class SimulationResultDTO(
    val isCongested: Boolean,
    val isDeadlocked: Boolean,
    val totalVehiclesSpawned: Int,
    val arrivedVehiclesCount: Int,
    val averageSpeedKmh: Double,
    val simulationDurationSeconds: Double
)

fun SimpleSimulationResult.toDTO() = SimulationResultDTO(
    isCongested = isCongested,
    isDeadlocked = isDeadlocked,
    totalVehiclesSpawned = totalVehiclesSpawned,
    arrivedVehiclesCount = arrivedVehiclesCount,
    averageSpeedKmh = averageSpeedKmh,
    simulationDurationSeconds = simulationDurationSeconds
)

fun SimulationResultDTO.toDomain() = SimpleSimulationResult(
    isCongested = isCongested,
    isDeadlocked = isDeadlocked,
    totalVehiclesSpawned = totalVehiclesSpawned,
    arrivedVehiclesCount = arrivedVehiclesCount,
    averageSpeedKmh = averageSpeedKmh,
    simulationDurationSeconds = simulationDurationSeconds
)
