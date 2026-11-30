package service.renderer

import korlibs.image.bitmap.Bitmap
import korlibs.image.bitmap.NativeImage
import korlibs.image.bitmap.context2d
import korlibs.image.color.Colors
import korlibs.image.text.TextAlignment
import korlibs.korge.input.onClick
import korlibs.korge.view.Container
import korlibs.korge.view.text
import korlibs.korge.view.container
import korlibs.korge.view.graphics
import korlibs.korge.view.image
import korlibs.korge.view.xy
import korlibs.math.geom.Angle
import korlibs.math.geom.vector.LineCap
import korlibs.math.geom.vector.LineJoin
import korlibs.math.geom.vector.StrokeInfo
import model.Graph
import model.Edge
import model.Level
import model.Point
import model.Sink
import model.Source
import model.Transition
import service.VehicleBitmaps
import utils.Colorization
import utils.Colorization.roadCenterColor
import utils.Colorization.roadColorForElevation
import utils.Constants
import utils.PerformanceLog
import utils.UI
import utils.renderSink
import utils.renderSource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class GraphScreenTransform(
    private val minX: Double,
    private val minY: Double,
    private val scale: Double,
    private val offsetX: Double,
    private val offsetY: Double
) {
    fun screenX(worldX: Double): Double = offsetX + (worldX - minX) * scale
    fun screenY(worldY: Double): Double = offsetY + (worldY - minY) * scale
    fun graphX(screenX: Double): Double = (screenX - offsetX) / scale + minX
    fun graphY(screenY: Double): Double = (screenY - offsetY) / scale + minY

    /**
     * Converts a distance from screen pixels into graph coordinate units.
     *
     * Input: [screenDistance] - distance measured in screen pixels.
     * Output: Equivalent distance in graph coordinates.
     */
    fun graphDistance(screenDistance: Double): Double = screenDistance / scale
}

private val DEFAULT_GRAPH_SCREEN_TRANSFORM = GraphScreenTransform(
    minX = 1.0807204803202135,
    minY = 9.1875,
    scale = 12.075847393220855,
    offsetX = 10.0,
    offsetY = 106.03170124639001
)

fun createTableScreenTransform(width: Int, height: Int): GraphScreenTransform {
    val tableWidth = Constants.ROAD_DETECTION_TABLE_WIDTH_CM
    val tableHeight = Constants.ROAD_DETECTION_TABLE_HEIGHT_CM
    val scale = minOf(width / tableWidth, height / tableHeight)
    val offsetX = (width - tableWidth * scale) / 2.0
    val offsetY = (height - tableHeight * scale) / 2.0
    return GraphScreenTransform(
        minX = 0.0,
        minY = 0.0,
        scale = scale,
        offsetX = offsetX,
        offsetY = offsetY
    )
}

data class GraphVals(
    val transform: GraphScreenTransform,
    val graph: Graph,
    val graphSources: List<Source>,
    val graphSinks: List<Sink>,
    val weatherLayer: Container,
    val simulationLayer: Container,
    val transitionLayer: Container,
    var conts: List<SourceDrawContainers>,
    val warningLayer: Container,
    val roadNetworkLayer: Container
)


data class SourceDrawContainers(
    val root: Container, val configWindows: List<Container>
)

private data class EndpointExtensionTarget(
    val x: Double,
    val y: Double,
    val elevation: Int
)

