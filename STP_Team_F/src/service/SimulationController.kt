package service

import korlibs.image.bitmap.Bitmap
import korlibs.io.lang.CloseableCancellable
import korlibs.io.lang.cancel
import korlibs.korge.view.Container
import korlibs.korge.view.addUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import model.Edge
import model.Graph
import model.Level
import model.Point
import model.Position
import model.Sink
import model.Source
import model.Transition
import model.Vehicle
import model.VehicleType
import model.toPosition
import model.SimpleSimulationResult
import service.renderer.GraphScreenTransform
import service.renderer.VehicleRenderer
import service.server.ServerConnectionService
import service.server.WebSocketMessage
import utils.Constants
import utils.Constants.CAR_BRAKING_DECELERATION
import utils.Constants.DEADLOCK_THRESHOLD_SECONDS
import utils.Constants.DEBUG_SIMULATION
import utils.Constants.GRAVITY
import utils.Constants.INTERSECTION_APPROACH_DISTANCE_IN_METERS
import utils.Constants.INTERSECTION_BRAKING_BUFFER_IN_METERS
import utils.Constants.INTERSECTION_EXIT_DISTANCE_IN_METERS
import utils.Constants.INTERSECTION_STOP_DISTANCE_IN_METERS
import utils.Constants.MIN_FOLLOWING_DISTANCE_IN_METERS
import utils.Constants.MIN_PROGRESS_PER_SECOND
import utils.Constants.MOTORCYCLE_BRAKING_DECELERATION
import utils.Constants.OCCUPIED_EDGE_WEIGHT
import utils.Constants.POSITION_TOLERANCE_IN_METERS
import utils.Constants.SIMULATION_SPEED
import utils.Constants.SIMULATION_GRAPH_UNITS_PER_METER
import utils.Constants.SIMULATION_STEP_SECONDS
import utils.Constants.TRUCK_BRAKING_DECELERATION
import utils.PerformanceLog
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.time.DurationUnit
import utils.Constants.mu


/**
 * Stores optional vehicle bitmap assets for cars, motorcycles and trucks.
 *
 * Nullable bitmap fields allow tests and fallback rendering to work without loading PNG resources.
 */
data class VehicleBitmaps(
    /** Blue car bitmap. */
    val blueCarBitmap: Bitmap? = null,

    /** Red car bitmap. */
    val redCarBitmap: Bitmap? = null,

    /** Yellow car bitmap. */
    val yellowCarBitmap: Bitmap? = null,

    /** Green car bitmap. */
    val greenCarBitmap: Bitmap? = null,

    /** White car bitmap. */
    val whiteCarBitmap: Bitmap? = null,

    /** Blue motorcycle bitmap. */
    val blueMotorcycleBitmap: Bitmap? = null,

    /** Red motorcycle bitmap. */
    val redMotorcycleBitmap: Bitmap? = null,

    /** Yellow motorcycle bitmap. */
    val yellowMotorcycleBitmap: Bitmap? = null,

    /** Green motorcycle bitmap. */
    val greenMotorcycleBitmap: Bitmap? = null,

    /** White motorcycle bitmap. */
    val whiteMotorcycleBitmap: Bitmap? = null,

    /** Blue truck bitmap. */
    val blueTruckBitmap: Bitmap? = null,

    /** Red truck bitmap. */
    val redTruckBitmap: Bitmap? = null,

    /** Yellow truck bitmap. */
    val yellowTruckBitmap: Bitmap? = null,

    /** Green truck bitmap. */
    val greenTruckBitmap: Bitmap? = null,

    /** White truck bitmap. */
    val whiteTruckBitmap: Bitmap? = null
)

