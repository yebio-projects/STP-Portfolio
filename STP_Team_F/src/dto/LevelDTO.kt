package dto

import kotlinx.serialization.Serializable
import model.Graph
import model.Level

@Serializable
data class LevelDTO(
    val id: Int,
    val description: String,
    val sinks: List<SinkDTO> = emptyList(),
    val sink: SinkDTO? = null,
    val sources: List<SourceDTO> = emptyList(),
    val source: SourceDTO? = null,
    val roadNetwork: RoadNetworkDTO,
    val savedAt: String? = null,
    val saveStateId: String? = null,
    val simulationResults: List<SimulationResultDTO> = emptyList()
)

// Converts a Level object to a Level DTO.
fun Level.toDTO(): LevelDTO {
    return LevelDTO(
        id = getId(),
        description = getDescription(),
        sinks = getSinks().map { sink -> sink.toDTO() },
        sources = getSources().map { source -> source.toDTO() },
        source = getSources().firstOrNull()?.toDTO(),
        roadNetwork = getRoadNetwork().toDTO(),
        savedAt = getSavedAt(),
        saveStateId = getSaveStateId(),
        simulationResults = getSimulationResults().map { result -> result.toDTO() }
    )
}

// Converts a Level DTO to a Level object.
fun LevelDTO.toDomain(): Level {
    val tempRoadNetwork = roadNetwork.toDomain()
    // If the temporary RoadNetwork has no Graph, create one and assign it.
    // "also" returns the newly created Graph after assigning it to the RoadNetwork.
    val reconstructedGraph = tempRoadNetwork.getGraph() ?: Graph().also { graph ->
        tempRoadNetwork.setGraph(graph)
    }

    // Sets the "basic values" and the (optional) Source/Sink of the Level object.
    val level = Level(
        id = id,
        description = description,
        sinks = (sinks.ifEmpty { listOfNotNull(sink) })
            .map { sink -> sink.toDomain(Graph()) },
        sources = (sources.ifEmpty { listOfNotNull(source) })
            .map { source -> source.toDomain(Graph()) }
    )

    // Copies the reconstructed Graph and Vehicles from the temporary RoadNetwork to the real Level's RoadNetwork.
    level.getRoadNetwork().setGraph(reconstructedGraph)
    tempRoadNetwork.getVehicles().forEach { vehicle ->
        level.getRoadNetwork().addVehicle(vehicle)
    }
    level.setSavedAt(savedAt)
    level.setSaveStateId(saveStateId)
    level.setSimulationResults(simulationResults.map { result -> result.toDomain() })

    return level
}