fun Container.startLevel(
    level: Level,
    graph: Graph? = null,
    vehicleBitmaps: VehicleBitmaps = VehicleBitmaps()
): GraphVals {
    val start = System.nanoTime()
    try {
    val graph = prepareGraphForLevel(level, graph)
    val hasRoads = graph.getEdges().isNotEmpty() &&
        graph.getPoints().any { it !is Source && it !is Sink }
    val transform = if (hasRoads) {
        createGraphScreenTransformForLevel(graph, UI.WINDOW_WIDTH, UI.WINDOW_HEIGHT)
    } else {
        DEFAULT_GRAPH_SCREEN_TRANSFORM
    }
    updateEndpointScreenCoordinates(level, transform)
    extendRoadDeadEndsToLevelEndpoints(level, graph, transform)
    val sources = level.getSources()
    val sinks = level.getSinks()
    val graphSources = sources.map { source ->
        Source(
            x = transform.graphX(source.getScreenX()),
            y = transform.graphY(source.getScreenY()),
            elevation = source.getElevation(),
            direction = source.getDirection(),
            spawnCount = source.getSpawnCount(),
            vehicleSpawnQueue = source.getVehicleSpawnQueue().toMutableList(),
            graph = Graph(),
            screenX = source.getScreenX(),
            screenY = source.getScreenY()
        )
    }
    val graphSinks = sinks.map { sink ->
        Sink(
            x = transform.graphX(sink.getScreenX()),
            y = transform.graphY(sink.getScreenY()),
            elevation = sink.getElevation(),
            color = sink.getColor(),
            receivedCount = sink.getReceivedCount(),
            graph = Graph(),
            screenX = sink.getScreenX(),
            screenY = sink.getScreenY()
        )
    }
    val roadNetworkLayer = container()
    if (hasRoads) {
        graph.orientEdgesFromSources(graphSources, graphSinks, level.getTransitions())
        roadNetworkLayer.image(drawGraphToBitmap(graph, UI.WINDOW_WIDTH, UI.WINDOW_HEIGHT, transform))
    }
    val weatherLayer = container()
    val simulationLayer = container()
    val transitionLayer = container()

    transitionLayer.refreshTransitionPoints(
        transitions = level.getTransitions(),
        transform = transform
    )

    // Draw sources and sinks from level
    val drawContainers = sources.map { source -> drawSource(source, vehicleBitmaps) }
    sinks.forEach { sink -> drawSink(sink) }

    val warningLayer = container()
    return GraphVals(
        transform = transform,
        graph = graph,
        graphSources = graphSources,
        graphSinks = graphSinks,
        weatherLayer = weatherLayer,
        simulationLayer = simulationLayer,
        transitionLayer = transitionLayer,
        conts = drawContainers,
        warningLayer = warningLayer,
        roadNetworkLayer = roadNetworkLayer
    )
    } finally {
        PerformanceLog.logIfSlow("RoadNetworkRenderer.startLevel", start)
    }
}

private fun Container.drawSource(
    source: Source,
    vehicleBitmaps: VehicleBitmaps
): SourceDrawContainers {
    val posX = source.getScreenX()
    val posY = source.getScreenY()
    val directionDeg = source.getDirection()
    val root = container { }

    val sourceConfig = SourceConfigService(source, vehicleBitmaps)
    addChild(sourceConfig)

    root.container { drawNearestRoad(source, posX, posY, directionDeg) }
    root.container {
        renderSource(posX, posY, directionDeg)
        onClick {
            if (sourceConfig.visible) {
                SourceConfigService.closeAll()
            } else {
                sourceConfig.show()
            }
        }
    }
    return SourceDrawContainers(
        root = root,
        configWindows = listOf(
            sourceConfig
        )
    )
}

fun Container.refreshConnectionWarnings(
    graphSources: List<Source>,
    graphSinks: List<Sink>,
    transitions: List<Transition>,
    graph: Graph,
    transform: GraphScreenTransform
) {
    removeChildren()

    // Generate warning sign for unconnected source/sink
    val (unconnectedSources, unreachableSinks) = graph.getUnconnectedEndpoints(graphSources, graphSinks, transitions)
    graphSources.forEach { graphSource ->
        if (graphSource in unconnectedSources) drawWarningSign(graphSource.getScreenX(), graphSource.getScreenY())
    }
    graphSinks.forEach { graphSink ->
        if (graphSink in unreachableSinks) drawWarningSign(graphSink.getScreenX(), graphSink.getScreenY())
    }

    // Generate warning sign for dead ends
    val maxEndpointDistance = transform.graphDistance(
        Constants.ROAD_VIEW_ENDPOINT_ALIGNMENT_SCREEN_DISTANCE
    )
    val deadEnds = graph.getOpenRoads(graphSources, graphSinks, maxEndpointDistance)
    deadEnds.forEach { point ->
        drawWarningSign(transform.screenX(point.getX()), transform.screenY(point.getY()))
    }

    // Generate warning sign for invalid sinks / sources
    val maxLooseEndpointDistance =
        maxEndpointDistance * Constants.ROAD_VIEW_ENDPOINT_VALIDATION_DISTANCE_MULTIPLIER
    graphSources.forEach { source ->
        if (!graph.isEndpointCloseToRoad(
            endpoint = source,
            maxDistance = maxLooseEndpointDistance
        )) drawWarningSign(source.getScreenX(), source.getScreenY())
    }
    graphSinks.forEach { graphSink ->
        if (!graph.isEndpointCloseToRoad(
            endpoint = graphSink,
            maxDistance = maxLooseEndpointDistance
        )) drawWarningSign(graphSink.getScreenX(), graphSink.getScreenY())
    }

    // Generate warning sign for invalid transition connections
    graph.getInvalidTransitions(transitions).forEach { transition ->
        drawWarningSign(transform.screenX(transition.getX()), transform.screenY(transition.getY()))
    }
}

