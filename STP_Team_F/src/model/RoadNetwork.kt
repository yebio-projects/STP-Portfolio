package model

class RoadNetwork(
    graph: Graph? = null
) {
    private data class IntersectionState(
        var occupiedBy: Vehicle? = null,
        var clearanceUntil: Double = 0.0,
        var lastReleasedIncomingPoint: Point? = null,
        val waitingQueues: MutableMap<Point, ArrayDeque<Vehicle>> = mutableMapOf()
    )

    // Attributes
    private var graph: Graph? = null
    private val intersectionStates = mutableMapOf<Point, IntersectionState>()

    init {
        setGraph(graph)
    }

    // Sync relation with domain.Vehicle
    private val vehicles = mutableListOf<Vehicle>()

    // Functions

    // Sync relation with Vehicle
    fun addVehicle(v: Vehicle) {
        if (vehicles.contains(v)) return

        vehicles.add(v)

        if (v.getRoadNetwork() !== this) {
            v.setRoadNetwork(this)
        }
    }

    fun removeVehicle(v: Vehicle) {
        if (!vehicles.contains(v)) return

        vehicles.remove(v)
        removeVehicleFromIntersections(v)
    }

    fun isIntersection(point: Point): Boolean {
        val graph = graph ?: return false
        if (point is Source || point is Sink) return false

        val uniqueNeighbors = graph.getEdges()
            .mapNotNull { edge ->
                when (point) {
                    edge.getStartPoint() -> edge.getEndPoint()
                    edge.getEndPoint() -> edge.getStartPoint()
                    else -> null
                }
            }
            .distinct()

        return uniqueNeighbors.size >= 3
    }

    fun registerIntersectionWait(vehicle: Vehicle, incomingPoint: Point, intersection: Point) {
        if (!isIntersection(intersection)) return

        val state = intersectionStates.getOrPut(intersection) { IntersectionState() }
        val queue = state.waitingQueues.getOrPut(incomingPoint) { ArrayDeque() }
        if (queue.none { it === vehicle } && state.occupiedBy !== vehicle) {
            queue.addLast(vehicle)
        }
    }

    fun canEnterIntersection(vehicle: Vehicle, incomingPoint: Point, intersection: Point, simulationTime: Double): Boolean {
        if (!isIntersection(intersection)) return true

        val state = intersectionStates[intersection] ?: return true
        if (state.occupiedBy === vehicle) return true
        if (state.occupiedBy != null || simulationTime < state.clearanceUntil) return false

        val queuedRoad = pickNextIncomingPoint(state) ?: return true
        return queuedRoad === incomingPoint && state.waitingQueues[queuedRoad]?.firstOrNull() === vehicle
    }

    fun requestIntersectionAccess(
        vehicle: Vehicle,
        incomingPoint: Point,
        intersection: Point,
        simulationTime: Double
    ): Boolean {
        if (!isIntersection(intersection)) return true

        val state = intersectionStates.getOrPut(intersection) { IntersectionState() }
        if (state.occupiedBy === vehicle) return true

        registerIntersectionWait(vehicle, incomingPoint, intersection)
        if (state.occupiedBy != null || simulationTime < state.clearanceUntil) return false

        val queuedRoad = pickNextIncomingPoint(state) ?: incomingPoint
        val queue = state.waitingQueues[queuedRoad]
        val nextVehicle = queue?.firstOrNull()
        if (queuedRoad !== incomingPoint || nextVehicle !== vehicle) return false

        queue.removeFirst()
        if (queue.isEmpty()) {
            state.waitingQueues.remove(queuedRoad)
        }
        state.occupiedBy = vehicle
        state.lastReleasedIncomingPoint = incomingPoint
        return true
    }

    fun releaseIntersection(vehicle: Vehicle, intersection: Point, simulationTime: Double, clearanceTime: Double) {
        val state = intersectionStates[intersection] ?: return
        if (state.occupiedBy !== vehicle) return

        state.occupiedBy = null
        state.clearanceUntil = simulationTime + clearanceTime
    }

    fun isVehicleWaitingForIntersection(vehicle: Vehicle, intersection: Point): Boolean {
        val state = intersectionStates[intersection] ?: return false
        return state.waitingQueues.values.any { queue -> queue.any { it === vehicle } }
    }

    fun isFirstWaitingVehicle(vehicle: Vehicle, incomingPoint: Point, intersection: Point): Boolean {
        val state = intersectionStates[intersection] ?: return false
        return state.waitingQueues[incomingPoint]?.firstOrNull() === vehicle
    }

    fun resetIntersectionStates() {
        intersectionStates.clear()
    }

    private fun pickNextIncomingPoint(state: IntersectionState): Point? {
        val roadsWithWaitingVehicles = state.waitingQueues
            .filter { (_, queue) -> queue.isNotEmpty() }
            .keys
            .toList()
        if (roadsWithWaitingVehicles.isEmpty()) return null

        val lastIndex = state.lastReleasedIncomingPoint
            ?.let { roadsWithWaitingVehicles.indexOf(it) }
            ?.takeIf { it >= 0 }
            ?: -1

        for (offset in roadsWithWaitingVehicles.indices) {
            val index = (lastIndex + 1 + offset) % roadsWithWaitingVehicles.size
            return roadsWithWaitingVehicles[index]
        }

        return null
    }

    private fun removeVehicleFromIntersections(vehicle: Vehicle) {
        intersectionStates.values.forEach { state ->
            if (state.occupiedBy === vehicle) {
                state.occupiedBy = null
            }
            state.waitingQueues.values.forEach { queue ->
                queue.removeAll { it === vehicle }
            }
            state.waitingQueues.entries.removeAll { (_, queue) -> queue.isEmpty() }
        }
    }

    // Getter & Setter

    fun getVehicles(): List<Vehicle> = vehicles.toList()

    fun getGraph(): Graph? {
        return graph
    }

    fun setGraph(g: Graph?) {
        if (graph === g) return
        val old = graph
        graph = g
        if (old?.roadNetwork === this) {
            old.roadNetwork = null
        }
        if (g?.roadNetwork !== this) {
            g?.setRoadNetwork(this)
        }
    }
}
