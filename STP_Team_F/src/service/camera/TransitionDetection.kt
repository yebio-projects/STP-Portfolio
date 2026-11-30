package service.camera

import model.Graph
import model.Point
import model.Sink
import model.Source
import model.Transition
import service.server.FieldCoordinate
import service.server.ServerField
import service.server.ServerTransition
import service.server.TransitionPoint
import service.server.gridCoordinateOf
import utils.Constants
import kotlin.math.abs
import kotlin.math.sqrt

enum class TableEdge {
    LEFT,
    RIGHT,
    BOTTOM,
    TOP
}

data class RequiredTransition(
    val fromFieldId: String,
    val toFieldId: String,
    /** Coordinate normalized to the local coordinate system of [fromFieldId]. */
    val coordinate: TransitionPoint,
    val level: Int,
    val currentFieldEdge: TableEdge,
    val roadEnd: Point,
    /** Existing server transition that satisfies the exact identity and distance rules. */
    val reusedTransition: ServerTransition? = null
) {
    fun distanceTo(existing: ServerTransition): Double {
        val dx = (coordinate.x - existing.coordinate.x) * Constants.ROAD_DETECTION_TABLE_WIDTH_CM
        val dy = (coordinate.y - existing.coordinate.y) * Constants.ROAD_DETECTION_TABLE_HEIGHT_CM
        return sqrt(dx * dx + dy * dy)
    }

    fun matches(
        existing: ServerTransition,
        maxDistanceCm: Double = Constants.SERVER_TRANSITION_MATCH_DISTANCE_CM
    ): Boolean {
        return existing.fromFieldId == fromFieldId &&
            existing.toFieldId == toFieldId &&
            existing.level == level &&
            existing.biDirectionalWay &&
            distanceTo(existing) <= maxDistanceCm
    }
}

class TransitionDetector(
    private val tableWidthCm: Double = Constants.ROAD_DETECTION_TABLE_WIDTH_CM,
    private val tableHeightCm: Double = Constants.ROAD_DETECTION_TABLE_HEIGHT_CM,
    private val edgeToleranceCm: Double = Constants.SERVER_TRANSITION_EDGE_TOLERANCE_CM,
    private val endpointExclusionDistanceCm: Double =
        Constants.SERVER_TRANSITION_ENDPOINT_EXCLUSION_DISTANCE_CM
) {
    fun detectRequiredTransitions(
        graph: Graph,
        sources: List<Source>,
        sinks: List<Sink>,
        currentField: ServerField,
        worldFields: List<ServerField>,
        existingTransitions: List<ServerTransition> = emptyList()
    ): List<RequiredTransition> {
        val protectedEndpoints: List<Point> = sources + sinks
        val currentGrid = gridCoordinateOf(currentField, worldFields)

        return graph.getPoints()
            .asSequence()
            .filter { it !is Source && it !is Sink && it !is Transition }
            .filter { point -> graph.getEdges().count { it.touches(point) } == 1 }
            .filter { point -> protectedEndpoints.none { it.distanceTo(point) <= endpointExclusionDistanceCm } }
            .mapNotNull { roadEnd ->
                val edge = detectEdge(roadEnd) ?: return@mapNotNull null
                val neighbor = findActiveNeighbor(edge, currentGrid, currentField, worldFields)
                    ?: return@mapNotNull null
                buildRequiredTransition(roadEnd, edge, currentField, neighbor, worldFields)
            }
            .toList()
            .map { required ->
                required.copy(
                    reusedTransition = existingTransitions
                        .filter(required::matches)
                        .minByOrNull(required::distanceTo)
                )
            }
    }

    private fun detectEdge(point: Point): TableEdge? {
        val distances = listOf(
            TableEdge.LEFT to abs(point.getX()),
            TableEdge.RIGHT to abs(tableWidthCm - point.getX()),
            TableEdge.TOP to abs(point.getY()),
            TableEdge.BOTTOM to abs(tableHeightCm - point.getY())
        ).filter { (_, distance) -> distance <= edgeToleranceCm }

        val nearestDistance = distances.minOfOrNull { it.second } ?: return null
        val nearestEdges = distances.filter { (_, distance) -> abs(distance - nearestDistance) < 1e-9 }
        return nearestEdges.singleOrNull()?.first
    }

    private fun findActiveNeighbor(
        edge: TableEdge,
        currentGrid: FieldCoordinate,
        currentField: ServerField,
        worldFields: List<ServerField>
    ): ServerField? {
        val target = when (edge) {
            TableEdge.LEFT -> FieldCoordinate(currentGrid.x - 1, currentGrid.y)
            TableEdge.RIGHT -> FieldCoordinate(currentGrid.x + 1, currentGrid.y)
            TableEdge.BOTTOM -> FieldCoordinate(currentGrid.x, currentGrid.y - 1)
            TableEdge.TOP -> FieldCoordinate(currentGrid.x, currentGrid.y + 1)
        }
        return worldFields.firstOrNull { field ->
            field.fieldId != currentField.fieldId && field.active &&
                gridCoordinateOf(field, worldFields) == target
        }
    }

    private fun buildRequiredTransition(
        roadEnd: Point,
        edge: TableEdge,
        currentField: ServerField,
        neighbor: ServerField,
        worldFields: List<ServerField>
    ): RequiredTransition {
        val currentGrid = gridCoordinateOf(currentField, worldFields)
        val neighborGrid = gridCoordinateOf(neighbor, worldFields)
        val currentIsFrom = currentGrid.x < neighborGrid.x || currentGrid.y < neighborGrid.y
        val fromField = if (currentIsFrom) currentField else neighbor
        val toField = if (currentIsFrom) neighbor else currentField

        val currentLocalCoordinate = TransitionPoint(
            x = when (edge) {
                TableEdge.LEFT -> 0.0
                TableEdge.RIGHT -> 1.0
                else -> (roadEnd.getX() / tableWidthCm).coerceIn(0.0, 1.0)
            },
            y = when (edge) {
                TableEdge.BOTTOM -> 0.0
                TableEdge.TOP -> 1.0
                else -> (1.0 - roadEnd.getY() / tableHeightCm).coerceIn(0.0, 1.0)
            }
        )

        val coordinateRelativeToFrom = if (currentIsFrom) {
            currentLocalCoordinate
        } else {
            when (edge) {
                TableEdge.LEFT, TableEdge.RIGHT ->
                    TransitionPoint(1.0 - currentLocalCoordinate.x, currentLocalCoordinate.y)
                TableEdge.BOTTOM, TableEdge.TOP ->
                    TransitionPoint(currentLocalCoordinate.x, 1.0 - currentLocalCoordinate.y)
            }
        }

        return RequiredTransition(
            fromFieldId = fromField.fieldId,
            toFieldId = toField.fieldId,
            coordinate = coordinateRelativeToFrom,
            level = roadEnd.getElevation(),
            currentFieldEdge = edge,
            roadEnd = roadEnd
        )
    }

    private fun model.Edge.touches(point: Point): Boolean =
        getStartPoint() === point || getEndPoint() === point
}