private fun Container.drawWarningSign(posX: Double, posY: Double) {
    val warningSignSize = 24
    val screenWidth = UI.WINDOW_WIDTH * UI.SCALE
    val screenHeight = UI.WINDOW_HEIGHT * UI.SCALE

    text("!", warningSignSize, Colorization.warning, alignment = TextAlignment.MIDDLE_CENTER) {
        when {
            // Point on screen edge
            posY == 0.0 && posX <= screenWidth / 2 -> xy(posX + textSize, posY + textSize / 2)
            posY == 0.0 && screenWidth / 2 < posX -> xy(posX - textSize, posY + textSize / 2)

            posX == screenWidth && posY <= screenHeight / 2 -> xy(posX - textSize / 2, posY + textSize)
            posX == screenWidth && screenHeight / 2 < posY -> xy(posX - textSize / 2, posY - textSize)

            posY == screenHeight && screenWidth / 2 <= posX -> xy(posX - textSize, posY - textSize / 2)
            posY == screenHeight && posX < screenWidth / 2 -> xy(posX + textSize, posY - textSize / 2)

            posX == 0.0 && screenHeight / 2 <= posY -> xy(posX + textSize / 2, posY - textSize)
            posX == 0.0 && posY <= screenHeight / 2 -> xy(posX + textSize / 2, posY + textSize)

            // Point near top edge
            0.0 < posY && posY <= textSize && posX <= screenWidth / 2 -> xy(posX + textSize, posY)
            0.0 < posY && posY <= textSize && screenWidth / 2 < posX -> xy(posX - textSize, posY)

            // Else case
            else -> xy(posX, posY - textSize)
        }
    }
}

// Depending on the type and screen position, choose the right visual for the source or sink
private fun Container.drawSink(sink: Sink) {
    val posX = sink.getScreenX()
    val posY = sink.getScreenY()
    val directionDeg = sinkDirectionDegrees(sink)

    container { drawNearestRoad(sink, posX, posY, directionDeg) }
    container { renderSink(posX, posY, directionDeg, sink.getColor()) }
}

/**
 * Rebuilds the visible transition indicators.
 *
 * Incoming transitions are shown in green.
 * Outgoing transitions are shown in red.
 *
 * These colors are only used for visualization and are not part of the
 * transition domain model.
 */
