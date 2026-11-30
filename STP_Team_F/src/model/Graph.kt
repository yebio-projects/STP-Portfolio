package model

import java.util.PriorityQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Directed weighted graph that represents the road network.
 *
 * Input: Road points and weighted edges.
 * Output: Stores graph data and provides edge orientation and shortest path lookup.
 */
class Graph {
    private var edges = mutableListOf<Edge>()
    private var points = mutableListOf<Point>()

    /**
     * Road network linked to this graph.
     *
     * Input: Set through [setRoadNetwork] or by [RoadNetwork].
     * Output: The linked road network, or null if none is linked.
     */
    internal var roadNetwork: RoadNetwork? = null


    /**
     * Adds an edge and registers its start and end points.
     *
     * Input: [edge] - edge to add.
     * Output: No return value; updates this graph.
     */
    fun addEdge(edge: Edge) {
        addPoint(edge.getStartPoint())
        addPoint(edge.getEndPoint())
        edges.add(edge)

    }

    /**
     * Removes an edge and removes endpoint points that are no longer connected.
     *
     * Input: [edge] - edge to remove.
     * Output: No return value; updates this graph.
     */
    fun removeEdge(edge: Edge) {
        val startPoint = edge.getStartPoint()
        val endPoint = edge.getEndPoint()
        if (edges.all { it.getEndPoint() != startPoint }) {
            points.remove(startPoint)
        }
        if (edges.all { it.getStartPoint() != endPoint }) {
            points.remove(endPoint)
        }
        edges.remove(edge)

    }

    /**
     * Adds a point if it is not already stored.
     *
     * Input: [p] - point to add.
     * Output: No return value; updates this graph if needed.
     */
    fun addPoint(p: Point) {
        if (points.contains(p)) return
        points.add(p)
    }

    /**
     * Removes a point if it is stored.
     *
     * Input: [p] - point to remove.
     * Output: No return value; updates this graph if needed.
     */
    fun removePoint(p: Point) {
        if (points.contains(p)) {
            points.remove(p)
        }
    }

    private data class DirectedEdge(
        val start: Point,
        val end: Point
    )

    /**
     * Orients the road graph for multiple sources and sinks.
     *
     * Input:
     * - [sources] - source positions that are snapped to road graph points.
     * - [sinks] - sink positions that are snapped to road graph points.
     *
     * Output: No return value; edge start/end points are updated in place.
     *
     * Behavior:
     * - Source arms point away from each source until the first intersection.
     * - Sink arms point from the last intersection toward each sink.
     * - Remaining edges point toward the nearest sink by undirected distance.
     */
    fun orientEdgesFromSources(
        sources: List<Source>,
        sinks: List<Sink> = emptyList(),
        transitions: List<Transition> = emptyList()
    ) {
        val receivingTransitions = transitions.filter { it.isReceiving }
        val sendingTransitions = transitions.filter { it.isSending }

        if (sources.isEmpty() &&
            receivingTransitions.isEmpty() &&
            transitions.isEmpty()
            ) {
                throw IllegalArgumentException("No sources given")
        }

        val orientations = mutableMapOf<Edge, DirectedEdge>()

        sources
            .map { findNearestGraphPoint(it) }
            .distinct()
            .forEach { sourceStart ->
                orientAwayUntilFirstIntersection(sourceStart, orientations)
            }

        receivingTransitions
            .mapNotNull { transition ->
                if (points.contains(transition)) {
                    transition
                } else {
                    findNearestGraphPointOrNull(transition)
                }
            }
            .distinct()
            .forEach { transitionStart ->
                orientAwayUntilFirstIntersection(
                    transitionStart,
                    orientations
                )
            }

        sinks
            .mapNotNull { findNearestGraphPointOrNull(it) }
            .distinct()
            .forEach { sinkEnd ->
                orientTowardUntilFirstIntersection(sinkEnd, orientations)
            }

        sendingTransitions
            .mapNotNull { transition ->
                if (points.contains(transition)) {
                    transition
                } else {
                    findNearestGraphPointOrNull(transition)
                }
            }
            .distinct()
            .forEach { transitionEnd ->
                orientTowardUntilFirstIntersection(
                    transitionEnd,
                    orientations
                )
            }
        if (sinks.isNotEmpty()) {
            orientRemainingEdgesTowardNearestSink(sinks, orientations)
        }

        orientations.forEach { (edge, orientation) ->
            setEdgeDirection(edge, orientation.start, orientation.end)
        }
    }

