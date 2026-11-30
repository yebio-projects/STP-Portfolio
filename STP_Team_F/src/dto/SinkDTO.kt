package dto

import kotlinx.serialization.Serializable
import model.Graph
import model.Sink

@Serializable
data class SinkDTO(
    val x: Double,
    val y: Double,
    val elevation: Int = 0,
    val color: String,
    val receivedCount: Int,
    val screenX: Double = -1.0,
    val screenY: Double = -1.0
)

// Converts a Sink object to a Sink DTO.
fun Sink.toDTO(): SinkDTO {
    return SinkDTO(
        x = getX(),
        y = getY(),
        elevation= getElevation(),
        color = getColor(),
        receivedCount = getReceivedCount(),
        screenX = getScreenX(),
        screenY = getScreenY()
    )
}

// Converts a Sink DTO to a Sink object.
fun SinkDTO.toDomain(graph: Graph): Sink {
    return Sink(
        x = x,
        y = y,
        color = color,
        elevation = elevation,
        receivedCount = receivedCount,
        graph = graph,
        screenX = if (screenX >= 0.0) screenX else x,
        screenY = if (screenY >= 0.0) screenY else y
    )
}