fun Container.refreshTransitionPoints(
    transitions: List<Transition>,
    transform: GraphScreenTransform
) {
    removeChildren()

    val screenWidth = UI.WINDOW_WIDTH.toDouble()
    val screenHeight = UI.WINDOW_HEIGHT.toDouble()
    val lineLength = 40.0
    val lineThickness = 8.0

    transitions.forEach { transition ->
        val screenX = transform.screenX(transition.getX())
        val screenY = transform.screenY(transition.getY())

        val transitionColor = when {
            transition.isSending -> Colors.RED
            else -> Colors.GREEN
        }

        graphics {
            stroke(
                transitionColor,
                StrokeInfo(thickness = lineThickness)
            ) {
                when {
                    /*
                     * Transition at the left or right table edge:
                     * draw a vertical line.
                     */
                    screenX <= lineThickness ||
                        screenX >= screenWidth - lineThickness -> {
                        moveTo(
                            screenX,
                            (screenY - lineLength / 2.0)
                                .coerceAtLeast(0.0)
                        )
                        lineTo(
                            screenX,
                            (screenY + lineLength / 2.0)
                                .coerceAtMost(screenHeight)
                        )
                    }

                    /*
                     * Transition at the top or bottom table edge:
                     * draw a horizontal line.
                     */
                    else -> {
                        moveTo(
                            (screenX - lineLength / 2.0)
                                .coerceAtLeast(0.0),
                            screenY
                        )
                        lineTo(
                            (screenX + lineLength / 2.0)
                                .coerceAtMost(screenWidth),
                            screenY
                        )
                    }
                }
            }
        }
    }
}

/**
 * Determines the outward-facing direction of a sink from its screen-edge position.
 *
 * Input: [sink] - sink with screen coordinates on one of the window edges.
 * Output: Direction in degrees used for drawing and endpoint alignment checks.
 */
fun sinkDirectionDegrees(sink: Sink): Double {
    val posX = sink.getScreenX()
    val posY = sink.getScreenY()
    val screenWidth = UI.WINDOW_WIDTH * UI.SCALE
    val screenHeight = UI.WINDOW_HEIGHT * UI.SCALE

    val onEdge = posX == 0.0 || posX == screenWidth || posY == 0.0 || posY == screenHeight

    if (!onEdge) throw IllegalArgumentException(
        "Position ($posX, $posY) is not on screen Edge"
    )

    return when {
        posX == 0.0 -> 180.0
        posX == screenWidth -> 0.0
        posY == 0.0 -> 270.0
        else -> 90.0
    }
}

private fun Container.drawNearestRoad(
    point: Point, posX: Double, posY: Double, directionDeg: Double
) {
    x = posX
    y = posY
    rotation = Angle.fromDegrees(directionDeg)

    val roadCenterWidth = Constants.ROAD_RENDERER_CENTER_STROKE_WIDTH
    val roadTotalWidth = Constants.ROAD_RENDERER_TOTAL_STROKE_WIDTH
    val linkPos = Constants.ROAD_RENDERER_ENDPOINT_LENGTH / 2.0
    val directionRad = directionDeg * PI / 180.0

    // World coordinates of the road start (opposite side of rect, away from screen edge)
    val startWorldX = if (point is Source) posX + linkPos * cos(directionRad) else posX - linkPos * cos(directionRad)
    val startWorldY = if (point is Source) posY + linkPos * sin(directionRad) else posY - linkPos * sin(directionRad)

    val nearestPoint = nearestPoint(point, startWorldX, startWorldY)

    if (nearestPoint != null) {
        // Convert world point to local container coordinates
        val dx = nearestPoint.getX() - posX
        val dy = nearestPoint.getY() - posY
        val localX = dx * cos(directionRad) + dy * sin(directionRad)
        val localY = -dx * sin(directionRad) + dy * cos(directionRad)

        // Tension controls how long the curve stays in the source direction before bending
        val tension =
            if (point is Source) sqrt((localX - linkPos) * (localX - linkPos) + localY * localY) / 2.0 else sqrt((localX + linkPos) * (localX + linkPos) + localY * localY) / 2.0

        val moveX = if (point is Source) {
            linkPos - Constants.ROAD_RENDERER_ENDPOINT_TRIM
        } else {
            -linkPos + Constants.ROAD_RENDERER_ENDPOINT_TRIM
        }
        val c1x = if (point is Source) linkPos + tension else -linkPos - tension
        val c2x = if (point is Source) localX - tension else localX + tension

        val roadBorderColor = roadColorForElevation(roadElevationForConnection(point, nearestPoint))
        val roadCenter = roadCenterColor()

        graphics {
            stroke(roadBorderColor, StrokeInfo(thickness = roadTotalWidth)) {
                moveTo(moveX, 0.0)
                cubicTo(
                    c1x, 0.0, c2x, localY, localX, localY
                )
            }
            stroke(roadCenter, StrokeInfo(thickness = roadCenterWidth)) {
                moveTo(moveX, 0.0)
                cubicTo(
                    c1x, 0.0, c2x, localY, localX, localY
                )
            }
        }
    }
}