    /**
     * Checks whether transitions with the same direction are connected
     * through one road arm.
     *
     * Input: [transitions] - incoming and outgoing transitions to validate.
     * Output: True when two incoming or two outgoing transitions are connected
     * before reaching an intersection; otherwise false.
     *
     * Behavior:
     * - Maps each transition to its corresponding graph point.
     * - Compares every transition pair with the same direction.
     * - Stops searching when an intersection or another transition is reached.
     */
    fun hasInvalidTransitionConnection(
        transitions: List<Transition>
    ): Boolean = getInvalidTransitions(transitions).isNotEmpty()

    fun getInvalidTransitions(transitions: List<Transition>): List<Transition> {
        val result = mutableSetOf<Transition>()
        val transitionPoints = transitions.mapNotNull { transition ->
            val graphPoint = if (points.contains(transition)) {
                transition
            } else {
                findNearestGraphPointOrNull(transition)
            }

            graphPoint?.let { transition to it }
        }

        for (firstIndex in transitionPoints.indices) {
            for (secondIndex in firstIndex + 1 until transitionPoints.size) {
                val (firstTransition, firstPoint) =
                    transitionPoints[firstIndex]
                val (secondTransition, secondPoint) =
                    transitionPoints[secondIndex]

                if (
                    firstTransition.isSending == secondTransition.isSending &&
                    areConnectedBeforeIntersection(firstPoint, secondPoint)
                ) {
                    result.add(firstTransition)
                    result.add(secondTransition)
                }
            }
        }

        return result.toList()
    }