class SimulationController(
    private val level: Level,
    private val simulationLayer: Container,
    private val visualGraph: Graph,
    private val pathPoints: List<Point> = emptyList(),
    private val sourcePathsByColor: Map<Source, Map<String, List<Point>>> = emptyMap(),
    private val graphSourcesByLevelSource: Map<Source, Source> = emptyMap(),
    private val graphSinks: List<Sink> = emptyList(),
    private val onSimulationFinished: (SimpleSimulationResult) -> Unit = {},
    transform: GraphScreenTransform,
    pixelsPerMeter: Double = 4.8,
    vehicleBitmaps: VehicleBitmaps = VehicleBitmaps()
    ) {

    private data class SourceSimulationState(
        val source: Source,
        val graphSource: Source,
        val pathsByColor: Map<String, List<Point>>,
        var spawnCount: Int,
        val vehicleCountByKey: MutableMap<Pair<String, VehicleType>, Int>,
        val nextSpawnTimeByKey: MutableMap<Pair<String, VehicleType>, Double>,
        val blockedSinceByKey: MutableMap<Pair<String, VehicleType>, Double> = mutableMapOf()
    )

    private data class PointKey(
        val x: Double,
        val y: Double,
        val elevation: Int
    ) : Comparable<PointKey> {
        override fun compareTo(other: PointKey): Int {
            compareValuesBy(this, other, PointKey::elevation, PointKey::x, PointKey::y).let { result ->
                if (result != 0) return result
            }
            return 0
        }
    }

    private data class DirectedEdgeKey(
        val start: PointKey,
        val end: PointKey
    )

    private data class UndirectedEdgeKey(
        val first: PointKey,
        val second: PointKey
    )

    internal data class CurveKey(val previous: Point, val current: Point, val next: Point)

    private enum class SpawnOutcome { SKIP, BLOCKED, SPAWNED, CONGESTION }

    private data class CurveLimit(
        val point: Point,
        val distanceMeters: Double,
        val speedLimitMetersPerSecond: Double
    )

    private val activeVehicles = mutableListOf<Vehicle>()
    private val vehicleViews = mutableMapOf<Vehicle, Container>()
    private val curveRadiusByKey = mutableMapOf<CurveKey, Double>()
    private val curveKeysByVehicleId = mutableMapOf<Int, List<CurveKey>>()
    private val renderer = VehicleRenderer(
        pixelsPerMeter,
        transform,
        vehicleBitmaps
    )


    private var updater: CloseableCancellable? = null
    private var nextVehicleId = 1

    private val sourceStates = mutableListOf<SourceSimulationState>()

    private var inGameElapsedSeconds = 0.0
    private var simulationAccumulator = 0.0
    private var simulationStepCount = 0L

    private var congestionOccurred = false
    private var deadlockOccurred = false
    private var totalVehiclesSpawned = 0
    private var arrivedVehiclesCount = 0
    private var totalSpeedAccumulatorKmh = 0.0
    private var speedSampleCount = 0.0

    companion object {
        private const val INTERSECTION_QUEUE_JOIN_LOOKAHEAD_SECONDS = 1.0
        private const val FREE_INTERSECTION_BRAKING_FACTOR = 1.1
        private const val CURVE_LOOKAHEAD_BUFFER_IN_METERS = 20.0
        private const val CURVE_AREA_EPSILON = 0.00001
        private const val CONGESTION_WARNING_VOLUME_LOW = 0.1
        private const val CONGESTION_WARNING_VOLUME_MEDIUM = 0.5
        private const val CONGESTION_WARNING_VOLUME_HIGH = 1.0
    }

    private val vehicleLastPositions = mutableMapOf<Int, Position>()
    private val vehicleStuckTimers = mutableMapOf<Int, Double>()

    /**
     * Initializes and starts the simulation loop.
     * Resets previous states, spawns vehicles based on source configurations,
     * and continuously updates vehicle positions and physics each frame.
     *
     * Input: None.
     * Output: No return value. Starts the continuous simulation updater.
     */
    fun startSimulation() {
        val start = System.nanoTime()
        try {
        // end the current simulation
        stopSimulation(showResultScreen = false)
        require(SIMULATION_SPEED > 0) {
            "Simulation speed must be greater than zero."
        }
        require(SIMULATION_STEP_SECONDS.isFinite()) {
            "Simulation step must be finite and greater than zero."
        }

        // Registers a callback for remote vehicle arrival events and dispatches handling on the main thread
        ServerConnectionService.activeOnlineClient()?.onVehicleSource = { msg ->
            CoroutineScope(Dispatchers.Main).launch {
                handleRemoteVehicleSpawn(msg)
            }
        }

        val roadNetwork = level.getRoadNetwork()

        sourceStates.clear()
        if (DEBUG_SIMULATION) {
            printGraphDebugAnalysis(roadNetwork.getGraph() ?: visualGraph, roadNetwork)
        }
        congestionOccurred = false
        deadlockOccurred = false
        totalVehiclesSpawned = 0
        arrivedVehiclesCount = 0
        totalSpeedAccumulatorKmh = 0.0
        speedSampleCount = 0.0
        vehicleLastPositions.clear()
        vehicleStuckTimers.clear()

        val configuredSources = level.getSources()

        configuredSources.forEach { source ->
            val graphSource = graphSourcesByLevelSource[source] ?: source

            val fallbackPathsByColor = source.getVehicleSpawnQueue()
                .map { it.getColor() }
                .distinct()
                .associateWith { pathPoints }

            val pathsForSource = when {
                sourcePathsByColor.isNotEmpty() -> sourcePathsByColor[source].orEmpty()
                pathPoints.isNotEmpty() -> fallbackPathsByColor
                else -> emptyMap()
            }

            val countByKey = source.getVehicleSpawnQueue()
                .groupBy { Pair(it.getColor(), it) }
                .mapValues { (_, list) -> list.size }
                .toMutableMap()

            sourceStates.add(
                SourceSimulationState(
                    source = source,
                    graphSource = graphSource,
                    pathsByColor = pathsForSource,
                    spawnCount = 0,
                    vehicleCountByKey = countByKey,
                    nextSpawnTimeByKey = countByKey.keys
                        .associateWith { (_, type) -> type.getTimeDiff() }
                        .toMutableMap(),
                    blockedSinceByKey = mutableMapOf()
                )
            )
        }

        // start the simulation
        updater = simulationLayer.addUpdater { dt ->
            simulationAccumulator +=
                dt.toDouble(DurationUnit.SECONDS) * SIMULATION_SPEED

            while (
                updater != null &&
                simulationAccumulator >= SIMULATION_STEP_SECONDS
            ) {
                simulationAccumulator -= SIMULATION_STEP_SECONDS
                updateSimulation()
            }
        }
        } finally {
            PerformanceLog.logIfSlow(
                "SimulationController.startSimulation sources=${sourceStates.size}",
                start
            )
        }
    }

    private fun updateSimulation() {
        simulationStepCount++
        inGameElapsedSeconds = simulationStepCount * SIMULATION_STEP_SECONDS

        if (trySpawnVehicles()) return

        // check physical rules and street rules
        val ruleLimits = applyRules(activeVehicles)

        val intersectionStopDistance =
            metersToGraphDistance(INTERSECTION_STOP_DISTANCE_IN_METERS)

        val intersectionExitDistance =
            metersToGraphDistance(INTERSECTION_EXIT_DISTANCE_IN_METERS)

        activeVehicles.toList().forEach { vehicle ->
            vehicle.update(
                ruleLimits.speedLimits[vehicle.getId()],
                inGameElapsedSeconds,
                intersectionStopDistance,
                intersectionExitDistance,
                ruleLimits.maxTravelDistances[vehicle.getId()],
                brakingDeceleration(vehicle),
                metersToGraphDistance(1.0)
            )

            totalSpeedAccumulatorKmh += vehicle.getCurrentSpeed() * 3.6 * SIMULATION_STEP_SECONDS
            speedSampleCount += SIMULATION_STEP_SECONDS

            // check, if sink is reached
            if (vehicle.getPath().isEmpty()) {
                arrivedVehiclesCount++

                // if the vehicles last Point in the Path is a Transition the Vehicle is sent
                // with the Websocket
                if (vehicle.getTargetTransition() != null) {
                    handleDeparture(vehicle, vehicle.getTargetTransition()!!)
                }

                removeVehicle(vehicle)
            } else {
                vehicleViews[vehicle]?.let { view ->
                    renderer.updateView(view, vehicle)
                }
            }
        }

        checkDeadlock()
        if (updater == null) return

        if (isSimulationFinished()) {
            stopSimulation()
            return
        }

        updateCongestionWarningSound()
    }

    private fun trySpawnVehicles(): Boolean {
        outer@ for (sourceState in sourceStates) {
            val sortedKeys = sourceState.vehicleCountByKey.entries
                .sortedWith(compareBy(
                    { (key, _) -> sourceState.nextSpawnTimeByKey[key] ?: 0.0 },
                    { (key, _) -> key.first + key.second.getName() }
                ))
            for ((key, count) in sortedKeys) {
                when (trySpawnVehicleForKey(sourceState, key, count)) {
                    SpawnOutcome.SPAWNED -> break@outer
                    SpawnOutcome.CONGESTION -> return true
                    SpawnOutcome.BLOCKED -> break
                    SpawnOutcome.SKIP -> { }
                }
            }
        }
        return false
    }

    private fun trySpawnVehicleForKey(
        sourceState: SourceSimulationState,
        key: Pair<String, VehicleType>,
        count: Int
    ): SpawnOutcome {
        if (count <= 0) return SpawnOutcome.SKIP
        val (color, type) = key
        val nextAllowedTime = sourceState.nextSpawnTimeByKey[key] ?: 0.0
        if (inGameElapsedSeconds < nextAllowedTime) return SpawnOutcome.SKIP
        val path = findBestPathForSpawn(sourceState, type)
        if (path.isEmpty()) return SpawnOutcome.SKIP
        val pathAtTransition = path.last() as? Transition
        if (!hasMinimumSpawnDistance(type, path)) return handleBlockedSpawn(sourceState, key)
        sourceState.blockedSinceByKey.remove(key)
        val vehicle = Vehicle(
            type = type,
            currentPoint = path.first(),
            color = color,
            id = nextVehicleId++,
            roadNetwork = level.getRoadNetwork(),
            path = path.drop(1).toMutableList(),
            initialSpeed = type.getSpawnSpeed() / 3.6,
            pathAtTransition
        )
        assignCurveKeysToVehicle(vehicle, path)
        activeVehicles.add(vehicle)
        level.getRoadNetwork().addVehicle(vehicle)
        totalVehiclesSpawned++
        vehicleViews[vehicle] = renderer.run { simulationLayer.createVehicleView(vehicle) }
        sourceState.vehicleCountByKey[key] = count - 1
        sourceState.spawnCount++
        sourceState.source.setSpawnCount(sourceState.source.getSpawnCount() + 1)
        sourceState.nextSpawnTimeByKey[key] = inGameElapsedSeconds + type.getTimeDiff()
        return SpawnOutcome.SPAWNED
    }

    private fun handleBlockedSpawn(
        sourceState: SourceSimulationState,
        key: Pair<String, VehicleType>
    ): SpawnOutcome {
        val lastBlockedTime = sourceState.blockedSinceByKey[key]
        val startTime = lastBlockedTime ?: inGameElapsedSeconds
        if (lastBlockedTime == null) {
            sourceState.blockedSinceByKey[key] = inGameElapsedSeconds
        }
        val blockedDuration = inGameElapsedSeconds - startTime
        if (blockedDuration >= DEADLOCK_THRESHOLD_SECONDS) {
            congestionOccurred = true
            stopSimulation()
            return SpawnOutcome.CONGESTION
        }
        return SpawnOutcome.BLOCKED
    }

    /**
     * This Method is sending the vehicle to the neighboring table of the Transition.
     */
    fun handleDeparture(vehicle: Vehicle, transition: Transition) {
        val client = ServerConnectionService.activeOnlineClient()
        if (client != null) {
            CoroutineScope(Dispatchers.IO).launch {
                client.vehicleDeparture(vehicle, transition)
            }

        }
    }

    /**
     * Finds the best path for a vehicle spawn.
     * Input: The source state and vehicle type.
     * Output: The calculated path.
     */
    private fun findBestPathForSpawn(
        sourceState: SourceSimulationState,
        nextType: VehicleType
    ): List<Point> {
        val matchingSinks = graphSinks.filter { sink ->
            sink.getColor() == nextType.getColor()
        }

        val transitions = level.getTransitions()
        val hasOutgoingTransition = transitions.any { transition ->
            transition.isSending
        }

        /*
         * Use the old fallback only when neither a matching sink nor an outgoing
         * transition exists.
         */
        if (matchingSinks.isEmpty() && !hasOutgoingTransition) {
            return sourceState.pathsByColor[nextType.getColor()].orEmpty()
        }
        val occupiedEdges = findOccupiedEdges()
        val oldWeights = occupiedEdges.associateWith { edge -> edge.getWeight() }

        try {
            occupiedEdges.forEach { edge ->
                edge.setWeight(OCCUPIED_EDGE_WEIGHT)
            }

            val dynamicPath = visualGraph.getBestPath(
                source = sourceState.graphSource,
                sinks = matchingSinks,
                transitions = transitions
            )

            if (dynamicPath.isNotEmpty()) {
                return dynamicPath
            }
        } finally {
            oldWeights.forEach { (edge, oldWeight) ->
                edge.setWeight(oldWeight)
            }
        }

        return sourceState.pathsByColor[nextType.getColor()].orEmpty()
    }

    /**
     * Returns all graph edges that are currently occupied.
     * Input: None.
     * Output: A set of occupied edges.
     */
    private fun findOccupiedEdges(): Set<Edge> {
        return activeVehicles.mapNotNull { vehicle ->
            val currentPoint = vehicle.getCurrentPoint()
            val nextPoint = vehicle.getPath().firstOrNull() ?: return@mapNotNull null

            visualGraph.getEdges().firstOrNull { edge ->
                edge.getStartPoint() === currentPoint &&
                    edge.getEndPoint() === nextPoint
            }
        }.toSet()
    }

    private fun printGraphDebugAnalysis(graph: Graph, roadNetwork: model.RoadNetwork) {
        val points = graph.getPoints()
        val edges = graph.getEdges()
        val intersections = points
            .filter { roadNetwork.isIntersection(it) }
            .sortedWith(compareBy<Point> { it.getElevation() }.thenBy { it.getX() }.thenBy { it.getY() })

        println("Graph analysis: ${points.size} points, ${edges.size} edges")
        println("Found ${intersections.size} intersections:")
        intersections.forEachIndexed { index, intersection ->
            println(
                "  #${index + 1} ${formatPoint(intersection)} degree=${degreeOf(graph, intersection)}"
            )
        }

        printDuplicateDirectedEdges(edges)
        printDuplicateUndirectedEdges(edges)
    }

    private fun printDuplicateDirectedEdges(edges: List<Edge>) {
        val duplicates = edges
            .groupBy { DirectedEdgeKey(it.getStartPoint().toPointKey(), it.getEndPoint().toPointKey()) }
            .filterValues { it.size > 1 }

        println("Duplicate directed edge groups: ${duplicates.size}")
        duplicates.forEach { (key, duplicateEdges) ->
            println("  ${formatPointKey(key.start)} -> ${formatPointKey(key.end)} count=${duplicateEdges.size}")
        }
    }

    private fun printDuplicateUndirectedEdges(edges: List<Edge>) {
        val duplicates = edges
            .groupBy { edge ->
                val start = edge.getStartPoint().toPointKey()
                val end = edge.getEndPoint().toPointKey()
                if (start <= end) {
                    UndirectedEdgeKey(start, end)
                } else {
                    UndirectedEdgeKey(end, start)
                }
            }
            .filterValues { it.size > 1 }

        println("Duplicate undirected edge groups: ${duplicates.size}")
        duplicates.forEach { (key, duplicateEdges) ->
            println("  ${formatPointKey(key.first)} <-> ${formatPointKey(key.second)} count=${duplicateEdges.size}")
        }
    }

    private fun degreeOf(graph: Graph, point: Point): Int {
        return graph.getEdges()
            .count { it.getStartPoint() === point || it.getEndPoint() === point }
    }

    private fun Point.toPointKey(): PointKey {
        return PointKey(getX(), getY(), getElevation())
    }

    private fun formatPoint(point: Point): String {
        return formatPointKey(point.toPointKey())
    }

    private fun formatPointKey(point: PointKey): String {
        return "(x=${formatDouble(point.x)}, y=${formatDouble(point.y)}, elevation=${point.elevation})"
    }

    private fun formatDouble(value: Double): String {
        return "%.3f".format(value)
    }

    // here all logical checks are applied to the vehicles one after the other.
    private data class RuleLimits(
        val speedLimits: Map<Int, Double>,
        val maxTravelDistances: Map<Int, Double>
    )

    /**
     * Applies all traffic and safety rules.
     * Input: The active vehicles and delta time.
     * Output: The calculated rule limits.
     */
    private fun applyRules(
        activeVehicles: List<Vehicle>,
    ): RuleLimits {
        val speedLimits =
            calculateFollowingSpeedLimits(activeVehicles).toMutableMap()

        val maxTravelDistances =
            calculateFollowingTravelLimits(activeVehicles).toMutableMap()

        val intersectionSpeedLimits =
            calculateIntersectionSpeedLimits(activeVehicles)

        intersectionSpeedLimits.forEach { (vehicleId, intersectionLimit) ->
            speedLimits[vehicleId] =
                min(speedLimits[vehicleId] ?: intersectionLimit, intersectionLimit)
        }

        val curveSpeedLimits = calculateCurveSpeedLimits(activeVehicles)
        curveSpeedLimits.forEach { (vehicleId, curveLimit) ->
            speedLimits[vehicleId] =
                min(speedLimits[vehicleId] ?: curveLimit, curveLimit)
        }

        return RuleLimits(speedLimits, maxTravelDistances)
    }

    private data class UpcomingIntersection(
        val intersection: Point,
        val incomingPoint: Point,
        val distance: Double
    )

    // Calculates the maximum braking deceleration either limited by the VehicleType or the weather
    private fun brakingDeceleration(vehicle: Vehicle): Double {
        return min(vehicleBrakingLimit(vehicle.getType()), mu * GRAVITY)
    }

    // Returns the VehicleType-dependent braking limit
    private fun vehicleBrakingLimit(type: VehicleType): Double {
        return when (type.getName()) {
            "Truck" -> TRUCK_BRAKING_DECELERATION
            "Motorcycle" -> MOTORCYCLE_BRAKING_DECELERATION
            else -> CAR_BRAKING_DECELERATION
        }
    }

    /**
     * Calculates speed limits for vehicles approaching intersections.
     * Input: The active vehicles.
     * Output: A map of vehicle IDs and speed limits.
     */
    private fun calculateIntersectionSpeedLimits(
        activeVehicles: List<Vehicle>
    ): Map<Int, Double> {
        val roadNetwork = level.getRoadNetwork()
        val stopDistanceBeforeIntersection =
            metersToGraphDistance(INTERSECTION_STOP_DISTANCE_IN_METERS)

        val speedLimits = mutableMapOf<Int, Double>()

        activeVehicles.forEach { vehicle ->
            val upcomingIntersection =
                findUpcomingIntersection(vehicle) ?: return@forEach

            val approachDistance = intersectionApproachDistance(vehicle)

            if (
                upcomingIntersection.distance > approachDistance &&
                !roadNetwork.isVehicleWaitingForIntersection(
                    vehicle,
                    upcomingIntersection.intersection
                )
            ) {
                return@forEach
            }

            val availableStoppingDistance =
                upcomingIntersection.distance - stopDistanceBeforeIntersection
            val availableStoppingDistanceMeters = graphDistanceToMeters(availableStoppingDistance)

            val brakingDeceleration = brakingDeceleration(vehicle)

            if (
                roadNetwork.canEnterIntersection(
                    vehicle,
                    upcomingIntersection.incomingPoint,
                    upcomingIntersection.intersection,
                    inGameElapsedSeconds
                )
            ) {
                calculateIntersectionBrakingSpeedLimit(
                    availableStoppingDistanceMeters,
                    brakingDeceleration * FREE_INTERSECTION_BRAKING_FACTOR,
                    stopAtIntersection = false
                )?.let { freeIntersectionLimit ->
                    speedLimits[vehicle.getId()] = freeIntersectionLimit
                }
                return@forEach
            }

            speedLimits[vehicle.getId()] = calculateIntersectionBrakingSpeedLimit(
                availableStoppingDistanceMeters,
                brakingDeceleration,
                stopAtIntersection = true
            ) ?: 0.0

            if (!isAtIntersectionQueueJoinDistance(vehicle.getType(), availableStoppingDistance)) {
                return@forEach
            }

            roadNetwork.registerIntersectionWait(
                vehicle,
                upcomingIntersection.incomingPoint,
                upcomingIntersection.intersection
            )

            if (
                !roadNetwork.isFirstWaitingVehicle(
                    vehicle,
                    upcomingIntersection.incomingPoint,
                    upcomingIntersection.intersection
                )
            ) {
                return@forEach
            }
        }

        return speedLimits
    }

    private fun calculateIntersectionBrakingSpeedLimit(
        availableStoppingDistance: Double,
        brakingDeceleration: Double,
        stopAtIntersection: Boolean
    ): Double? {
        if (brakingDeceleration <= 0.0) return null
        if (availableStoppingDistance <= 0.0) {
            return if (stopAtIntersection) 0.0 else null
        }

        return sqrt(2.0 * brakingDeceleration * availableStoppingDistance)
    }

    private fun isAtIntersectionQueueJoinDistance(
        type: VehicleType,
        availableStoppingDistance: Double
    ): Boolean {
        val queueJoinDistance = calculateIntersectionQueueJoinDistance(type)

        return availableStoppingDistance <= queueJoinDistance
    }


    private fun calculateIntersectionQueueJoinDistance(type: VehicleType): Double {
        val maxSpeedMetersPerSecond = type.getMaxSpeed() / 3.6
        return metersToGraphDistance(maxSpeedMetersPerSecond * INTERSECTION_QUEUE_JOIN_LOOKAHEAD_SECONDS)
    }

    /**
     * Calculates the distance at which a vehicle should react to an intersection.
     * Input: The vehicle.
     * Output: The approach distance.
     */
    private fun intersectionApproachDistance(vehicle: Vehicle): Double {
        val brakingDeceleration = brakingDeceleration(vehicle)
        val brakingDistance = if (brakingDeceleration <= 0.0) {
            0.0
        } else {
            metersToGraphDistance(
                vehicle.getCurrentSpeed() *
                    vehicle.getCurrentSpeed() /
                    (2.0 * brakingDeceleration)
            )
        }

        val minimumApproachDistance =
            metersToGraphDistance(INTERSECTION_APPROACH_DISTANCE_IN_METERS)

        val stopDistanceBeforeIntersection =
            metersToGraphDistance(INTERSECTION_STOP_DISTANCE_IN_METERS)

        val brakingBuffer =
            metersToGraphDistance(INTERSECTION_BRAKING_BUFFER_IN_METERS)

        return maxOf(
            minimumApproachDistance,
            brakingDistance + stopDistanceBeforeIntersection + brakingBuffer
        )
    }

    /**
     * Finds the next intersection on the vehicle's path.
     * Input: The vehicle.
     * Output: The upcoming intersection or null.
     */
    private fun findUpcomingIntersection(
        vehicle: Vehicle
    ): UpcomingIntersection? {
        val roadNetwork = level.getRoadNetwork()

        var traveledDistance = 0.0
        var segmentStart = vehicle.getCurrentPosition()
        var previousGraphPoint = vehicle.getCurrentPoint()

        vehicle.getPath().forEach { waypoint ->
            traveledDistance += segmentStart.distanceTo(waypoint)

            if (roadNetwork.isIntersection(waypoint)) {
                return UpcomingIntersection(
                    intersection = waypoint,
                    incomingPoint = previousGraphPoint,
                    distance = traveledDistance
                )
            }

            previousGraphPoint = waypoint
            segmentStart = waypoint.toPosition()
        }

        return null
    }

    /**
     * Calculates the maximum travel distances between vehicles.
     * Input: The active vehicles.
     * Output: A map of vehicle IDs and travel distances.
     */
    private fun calculateFollowingSpeedLimits(
        activeVehicles: List<Vehicle>,
    ): Map<Int, Double> {
        val speedLimits = mutableMapOf<Int, Double>()

        for (i in activeVehicles.indices) {
            val vehicleA = activeVehicles[i]
            val vehicleID = vehicleA.getId()

            for (j in activeVehicles.indices) {
                if (i == j) continue

                val vehicleB = activeVehicles[j]

                val centerDistance = distanceAlongPathToPosition(
                    startPosition = vehicleA.getCurrentPosition(),
                    path = vehicleA.getPath(),
                    targetPosition = vehicleB.getCurrentPosition()
                ) ?: continue

                if (centerDistance <= 0.0) continue

                val edgeDistance =
                    centerDistance -
                        (getVehicleRadius(vehicleA) + getVehicleRadius(vehicleB))

                val availableClosingDistance =
                    edgeDistance - minFollowingDistance()
                val availableClosingDistanceMeters = graphDistanceToMeters(availableClosingDistance)

                val leaderSpeed = vehicleB.getCurrentSpeed()
                val brakingDeceleration = brakingDeceleration(vehicleA)
                val speedLimit = if (availableClosingDistanceMeters <= 0.0) {
                    leaderSpeed
                } else {
                    sqrt(
                        leaderSpeed * leaderSpeed +
                            2.0 * brakingDeceleration * availableClosingDistanceMeters
                    )
                }

                val currentLimit = speedLimits[vehicleID]
                speedLimits[vehicleID] = min(currentLimit ?: speedLimit, speedLimit)
            }
        }

        return speedLimits
    }

    internal fun curveRadius(previous: Point, current: Point, next: Point): Double? {
        val a = previous.distanceTo(current)
        val b = current.distanceTo(next)
        val c = next.distanceTo(previous)
        if (a <= 0.0 || b <= 0.0 || c <= 0.0) return null

        val area = abs(
            previous.getX() * (current.getY() - next.getY()) +
                current.getX() * (next.getY() - previous.getY()) +
                next.getX() * (previous.getY() - current.getY())
        ) / 2.0
        if (area < CURVE_AREA_EPSILON) return null

        return (a * b * c) / (4.0 * area)
    }

    private fun cachedCurveRadius(previous: Point, current: Point, next: Point): Double? {
        val key = CurveKey(previous, current, next)
        curveRadiusByKey[key]?.let { return it }

        val radius = curveRadius(previous, current, next) ?: return null
        curveRadiusByKey[key] = radius
        return radius
    }

    internal fun curveSpeedLimit(vehicle: Vehicle, radius: Double): Double {
        if (radius <= 0.0) return 0.0

        val vehicleMaximumSpeed = vehicle.getType().getMaxSpeed() / 3.6
        return min(vehicleMaximumSpeed, sqrt(mu * GRAVITY * radius))
    }

    internal fun distanceAlongRouteToPoint(vehicle: Vehicle, targetPoint: Point): Double? {
        if (targetPoint === vehicle.getCurrentPoint()) {
            return if (vehicle.getCurrentPosition().distanceTo(targetPoint) <= metersToGraphDistance(
                    POSITION_TOLERANCE_IN_METERS
                )
            ) {
                0.0
            } else {
                null
            }
        }

        var traveledDistance = 0.0
        var segmentStart = vehicle.getCurrentPosition()
        vehicle.getPath().forEach { waypoint ->
            traveledDistance += segmentStart.distanceTo(waypoint)
            if (waypoint === targetPoint) {
                return traveledDistance
            }
            segmentStart = waypoint.toPosition()
        }

        return null
    }

    internal fun curveKeysForRoute(route: List<Point>): List<CurveKey> {
        if (route.size < 3) return emptyList()

        return route.windowed(3)
            .mapNotNull { (previous, current, next) ->
                cachedCurveRadius(previous, current, next)?.let { CurveKey(previous, current, next) }
            }
    }

    private fun assignCurveKeysToVehicle(vehicle: Vehicle, route: List<Point>) {
        curveKeysByVehicleId[vehicle.getId()] = curveKeysForRoute(route)
    }

    internal fun hasCurveKeysForVehicle(vehicleId: Int): Boolean {
        return curveKeysByVehicleId.containsKey(vehicleId)
    }

    internal fun curveKeyCountForVehicle(vehicleId: Int): Int {
        return curveKeysByVehicleId[vehicleId]?.size ?: 0
    }

    private fun findUpcomingCurveLimits(vehicle: Vehicle): List<CurveLimit> {
        val vehicleMaximumSpeed = vehicle.getType().getMaxSpeed() / 3.6

        return curveKeysByVehicleId[vehicle.getId()]
            .orEmpty()
            .mapNotNull { key ->
                val radiusGraphDistance = curveRadiusByKey[key] ?: return@mapNotNull null
                val distanceGraph = distanceAlongRouteToPoint(vehicle, key.current) ?: return@mapNotNull null
                val radiusMeters = graphDistanceToMeters(radiusGraphDistance)
                val speedLimit = curveSpeedLimit(vehicle, radiusMeters)
                if (speedLimit >= vehicleMaximumSpeed) return@mapNotNull null

                CurveLimit(
                    point = key.current,
                    distanceMeters = graphDistanceToMeters(distanceGraph),
                    speedLimitMetersPerSecond = speedLimit
                )
            }
            .sortedBy { it.distanceMeters }
    }

    private fun calculateCurveSpeedLimits(activeVehicles: List<Vehicle>): Map<Int, Double> {
        val speedLimits = mutableMapOf<Int, Double>()

        activeVehicles.forEach { vehicle ->
            val brakingDeceleration = brakingDeceleration(vehicle)
            if (brakingDeceleration <= 0.0) return@forEach

            val brakingDistance = vehicle.getCurrentSpeed().pow(2.0) / (2.0 * brakingDeceleration)
            val lookaheadDistance = brakingDistance + CURVE_LOOKAHEAD_BUFFER_IN_METERS
            val speedLimit = findUpcomingCurveLimits(vehicle)
                .asSequence()
                .filter { it.distanceMeters <= lookaheadDistance }.minOfOrNull { curveLimit ->
                    sqrt(
                        curveLimit.speedLimitMetersPerSecond.pow(2.0) +
                            2.0 * brakingDeceleration * curveLimit.distanceMeters
                    )
                }
                ?: return@forEach

            speedLimits[vehicle.getId()] = speedLimit
        }

        return speedLimits
    }

    /**
     * Calculates the maximum travel distances between vehicles.
     * Input: The active vehicles.
     * Output: A map of vehicle IDs and travel distances.
     */
    private fun calculateFollowingTravelLimits(
        activeVehicles: List<Vehicle>
    ): Map<Int, Double> {
        val maxTravelDistances = mutableMapOf<Int, Double>()

        for (i in activeVehicles.indices) {
            val vehicleA = activeVehicles[i]
            val vehicleID = vehicleA.getId()

            for (j in activeVehicles.indices) {
                if (i == j) continue

                val vehicleB = activeVehicles[j]

                val centerDistance = distanceAlongPathToPosition(
                    startPosition = vehicleA.getCurrentPosition(),
                    path = vehicleA.getPath(),
                    targetPosition = vehicleB.getCurrentPosition()
                ) ?: continue

                if (centerDistance <= 0.0) continue

                val edgeDistance =
                    centerDistance -
                        (getVehicleRadius(vehicleA) + getVehicleRadius(vehicleB))

                val maxTravelDistance =
                    (edgeDistance - minFollowingDistance()).coerceAtLeast(0.0)

                val currentLimit = maxTravelDistances[vehicleID]
                maxTravelDistances[vehicleID] =
                    min(currentLimit ?: maxTravelDistance, maxTravelDistance)
            }
        }

        return maxTravelDistances
    }

    /**
     * Checks whether a vehicle can be spawned safely.
     * Input: The vehicle type and path.
     * Output: True if enough space is available, otherwise false.
     */
    private fun hasMinimumSpawnDistance(
        type: VehicleType,
        path: List<Point>
    ): Boolean {
        val spawnPosition = path.first().toPosition()
        val remainingPath = path.drop(1)
        val spawnRadius = getVehicleRadius(type)

        return activeVehicles.none { vehicle ->
            val centerDistance = distanceAlongPathToPosition(
                startPosition = spawnPosition,
                path = remainingPath,
                targetPosition = vehicle.getCurrentPosition()
            ) ?: return@none false

            val edgeDistance =
                centerDistance - (spawnRadius + getVehicleRadius(vehicle))

            edgeDistance < minFollowingDistance()
        }
    }

    /**
     * Calculates the distance along a path to a target position.
     * Input: The start position, path, and target position.
     * Output: The distance or null if the target is not on the path.
     */
    private fun distanceAlongPathToPosition(
        startPosition: Position,
        path: List<Point>,
        targetPosition: Position
    ): Double? {
        var traveledDistance = 0.0
        var segmentStart = startPosition

        path.forEach { waypoint ->
            val distanceOnSegment =
                distanceFromSegmentStartIfOnSegment(
                    segmentStart,
                    waypoint,
                    targetPosition
                )

            if (distanceOnSegment != null) {
                return traveledDistance + distanceOnSegment
            }

            traveledDistance += segmentStart.distanceTo(waypoint)
            segmentStart = waypoint.toPosition()
        }

        return null
    }

    /**
     * Checks whether a position lies on a segment.
     * Input: The segment start, segment end, and target position.
     * Output: The distance from the segment start or null.
     */
    private fun distanceFromSegmentStartIfOnSegment(
        segmentStart: Position,
        segmentEnd: Point,
        targetPosition: Position
    ): Double? {
        val segmentX = segmentEnd.getX() - segmentStart.x
        val segmentY = segmentEnd.getY() - segmentStart.y

        val segmentLengthSquared =
            segmentX * segmentX + segmentY * segmentY

        if (segmentLengthSquared == 0.0) return null

        val segmentLength = sqrt(segmentLengthSquared)

        val targetX = targetPosition.x - segmentStart.x
        val targetY = targetPosition.y - segmentStart.y

        val projection =
            (targetX * segmentX + targetY * segmentY) / segmentLengthSquared

        val positionTolerance =
            metersToGraphDistance(POSITION_TOLERANCE_IN_METERS)

        val projectionTolerance =
            positionTolerance / segmentLength

        if (
            projection < -projectionTolerance ||
            projection > 1.0 + projectionTolerance
        ) {
            return null
        }

        val clampedProjection = projection.coerceIn(0.0, 1.0)

        val projectedX =
            segmentStart.x + clampedProjection * segmentX

        val projectedY =
            segmentStart.y + clampedProjection * segmentY

        val perpendicularDistance = sqrt(
            (targetPosition.x - projectedX) *
                (targetPosition.x - projectedX) +
                (targetPosition.y - projectedY) *
                (targetPosition.y - projectedY)
        )

        if (perpendicularDistance > positionTolerance) return null

        return sqrt(
            (projectedX - segmentStart.x) *
                (projectedX - segmentStart.x) +
                (projectedY - segmentStart.y) *
                (projectedY - segmentStart.y)
        )
    }

    /**
     * Checks whether vehicles are stuck for too long.
     * Input: The delta time.
     * Output: No return value.
     */
    private fun checkDeadlock() {
        for (vehicle in activeVehicles) {
            val id = vehicle.getId()
            val pos = vehicle.getCurrentPosition()
            val last = vehicleLastPositions[id]

            if (last != null) {
                val dx = pos.x - last.x
                val dy = pos.y - last.y
                val moved = sqrt(dx * dx + dy * dy)

                if (moved < metersToGraphDistance(MIN_PROGRESS_PER_SECOND) * SIMULATION_STEP_SECONDS) {
                    vehicleStuckTimers[id] =
                        (vehicleStuckTimers[id] ?: 0.0) + SIMULATION_STEP_SECONDS
                } else {
                    vehicleStuckTimers[id] = 0.0
                }

                if (
                    (vehicleStuckTimers[id] ?: 0.0) >=
                    DEADLOCK_THRESHOLD_SECONDS
                ) {
                    deadlockOccurred = true
                    stopSimulation()
                    return
                }
            }
            vehicleLastPositions[id] = pos
        }
    }

    // * calculates a vehicle's collision radius based on its type.
    private fun getVehicleRadius(vehicle: Vehicle): Double {
        return getVehicleRadius(vehicle.getType())
    }

    private fun getVehicleRadius(type: VehicleType): Double {
        return metersToGraphDistance(type.getLength()) / 2
    }

    private fun minFollowingDistance(): Double {
        return metersToGraphDistance(MIN_FOLLOWING_DISTANCE_IN_METERS)
    }

    private fun metersToGraphDistance(meters: Double): Double {
        return meters * SIMULATION_GRAPH_UNITS_PER_METER
    }

    internal fun graphDistanceToMeters(graphDistance: Double): Double {
        val graphDistancePerMeter = metersToGraphDistance(1.0)
        require(graphDistancePerMeter > 0.0) { "Graph distance scale must be positive." }
        return graphDistance / graphDistancePerMeter
    }

    private fun isSimulationFinished() =
        sourceStates.all { sourceState ->
            sourceState.vehicleCountByKey.values.all { it <= 0 }
        } && activeVehicles.isEmpty()

    private fun updateCongestionWarningSound() {
        val longestTimer = longestActiveCongestionTimer()

        if (longestTimer == null) {
            SoundEffects.stopCongestionWarning()
            return
        }

        SoundEffects.startCongestionWarning(congestionWarningVolumeForTimer(longestTimer))
    }

    private fun longestActiveCongestionTimer(): Double? {
        val sourceBlockedTimers = sourceStates.asSequence()
            .flatMap { sourceState ->
                sourceState.blockedSinceByKey.values.asSequence()
                    .map { blockedSince -> inGameElapsedSeconds - blockedSince }
            }
            .toList()

        val activeVehicleStuckTimers = vehicleStuckTimers.values.asSequence()
            .filter { timer -> timer > 0.0 }
            .toList()

        return (sourceBlockedTimers + activeVehicleStuckTimers).maxOrNull()
    }

    internal fun congestionWarningVolumeForTimer(timerSeconds: Double): Double {
        val progress = timerSeconds / DEADLOCK_THRESHOLD_SECONDS

        return when {
            progress >= 2.0 / 3.0 -> CONGESTION_WARNING_VOLUME_HIGH
            progress >= 1.0 / 3.0 -> CONGESTION_WARNING_VOLUME_MEDIUM
            else -> CONGESTION_WARNING_VOLUME_LOW
        }
    }

    /**
     * Stops the simulation and clears all active vehicles.
     * Input: None.
     * Output: No return value.
     */
    fun stopSimulation(showResultScreen: Boolean = true) {
        val wasRunning = updater != null
        val finalInGameSeconds = inGameElapsedSeconds

        SoundEffects.stopCongestionWarning()
        updater?.cancel()
        updater = null
        inGameElapsedSeconds = 0.0
        simulationAccumulator = 0.0
        simulationStepCount = 0L

        vehicleViews.values.forEach { it.removeFromParent() }
        vehicleViews.clear()

        activeVehicles.toList().forEach { vehicle ->
            level.getRoadNetwork().removeVehicle(vehicle)
        }

        activeVehicles.clear()
        curveRadiusByKey.clear()
        curveKeysByVehicleId.clear()
        level.getRoadNetwork().resetIntersectionStates()

        vehicleLastPositions.clear()
        vehicleStuckTimers.clear()
        sourceStates.forEach { sourceState ->
            sourceState.blockedSinceByKey.clear()
        }

        if (wasRunning && showResultScreen) {
            onSimulationFinished(
                SimpleSimulationResult(
                    isCongested = congestionOccurred,
                    isDeadlocked = deadlockOccurred,
                    totalVehiclesSpawned = totalVehiclesSpawned,
                    arrivedVehiclesCount = arrivedVehiclesCount,
                    averageSpeedKmh = if (speedSampleCount > 0) totalSpeedAccumulatorKmh / speedSampleCount else 0.0,
                    simulationDurationSeconds = finalInGameSeconds
                )
            )
        }
    }

    /**
     *  Handles incoming remote vehicle spawn messages:
     *  parses vehicle properties, reconstructs vehicle type,
     *  computes spawn path from transition, and adds it to the simulation.
     */
    internal fun handleRemoteVehicleSpawn(msg: WebSocketMessage) {

        val vehicleJson = msg.vehicleProperties ?: return
        val vehicleProperties = vehicleJson.jsonObject

        val typeName = vehicleProperties["type"]?.jsonPrimitive?.content?: return
        val speed = vehicleProperties["currentSpeed"]?.jsonPrimitive?.doubleOrNull ?: 0.0

        val colorObj = vehicleProperties["color"]?.jsonObject ?: return

        val r = colorObj["r"]?.jsonPrimitive?.int ?: 0
        val g = colorObj["g"]?.jsonPrimitive?.int ?: 0
        val b = colorObj["b"]?.jsonPrimitive?.int ?: 0

        val type = when (typeName.lowercase()) {
            "car" -> VehicleType(
                "Car",
                4.0,
                colorToName(r, g, b),
                Constants.DEFAULT_CAR_MAX_SPEED,
                Constants.DEFAULT_CAR_MAX_ACCELERATION,
                Constants.DEFAULT_CAR_STARTING_SPEED,
                Constants.DEFAULT_CAR_FREQUENCY
            )

            "bike","motorcycle" -> VehicleType(
                "Bike",
                2.0,
                colorToName(r, g, b),
                Constants.DEFAULT_BIKE_MAX_SPEED,
                Constants.DEFAULT_BIKE_MAX_ACCELERATION,
                Constants.DEFAULT_BIKE_STARTING_SPEED,
                Constants.DEFAULT_BIKE_FREQUENCY
            )

            else ->
                VehicleType(
                    "Truck",
                    8.0,
                    colorToName(r, g, b),
                    Constants.DEFAULT_TRUCK_MAX_SPEED,
                    Constants.DEFAULT_TRUCK_MAX_ACCELERATION,
                    Constants.DEFAULT_TRUCK_STARTING_SPEED,
                    Constants.DEFAULT_TRUCK_FREQUENCY
                )
        }
        val spawnTransition = level.getTransitions().find { transition ->
            transition.isReceiving &&
                transition.nodeId == msg.transitionNodeId &&
                transition.fromField == msg.fromFieldId &&
                transition.toField == msg.toFieldId
        } ?: return
        val path = findBestPathFromTransition(spawnTransition, type)
        if (path.isEmpty()) return

        val vehicle = Vehicle(
            type = type,
            currentPoint = path.first(),
            color = type.getColor(),
            id = nextVehicleId++,
            roadNetwork = level.getRoadNetwork(),
            path = path.drop(1).toMutableList(),
            initialSpeed = speed,
            targetTransition = null
        )

        addRemoteVehicle(vehicle)
    }

    /**
     * Registers a remotely received vehicle in the local simulation,
     * adds it to active state, road network, and creates its visual representation.
     */
    private fun addRemoteVehicle(vehicle: Vehicle) {

        activeVehicles.add(vehicle)
        level.getRoadNetwork().addVehicle(vehicle)

        vehicleViews[vehicle] =
            renderer.run { simulationLayer.createVehicleView(vehicle) }

        totalVehiclesSpawned++
    }

    /**
     * Computes the optimal path from a transition to a matching sink,
     * temporarily adjusting edge weights to account for congestion,
     * then restores original weights after path calculation.
     */
    private fun findBestPathFromTransition(
        transition: Transition,
        nextType: VehicleType
    ): List<Point> {

        val matchingSinks = graphSinks.filter {
            it.getColor() == nextType.getColor()
        }

        val transitions = level.getTransitions()
        val hasOutgoingTransition = transitions.any { it.isSending }

        if (matchingSinks.isEmpty() && !hasOutgoingTransition) {
            return emptyList()
        }

        val occupiedEdges = findOccupiedEdges()
        val oldWeights = occupiedEdges.associateWith { it.getWeight() }

        try {
            occupiedEdges.forEach {
                it.setWeight(OCCUPIED_EDGE_WEIGHT)
            }

            val dynamicPath = visualGraph.getBestPath(
                source = transition,
                sinks = matchingSinks,
                transitions = transitions
            )

            if (dynamicPath.isNotEmpty()) {
                return dynamicPath
            }
        } finally {
            oldWeights.forEach { (edge, weight) ->
                edge.setWeight(weight)
            }
        }

        return emptyList()
    }

    /**
     * Converts RGB values into a basic color name
     */
    fun colorToName(r: Int, g: Int, b: Int): String {

        return when {
            r >= 200 && g >= 200 && b < 100 -> "yellow"
            r >= g && r >= b -> "red"
            g >= r && g >= b -> "green"
            else -> {
                // fallback: stärkster Kanal entscheidet trotzdem
                when (maxOf(r, g, b)) {
                    r -> "red"
                    g -> "green"
                    else -> "blue"
                }
            }
        }
    }

    /**
     * Removes a vehicle from the simulation.
     * Input: The vehicle to remove.
     * Output: No return value.
     */
    fun removeVehicle(vehicle: Vehicle) {
        activeVehicles.remove(vehicle)
        curveKeysByVehicleId.remove(vehicle.getId())

        if (DEBUG_SIMULATION) {
            println("Vehicle removed! ID: ${vehicle.getId()}. Remaining vehicles: ${activeVehicles.size}")
        }

        // removes the vehicle correctly from the RoadNetwork.
        level.getRoadNetwork().removeVehicle(vehicle)

        // makes sure that the vehicle is neither rendered nor updated anymore.
        vehicleViews.remove(vehicle)?.removeFromParent()

        vehicleLastPositions.remove(vehicle.getId())
        vehicleStuckTimers.remove(vehicle.getId())
    }

    // Getter & Setter
    fun getActiveVehicles(): List<Vehicle> = activeVehicles
}