private fun nearestPoint(
    point: Point, startWorldX: Double, startWorldY: Double
): Point? {
    val searchRadius = Constants.ROAD_RENDERER_NEAREST_ROAD_SEARCH_RADIUS
    val result = point.getGraph().getPoints().filter { it !== point }.filter { p ->
            val dx = p.getX() - startWorldX
            val dy = p.getY() - startWorldY
            sqrt(dx * dx + dy * dy) <= searchRadius
        }.minByOrNull { p ->
            val dx = p.getX() - startWorldX
            val dy = p.getY() - startWorldY
            sqrt(dx * dx + dy * dy)
        }
    return result
}

fun createGraphScreenTransform(
    graph: Graph, width: Int, height: Int, padding: Double = Constants.ROAD_RENDERER_GRAPH_PADDING
): GraphScreenTransform {
    val points = graph.getPoints().filter { it !is Source && it !is Sink }
    if (points.isEmpty()) {
        return DEFAULT_GRAPH_SCREEN_TRANSFORM
    }

    val minX = points.minOf { it.getX() }
    val maxX = points.maxOf { it.getX() }
    val minY = points.minOf { it.getY() }
    val maxY = points.maxOf { it.getY() }
    val graphWidth = max(1.0, maxX - minX)
    val graphHeight = max(1.0, maxY - minY)
    val scale = minOf((width - 2 * padding) / graphWidth, (height - 2 * padding) / graphHeight)
    val offsetX = (width - graphWidth * scale) / 2.0
    val offsetY = (height - graphHeight * scale) / 2.0

    return GraphScreenTransform(minX, minY, scale, offsetX, offsetY)
}

fun createGraphScreenTransformForLevel(graph: Graph, width: Int, height: Int): GraphScreenTransform {
    return if (isTableCoordinateGraph(graph)) {
        createTableScreenTransform(width, height)
    } else {
        createGraphScreenTransform(graph, width, height)
    }
}

private fun isTableCoordinateGraph(graph: Graph): Boolean {
    val roadPoints = graph.getPoints().filter { it !is Source && it !is Sink }
    if (roadPoints.isEmpty()) return false

    val tolerance = 2.0
    return roadPoints.all { point ->
        point.getX() >= -tolerance &&
            point.getX() <= Constants.ROAD_DETECTION_TABLE_WIDTH_CM + tolerance &&
            point.getY() >= -tolerance &&
            point.getY() <= Constants.ROAD_DETECTION_TABLE_HEIGHT_CM + tolerance
    }
}

// Function that creates a bitmap of all the edges from a Graph
fun drawGraphToBitmap(
    graph: Graph,
    width: Int,
    height: Int,
    transform: GraphScreenTransform? = null
): Bitmap {
    val start = System.nanoTime()
    try {
    // Use NativeImage to store the bitmap in order to increase performance
    val bitmapImg = NativeImage(width, height)

    // Open a separate drawing context in order to use vector graphics.
    bitmapImg.context2d {
        // Clear background.
        fillStyle = Colors.TRANSPARENT
        fillRect(0, 0, width, height)
    }

    if (graph.getEdges().isEmpty()) {
        return bitmapImg
    }

    val graphTransform = transform ?: createGraphScreenTransform(graph, width, height)

    // Open a separate drawing context in order to use vector graphics.
    bitmapImg.context2d {
        // Set the style of the lines that represent the streets.
        lineCap = LineCap.ROUND
        lineJoin = LineJoin.ROUND

        fun drawEdge(edge: Edge) {
            val startPoint = edge.getStartPoint()
            val target = edge.getEndPoint()

            beginPath()
            moveTo(graphTransform.screenX(startPoint.getX()), graphTransform.screenY(startPoint.getY()))
            lineTo(graphTransform.screenX(target.getX()), graphTransform.screenY(target.getY()))
            stroke()
        }

        lineWidth = Constants.ROAD_RENDERER_TOTAL_STROKE_WIDTH
        for (edge in graph.getEdges()) {
            strokeStyle = roadBorderColorForEdge(edge)
            drawEdge(edge)
        }

        lineWidth = Constants.ROAD_RENDERER_CENTER_STROKE_WIDTH
        strokeStyle = roadCenterColor()
        for (edge in graph.getEdges()) {
            drawEdge(edge)
        }
    }
    return bitmapImg
    } finally {
        PerformanceLog.logIfSlow(
            "RoadNetworkRenderer.drawGraphToBitmap edges=${graph.getEdges().size}",
            start
        )
    }
}