    private fun areConnectedBeforeIntersection(
        start: Point,
        target: Point
    ): Boolean {
        if (start === target) return true

        val queue = ArrayDeque<Point>()
        val visited = mutableSetOf<Point>()

        queue.add(start)
        visited.add(start)

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()

            if (current !== start && isIntersection(current)) {
                continue
            }

            for (edge in incidentEdges(current)) {
                val neighbor = edge.otherPoint(current) ?: continue

                if (neighbor === target) {
                    return true
                }

                if (neighbor is Transition) {
                    continue
                }

                if (visited.add(neighbor) && !isIntersection(neighbor)) {
                    queue.add(neighbor)
                }
            }
        }
        return false
    }
    private fun orientAwayUntilFirstIntersection(
        start: Point,
        orientations: MutableMap<Edge, DirectedEdge>
    ) {
        val queue = ArrayDeque<Point>()
        val visitedEdges = mutableSetOf<Edge>()
        queue.add(start)

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current !== start && isIntersection(current)) continue

            incidentEdges(current).forEach { edge ->
                if (!visitedEdges.add(edge)) return@forEach

                val neighbor = edge.otherPoint(current) ?: return@forEach
                orientations.putIfAbsent(edge, DirectedEdge(current, neighbor))

                if (!isIntersection(neighbor)) {
                    queue.add(neighbor)
                }
            }
        }
    }

    private fun orientTowardUntilFirstIntersection(
        sinkEnd: Point,
        orientations: MutableMap<Edge, DirectedEdge>
    ) {
        val queue = ArrayDeque<Point>()
        val visitedEdges = mutableSetOf<Edge>()
        queue.add(sinkEnd)

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current !== sinkEnd && isIntersection(current)) continue

            incidentEdges(current).forEach { edge ->
                if (!visitedEdges.add(edge)) return@forEach

                val neighbor = edge.otherPoint(current) ?: return@forEach
                orientations[edge] = DirectedEdge(neighbor, current)

                if (!isIntersection(neighbor)) {
                    queue.add(neighbor)
                }
            }
        }
    }

    private fun orientRemainingEdgesTowardNearestSink(
        sinks: List<Sink>,
        orientations: MutableMap<Edge, DirectedEdge>
    ) {
        val sinkPoints = sinks.mapNotNull { findNearestGraphPointOrNull(it) }.distinct()
        if (sinkPoints.isEmpty()) return

        val sinkDistances = calculateUndirectedDistances(sinkPoints)

        edges
            .filter { it !in orientations }
            .forEach { edge ->
                val startPoint = edge.getStartPoint()
                val endPoint = edge.getEndPoint()
                val startDistance = sinkDistances[startPoint] ?: Double.MAX_VALUE
                val endDistance = sinkDistances[endPoint] ?: Double.MAX_VALUE

                orientations[edge] = if (startDistance >= endDistance) {
                    DirectedEdge(startPoint, endPoint)
                } else {
                    DirectedEdge(endPoint, startPoint)
                }
            }
    }

    private fun calculateUndirectedDistances(startPoints: List<Point>): Map<Point, Double> {
        val dist = mutableMapOf<Point, Double>()
        val visited = mutableSetOf<Point>()
        val queue = PriorityQueue<Pair<Double, Point>>(compareBy { it.first })

        points.forEach { dist[it] = Double.MAX_VALUE }
        startPoints.forEach { startPoint ->
            dist[startPoint] = 0.0
            queue.add(Pair(0.0, startPoint))
        }

        while (queue.isNotEmpty()) {
            val (currentDist, current) = queue.poll()
            if (!visited.add(current)) continue

            edges.forEach { edge ->
                val neighbor = when (current) {
                    edge.getStartPoint() -> edge.getEndPoint()
                    edge.getEndPoint() -> edge.getStartPoint()
                    else -> null
                } ?: return@forEach

                val newDist = currentDist + edge.getWeight()
                if (newDist < (dist[neighbor] ?: Double.MAX_VALUE)) {
                    dist[neighbor] = newDist
                    queue.add(Pair(newDist, neighbor))
                }
            }
        }

        return dist
    }

    private fun Edge.otherPoint(point: Point): Point? {
        return when (point) {
            getStartPoint() -> getEndPoint()
            getEndPoint() -> getStartPoint()
            else -> null
        }
    }

    private fun isIntersection(point: Point): Boolean {
        return point !is Source &&
            point !is Sink &&
            incidentEdges(point).size >= 3
    }

    private fun setEdgeDirection(edge: Edge, start: Point, end: Point) {
        if (edge.getStartPoint() === start && edge.getEndPoint() === end) return
        edge.setStartPoint(start)
        edge.setEndPoint(end)
    }

    /**
     * Maps messy crossing areas to one clean graph point.
     *
     * Input:
     * - [kernelSize] - radius in graph units for grouping nearby crossing candidates.
     * - [minimumOutgoingRoads] - number of distinct outgoing directions needed for a crossing.
     *
     * Output: No return value; updates this graph in place.
     *
     * Behavior:
     * - Road points with degree 2 are treated as normal road points.
     * - Nearby road points with degree != 2 are grouped into crossing clusters.
     * - A cluster is only accepted when at least [minimumOutgoingRoads] directions leave the cluster.
     * - Accepted clusters are replaced by one center point and all outside edges are reconnected to it.
     */
    fun normalizeIntersections(kernelSize: Double = 1.0, minimumOutgoingRoads: Int = 3) {
        if (kernelSize <= 0.0) {
            throw IllegalArgumentException("kernelSize must be greater than 0")
        }
        if (minimumOutgoingRoads < 3) {
            throw IllegalArgumentException("minimumOutgoingRoads must be at least 3")
        }

        val candidatePoints = points
            .filter {
                it !is Source &&
                    it !is Sink &&
                    it !is Transition
            }
            .filter { incidentEdges(it).size != 2 }
            .toMutableSet()

        // Build connected clusters of suspicious road points. A real crossing often appears as several
        // nearby points after image detection, so each cluster represents one possible intersection area.
        val clusters = mutableListOf<Set<Point>>()
        while (candidatePoints.isNotEmpty()) {
            val start = candidatePoints.first()
            val cluster = mutableSetOf<Point>()
            val queue = ArrayDeque<Point>()
            queue.add(start)
            candidatePoints.remove(start)

            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                cluster.add(current)

                val nearbyPoints = candidatePoints.filter {
                    it.getElevation() == current.getElevation() && it.distanceTo(current) <= kernelSize
                }
                nearbyPoints.forEach {
                    candidatePoints.remove(it)
                    queue.add(it)
                }
            }

            clusters.add(cluster)
        }

        clusters.forEach { cluster ->
            val outsideConnections = edges.mapNotNull { it.outsideConnection(cluster) }
            val sameElevationConnections = outsideConnections
                .filter { it.outsidePoint.getElevation() == cluster.first().getElevation() }

            // A normal road segment has only two ways out of the kernel. Only clusters with at least three
            // distinct outgoing directions are treated as real intersections.
            if (countOutgoingDirections(cluster, sameElevationConnections) < minimumOutgoingRoads) {
                return@forEach
            }

            // For four-way intersections, estimateIntersectionPosition tries to place the point at the
            // geometric crossing of the opposite road axes instead of using the noisy cluster center.
            val crossingPosition = estimateIntersectionPosition(cluster, sameElevationConnections, kernelSize)
            val crossingPoint = Point(crossingPosition.x, crossingPosition.y, cluster.first().getElevation(), this)

            val oldEdges = edges
                .filter { it.getStartPoint() in cluster || it.getEndPoint() in cluster }
                .toSet()
            edges.removeAll(oldEdges)
            points.removeAll(cluster)

            // Reconnect every road that used to enter the cluster to the new intersection point, preserving
            // the original edge direction so later source-based orientation can still work.
            outsideConnections
                .filter { it.edge in oldEdges }
                .distinctBy { it.outsidePoint }
                .forEach { connection ->
                    val outsidePoint = connection.outsidePoint
                    val weight = crossingPoint.distanceTo(outsidePoint)
                    val newEdge = if (connection.startsInside) {
                        Edge(crossingPoint, outsidePoint, weight, this)
                    } else {
                        Edge(outsidePoint, crossingPoint, weight, this)
                    }
                    addEdge(newEdge)
                }
        }
    }

    private data class OutsideConnection(
        val edge: Edge,
        val insidePoint: Point,
        val outsidePoint: Point,
        val startsInside: Boolean
    )

    private data class IntersectionPosition(val x: Double, val y: Double)

    private fun incidentEdges(point: Point): List<Edge> {
        return edges.filter { it.getStartPoint() === point || it.getEndPoint() === point }
    }

    private fun Edge.outsideConnection(cluster: Set<Point>): OutsideConnection? {
        val startInside = getStartPoint() in cluster
        val endInside = getEndPoint() in cluster

        return when {
            startInside && !endInside -> OutsideConnection(this, getStartPoint(), getEndPoint(), true)
            !startInside && endInside -> OutsideConnection(this, getEndPoint(), getStartPoint(), false)
            else -> null
        }
    }

    private fun estimateIntersectionPosition(
        cluster: Set<Point>,
        connections: List<OutsideConnection>,
        kernelSize: Double
    ): IntersectionPosition {
        val fallback = clusterCenter(cluster)
        val distinctConnections = connections.distinctBy { it.outsidePoint }

        // The straight-through placement is only well-defined for four outgoing roads. T-junctions and
        // irregular crossings keep the robust center-of-cluster fallback.
        if (distinctConnections.size != 4) return fallback

        // Pair the two roads that point most directly away from each other. The two remaining roads form
        // the second axis of an approximate 90-degree crossing.
        val oppositePair = findMostOppositePair(fallback, distinctConnections) ?: return fallback
        val remainingPair = distinctConnections.filter { it !in oppositePair }
        if (remainingPair.size != 2) return fallback

        // Insert the crossing point where the two road axes intersect. If the axes are parallel or unstable,
        // fall back to the cluster center.
        val intersection = lineIntersection(
            oppositePair[0].outsidePoint,
            oppositePair[1].outsidePoint,
            remainingPair[0].outsidePoint,
            remainingPair[1].outsidePoint
        ) ?: return fallback

        // Reject intersections that are too far from the detected kernel; those usually come from noisy or
        // almost parallel road axes.
        return if (isPlausibleIntersection(intersection, fallback, kernelSize)) {
            intersection
        } else {
            fallback
        }
    }

    private fun clusterCenter(cluster: Set<Point>): IntersectionPosition {
        return IntersectionPosition(
            x = cluster.map { it.getX() }.average(),
            y = cluster.map { it.getY() }.average()
        )
    }

    private fun findMostOppositePair(
        center: IntersectionPosition,
        connections: List<OutsideConnection>
    ): List<OutsideConnection>? {
        var bestPair: List<OutsideConnection>? = null
        var bestScore = Double.MAX_VALUE

        // The best opposite pair has an angle difference closest to 180 degrees around the cluster center.
        for (firstIndex in connections.indices) {
            for (secondIndex in firstIndex + 1 until connections.size) {
                val first = connections[firstIndex]
                val second = connections[secondIndex]
                val firstAngle = atan2(first.outsidePoint.getY() - center.y, first.outsidePoint.getX() - center.x)
                val secondAngle = atan2(second.outsidePoint.getY() - center.y, second.outsidePoint.getX() - center.x)
                val angleDifference = abs(normalizeAngle(firstAngle - secondAngle))
                val oppositeScore = abs(PI - angleDifference)

                if (oppositeScore < bestScore) {
                    bestScore = oppositeScore
                    bestPair = listOf(first, second)
                }
            }
        }

        return bestPair
    }

    private fun lineIntersection(
        firstStart: Point,
        firstEnd: Point,
        secondStart: Point,
        secondEnd: Point
    ): IntersectionPosition? {
        val x1 = firstStart.getX()
        val y1 = firstStart.getY()
        val x2 = firstEnd.getX()
        val y2 = firstEnd.getY()
        val x3 = secondStart.getX()
        val y3 = secondStart.getY()
        val x4 = secondEnd.getX()
        val y4 = secondEnd.getY()

        // Standard infinite-line intersection. The returned point may lie between or just beyond the
        // sampled endpoints, which is useful when the detected kernel is slightly shifted from the real crossing.
        val denominator = (x1 - x2) * (y3 - y4) - (y1 - y2) * (x3 - x4)
        if (abs(denominator) < 0.000001) return null

        val firstLine = x1 * y2 - y1 * x2
        val secondLine = x3 * y4 - y3 * x4

        return IntersectionPosition(
            x = (firstLine * (x3 - x4) - (x1 - x2) * secondLine) / denominator,
            y = (firstLine * (y3 - y4) - (y1 - y2) * secondLine) / denominator
        )
    }

    private fun isPlausibleIntersection(
        intersection: IntersectionPosition,
        fallback: IntersectionPosition,
        kernelSize: Double
    ): Boolean {
        val dx = intersection.x - fallback.x
        val dy = intersection.y - fallback.y
        val maxDistance = kernelSize * 3.0
        return dx * dx + dy * dy <= maxDistance * maxDistance
    }

    private fun countOutgoingDirections(cluster: Set<Point>, connections: List<OutsideConnection>): Int {
        val centerX = cluster.map { it.getX() }.average()
        val centerY = cluster.map { it.getY() }.average()
        val directionTolerance = Math.toRadians(25.0)
        val directions = mutableListOf<Double>()

        connections.forEach { connection ->
            val angle = atan2(connection.outsidePoint.getY() - centerY, connection.outsidePoint.getX() - centerX)
            val isKnownDirection = directions.any { knownAngle ->
                abs(normalizeAngle(angle - knownAngle)) <= directionTolerance
            }
            if (!isKnownDirection) {
                directions.add(angle)
            }
        }

        return directions.size
    }

    private fun normalizeAngle(angle: Double): Double {
        var normalized = angle
        while (normalized <= -Math.PI) normalized += Math.PI * 2
        while (normalized > Math.PI) normalized -= Math.PI * 2
        return normalized
    }

    /**
     * Finds the shortest directed path from a source to any sink in the given list.
     *
     * Input: [source] - requested source position; [sinks] - possible sink positions.
     * Output: Best path as road graph points, or an empty list if no sink is reachable.
     */
    fun getBestPath(
        source: Point,
        sinks: List<Sink>,
        transitions: List<Transition> = emptyList()
    ): MutableList<Point> {
        val startPoint =
            findNearestGraphPointOrNull(source)
                ?: return mutableListOf()

        /*
         * Normal sinks are external endpoint descriptions. As before, they are
         * mapped to their nearest actual road point.
         */
        val sinkTargets = sinks.mapNotNull { sink ->
            findNearestGraphPointOrNull(sink)
        }

        /*
         * Only transitions through which this field may send vehicles are valid
         * destinations.
         *
         * A transition that is part of this graph is used directly. This ensures
         * that the returned path ends at the transition, allowing the vehicle
         * handover code to recognize that the transition has been reached.
         */
        val transitionTargets = transitions
            .filter { transition ->
                transition.isSending
            }
            .mapNotNull { transition ->
                if (points.contains(transition)) {
                    transition
                } else {
                    findNearestGraphPointOrNull(transition)
                }
            }

        val targetPoints = (sinkTargets + transitionTargets)
            .distinct()

        if (targetPoints.isEmpty()) {
            return mutableListOf()
        }

        val (distances, predecessors) =
            runDijkstra(startPoint)

        val reachableTarget = targetPoints
            .filter { target ->
                (distances[target] ?: Double.MAX_VALUE) != Double.MAX_VALUE
            }
            .minByOrNull { target ->
                distances[target] ?: Double.MAX_VALUE
            }
            ?: return mutableListOf()

        return reconstructPath(
            prev = predecessors,
            target = reachableTarget
        )
    }

    fun printRoutingDebug(
        sources: List<Source>,
        sinks: List<Sink>,
        transitions: List<Transition>
    ) {
        println("[RoutingDebug] points=${points.size} edges=${edges.size}")
        println("[RoutingDebug] transitions=${transitions.size}")
        transitions.forEach { transition ->
            val graphPoint = if (points.contains(transition)) {
                transition
            } else {
                findNearestGraphPointOrNull(transition)
            }
            val degree = graphPoint?.let { point -> incidentEdges(point).size } ?: 0
            println(
                "[RoutingDebug] transition node=${transition.nodeId} " +
                    "sending=${transition.isSending} receiving=${transition.isReceiving} " +
                    "biDirectional=${transition.biDirectionalWay} " +
                    "from=${transition.fromField} to=${transition.toField} " +
                    "pos=${transition.debugPoint()} mapped=${graphPoint?.debugPoint() ?: "null"} degree=$degree"
            )
        }

        println("[RoutingDebug] directed edges:")
        edges.forEachIndexed { index, edge ->
            println(
                "[RoutingDebug] edge#$index ${edge.getStartPoint().debugPoint()} -> " +
                    "${edge.getEndPoint().debugPoint()} weight=${formatDebugDouble(edge.getWeight())}"
            )
        }

        sources.forEach { source ->
            val startPoint = findNearestGraphPointOrNull(source)
            println(
                "[RoutingDebug] source pos=${source.debugPoint()} mapped=${startPoint?.debugPoint() ?: "null"}"
            )
            if (startPoint != null) {
                printDijkstraTargetsForSource(startPoint, sinks, transitions)
            }
        }
    }

    private fun printDijkstraTargetsForSource(
        startPoint: Point,
        sinks: List<Sink>,
        transitions: List<Transition>
    ) {
        val sinkTargets = sinks.mapNotNull { sink ->
            findNearestGraphPointOrNull(sink)?.let { target -> sink to target }
        }
        val transitionTargets = transitions.map { transition ->
            val target = if (points.contains(transition)) {
                transition
            } else {
                findNearestGraphPointOrNull(transition)
            }
            transition to target
        }

        val (distances, predecessors) = runDijkstra(startPoint)

        println("[RoutingDebug] dijkstra from=${startPoint.debugPoint()}")
        sinkTargets.forEach { (sink, target) ->
            val distance = distances[target] ?: Double.MAX_VALUE
            val path = if (distance == Double.MAX_VALUE) emptyList() else reconstructPath(predecessors, target)
            println(
                "[RoutingDebug] sink color=${sink.getColor()} target=${target.debugPoint()} " +
                    "distance=${formatDebugDistance(distance)} path=${formatDebugPath(path)}"
            )
        }
        transitionTargets.forEach { (transition, target) ->
            if (!transition.isSending) {
                println(
                    "[RoutingDebug] transition node=${transition.nodeId} ignored: sending=false " +
                        "receiving=${transition.isReceiving}"
                )
                return@forEach
            }

            if (target == null) {
                println("[RoutingDebug] transition node=${transition.nodeId} ignored: not mapped to graph")
                return@forEach
            }

            val distance = distances[target] ?: Double.MAX_VALUE
            val path = if (distance == Double.MAX_VALUE) emptyList() else reconstructPath(predecessors, target)
            println(
                "[RoutingDebug] transition node=${transition.nodeId} target=${target.debugPoint()} " +
                    "distance=${formatDebugDistance(distance)} path=${formatDebugPath(path)}"
            )
        }
    }

    private fun Point.debugPoint(): String {
        return "${this::class.simpleName}(x=${formatDebugDouble(getX())}, y=${formatDebugDouble(getY())}, e=${getElevation()})"
    }

    private fun formatDebugPath(path: List<Point>): String {
        if (path.isEmpty()) return "unreachable"
        return path.joinToString(" -> ") { it.debugPoint() }
    }

    private fun formatDebugDistance(distance: Double): String {
        return if (distance == Double.MAX_VALUE) "unreachable" else formatDebugDouble(distance)
    }

    private fun formatDebugDouble(value: Double): String {
        return String.format(java.util.Locale.US, "%.2f", value)
    }

    /**
     * Runs Dijkstra's algorithm over the currently directed weighted edges.
     *
     * Input: [source] - graph point where the search starts.
     * Output: Pair of distance map and predecessor map.
     */
    private fun runDijkstra(source: Point): Pair<Map<Point, Double>, Map<Point, Point?>> {
        val dist = mutableMapOf<Point, Double>()
        val prev = mutableMapOf<Point, Point?>()
        val visited = mutableSetOf<Point>()
        val queue = PriorityQueue<Pair<Double, Point>>(compareBy { it.first })

        points.forEach { dist[it] = Double.MAX_VALUE }
        dist[source] = 0.0
        prev[source] = null
        queue.add(Pair(0.0, source))

        while (queue.isNotEmpty()) {
            val (currentDist, current) = queue.poll()
            if (!visited.add(current)) continue

            edges
                .filter { it.getStartPoint() == current }
                .forEach { edge ->
                    val neighbor = edge.getEndPoint()
                    val newDist = currentDist + edge.getWeight()
                    if (newDist < (dist[neighbor] ?: Double.MAX_VALUE)) {
                        dist[neighbor] = newDist
                        prev[neighbor] = current
                        queue.add(Pair(newDist, neighbor))
                    }
                }
        }

        return Pair(dist, prev)
    }

    /**
     * Finds the nearest road graph point for a reference point.
     *
     * Input: [referencePoint] - position to match.
     * Output: Nearest graph point that is not a source or sink.
     */
    private fun findNearestGraphPoint(referencePoint: Point): Point {
        return findNearestGraphPointOrNull(referencePoint)
            ?: throw IllegalStateException("No road point found in graph")
    }

    /**
     * Checks whether every source and sink has a nearby road graph point.
     *
     * Input: [sources] and [sinks] - endpoint positions to validate; [maxDistance] - maximum allowed graph distance.
     * Output: True when all endpoints are close enough to the road graph.
     */
    fun areEndpointsCloseToRoad(
        sources: List<Source>,
        sinks: List<Sink>,
        maxDistance: Double
    ): Boolean {
        return (sources + sinks).all { endpoint ->
            val distance = distanceToNearestRoadPoint(endpoint)
            distance != null && distance <= maxDistance
        }
    }

    /**
     * Checks whether an endpoint is close to a road segment and aligned with that segment direction.
     *
     * Input: [endpoint] - source or sink position; [directionDegrees] - expected endpoint direction;
     * [maxDistance] - maximum allowed graph distance; [maxAngleDifferenceDegrees] - maximum allowed angle difference.
     * Output: True when the endpoint is close enough and roughly parallel to the nearest road segment.
     */
    fun isEndpointCloseToRoadAndAligned(
        endpoint: Point,
        directionDegrees: Double,
        maxDistance: Double,
        maxAngleDifferenceDegrees: Double
    ): Boolean {
        val nearestRoadSegment = findNearestRoadSegment(endpoint) ?: return false
        if (nearestRoadSegment.distance > maxDistance) return false

        return parallelAngleDifferenceDegrees(
            directionDegrees,
            nearestRoadSegment.directionDegrees
        ) <= maxAngleDifferenceDegrees
    }

    fun isEndpointCloseToRoad(
        endpoint: Point,
        maxDistance: Double
    ): Boolean {
        val segmentDistance = findNearestRoadSegment(endpoint)?.distance
        val pointDistance = distanceToNearestRoadPoint(endpoint)
        val nearestDistance = listOfNotNull(segmentDistance, pointDistance).minOrNull()
        return nearestDistance != null && nearestDistance <= maxDistance
    }

    /**
     * Measures the distance from a reference point to the nearest road graph point.
     *
     * Input: [referencePoint] - source or sink position to match.
     * Output: Distance to the nearest road point, or null if the graph has no road points.
     */
    fun distanceToNearestRoadPoint(referencePoint: Point): Double? {
        return findNearestGraphPointOrNull(referencePoint)?.distanceTo(referencePoint)
    }

    private data class RoadSegmentMatch(
        val distance: Double,
        val directionDegrees: Double
    )

    /**
     * Finds the closest road segment to a reference point.
     *
     * Input: [referencePoint] - source or sink position to compare with road segments.
     * Output: Closest road segment distance and direction, or null if no road segment exists.
     */
    private fun findNearestRoadSegment(referencePoint: Point): RoadSegmentMatch? {
        return edges
            .filter { edge ->
                edge.getStartPoint() !is Source &&
                    edge.getStartPoint() !is Sink &&
                    edge.getEndPoint() !is Source &&
                    edge.getEndPoint() !is Sink
            }
            .map { edge ->
                RoadSegmentMatch(
                    distance = distanceToSegment(referencePoint, edge.getStartPoint(), edge.getEndPoint()),
                    directionDegrees = Math.toDegrees(
                        atan2(
                            edge.getEndPoint().getY() - edge.getStartPoint().getY(),
                            edge.getEndPoint().getX() - edge.getStartPoint().getX()
                        )
                    )
                )
            }
            .minByOrNull { it.distance }
    }

    /**
     * Calculates the shortest Euclidean distance from a point to a finite line segment.
     *
     * Input: [point] - reference point; [start] and [end] - segment endpoints.
     * Output: Distance from the point to the nearest point on the segment.
     */
    private fun distanceToSegment(point: Point, start: Point, end: Point): Double {
        val segmentX = end.getX() - start.getX()
        val segmentY = end.getY() - start.getY()
        val segmentLengthSquared = segmentX * segmentX + segmentY * segmentY
        if (segmentLengthSquared == 0.0) return point.distanceTo(start)

        val pointX = point.getX() - start.getX()
        val pointY = point.getY() - start.getY()
        val projection = ((pointX * segmentX + pointY * segmentY) / segmentLengthSquared).coerceIn(0.0, 1.0)
        val closestX = start.getX() + projection * segmentX
        val closestY = start.getY() + projection * segmentY
        val dx = point.getX() - closestX
        val dy = point.getY() - closestY
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /**
     * Calculates the smallest angle difference for two directions when opposite segment direction is also valid.
     *
     * Input: [first] and [second] - directions in degrees.
     * Output: Angle difference in degrees in the range 0..90.
     */
    private fun parallelAngleDifferenceDegrees(first: Double, second: Double): Double {
        val difference = angleDifferenceDegrees(first, second)
        return minOf(difference, 180.0 - difference)
    }

    /**
     * Calculates the normalized absolute angle difference between two directions.
     *
     * Input: [first] and [second] - directions in degrees.
     * Output: Angle difference in degrees in the range 0..180.
     */
    private fun angleDifferenceDegrees(first: Double, second: Double): Double {
        var difference = (first - second) % 360.0
        if (difference <= -180.0) difference += 360.0
        if (difference > 180.0) difference -= 360.0
        return abs(difference)
    }

    /**
     * Finds the nearest road graph point for a reference point, if available.
     *
     * Input: [referencePoint] - position to match.
     * Output: Nearest road graph point, or null if the graph has no road points.
     */
    private fun findNearestGraphPointOrNull(
        referencePoint: Point
    ): Point? {
        return points
            .filter {
                it !is Source &&
                    it !is Sink &&
                    it !is Transition
            }
            .minByOrNull { it.distanceTo(referencePoint) }
    }

    /**
     * Reconstructs a path from a predecessor map.
     *
     * Input: [prev] - predecessor map from Dijkstra; [target] - target point.
     * Output: Ordered path from source to target.
     */
    private fun reconstructPath(prev: Map<Point, Point?>, target: Point): MutableList<Point> {
        val path = mutableListOf<Point>()
        var current: Point? = target
        while (current != null) {
            path.add(0, current)
            current = prev[current]
        }
        return path
    }

    /**
     * Returns the linked road network or creates one.
     *
     * Input: None.
     * Output: Existing or newly created road network.
     */
    fun getRoadNetwork(): RoadNetwork {
        val existingRoadNetwork = roadNetwork
        if (existingRoadNetwork != null) return existingRoadNetwork

        return RoadNetwork(this)
    }

    /**
     * Links this graph with a road network and keeps the reverse link consistent.
     *
     * Input: [value] - road network to link, or null to unlink.
     * Output: No return value; updates graph-road-network links.
     */
    fun setRoadNetwork(value: RoadNetwork?) {
        if (roadNetwork === value) return
        val old = roadNetwork
        roadNetwork = value
        if (old?.getGraph() === this) {
            old.setGraph(null)
        }
        if (value?.getGraph() !== this) {
            value?.setGraph(this)
        }
    }

    /**
     * Returns all edges stored in the graph.
     *
     * Input: None.
     * Output: List of directed weighted edges.
     */
    fun getEdges(): List<Edge> = edges

    /**
     * Returns all points stored in the graph.
     *
     * Input: None.
     * Output: List of graph points.
     */
    fun getPoints(): List<Point> = points

    /**
     * Finds sources that cannot reach any sink or outgoing transition, and sinks that cannot be reached
     * from any source.
     *
     * Input: [sources] - source positions to check; [sinks] - sink positions to check;
     * [transitions] - outgoing transitions that also count as valid destinations for sources.
     * Output: Pair of (sources with no directed path to any sink or transition, sinks not reachable from any source).
     */
    fun getUnconnectedEndpoints(
        sources: List<Source>,
        sinks: List<Sink>,
        transitions: List<Transition> = emptyList()
    ): Pair<List<Source>, List<Sink>> {
        val unconnectedSources = sources.filter { source ->
            getBestPath(source, sinks, transitions).isEmpty()
        }
        val unreachableSinks = sinks.filter { sink ->
            sources.none { source -> getBestPath(source, listOf(sink)).isNotEmpty() }
        }
        return Pair(unconnectedSources, unreachableSinks)
    }

    fun getOpenRoads(sources: List<Source>, sinks: List<Sink>, maxEndpointDistance: Double): List<Point> {
        val endpointNeighbors = (sources + sinks)
            .mapNotNull { endpoint ->
                val nearest = findNearestGraphPointOrNull(endpoint)
                if (nearest != null && nearest.distanceTo(endpoint) <= maxEndpointDistance) nearest
                else null
            }
            .toSet()

        return points
            // filter special cases
            .filter {
                it !is Source &&
                    it !is Sink &&
                    it !is Transition
            }
            .filter { it !in endpointNeighbors }
            .filter { point -> !isIntersection(point) }
            // filter endPoint: topology-based (degree <= 1) to avoid false positives
            // from edge orientation when a sink/source is invalidly positioned
            .filter { point ->
                edges.count { it.getStartPoint() == point || it.getEndPoint() == point } <= 1
            }
    }
}
