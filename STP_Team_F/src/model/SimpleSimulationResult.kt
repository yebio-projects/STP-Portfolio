package model

/** Statistical result of one completed simulation run. */
data class SimpleSimulationResult(
    val isCongested: Boolean,
    val isDeadlocked: Boolean,
    val totalVehiclesSpawned: Int,
    val arrivedVehiclesCount: Int,
    val averageSpeedKmh: Double,
    val simulationDurationSeconds: Double
)