fun roadElevationForConnection(firstPoint: Point, secondPoint: Point): Int {
    return maxOf(firstPoint.getElevation(), secondPoint.getElevation())
}

fun roadBorderColorForEdge(edge: Edge) =
    roadColorForElevation(
        roadElevationForConnection(
            edge.getStartPoint(),
            edge.getEndPoint()
        )
    )

private fun prepareGraphForLevel(level: Level, detectedGraph: Graph? = null): Graph {
    val levelGraph = level.getRoadNetwork().getGraph()
    return detectedGraph ?: levelGraph ?: Graph()
}

fun extendRoadDeadEndsToLevelEndpoints(
    level: Level,
    graph: Graph,
    transform: GraphScreenTransform,
    maxScreenDistance: Double = Constants.ROAD_RENDERER_ENDPOINT_EXTENSION_MAX_DISTANCE_PX
) {
    if (graph.getEdges().isEmpty()) return

    val maxDistance = transform.graphDistance(maxScreenDistance)
    val targets = levelEndpointTargets(level, transform)
    val usedRoadEnds = mutableSetOf<Point>()

    targets.forEach { target ->
        val nearestDeadEnd = graph.getPoints()
            .filter { it !is Source && it !is Sink }
            .filter { point -> graph.getEdges().count { it.getStartPoint() === point || it.getEndPoint() === point } <= 1 }
            .filter { point -> point.getElevation() == target.elevation }
            .filter { it !in usedRoadEnds }
            .map { point -> point to distance(point.getX(), point.getY(), target.x, target.y) }
            .filter { (_, distance) -> distance > 0.0 && distance <= maxDistance }
            .minByOrNull { (_, distance) -> distance }
            ?.first
            ?: return@forEach

        val endpointPoint = Point(target.x, target.y, target.elevation, graph)
        graph.addEdge(Edge(nearestDeadEnd, endpointPoint, nearestDeadEnd.distanceTo(endpointPoint), graph))
        usedRoadEnds.add(nearestDeadEnd)
    }
}

private fun levelEndpointTargets(level: Level, transform: GraphScreenTransform): List<EndpointExtensionTarget> {
    val sourceTargets = level.getSources().map { source ->
        EndpointExtensionTarget(
            x = transform.graphX(source.getScreenX()),
            y = transform.graphY(source.getScreenY()),
            elevation = source.getElevation()
        )
    }
    val sinkTargets = level.getSinks().map { sink ->
        EndpointExtensionTarget(
            x = transform.graphX(sink.getScreenX()),
            y = transform.graphY(sink.getScreenY()),
            elevation = sink.getElevation()
        )
    }
    return sourceTargets + sinkTargets
}

private fun distance(firstX: Double, firstY: Double, secondX: Double, secondY: Double): Double {
    val dx = secondX - firstX
    val dy = secondY - firstY
    return sqrt(dx * dx + dy * dy)
}

private fun updateEndpointScreenCoordinates(level: Level, transform: GraphScreenTransform) {
    level.getSources().forEach { source ->
        if (source.getScreenX() < 0.0) {
            source.setScreenX(transform.screenX(source.getX()))
        }
        if (source.getScreenY() < 0.0) {
            source.setScreenY(transform.screenY(source.getY()))
        }
    }

    level.getSinks().forEach { sink ->
        if (sink.getScreenX() < 0.0) {
            sink.setScreenX(transform.screenX(sink.getX()))
        }
        if (sink.getScreenY() < 0.0) {
            sink.setScreenY(transform.screenY(sink.getY()))
        }
    }
}
