package model

import utils.Constants.SIMULATION_STEP_SECONDS
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

class Vehicle(
    private val type: VehicleType,
    currentPoint: Point,
    private val color: String,
    private val id: Int,
    private var roadNetwork: RoadNetwork,
    private val path: MutableList<Point> = mutableListOf(),
    initialSpeed: Double = 0.0,
    private val targetTransition: Transition?=null
) {
    companion object {
        private const val INTERSECTION_CLEARANCE_TIME_SECONDS = 0.1
    }

    // Attributes

    init {
        roadNetwork.addVehicle(this)
    }

    // Sync relation with domain.Point
    private var point: Point? = null

    private var currentPosition: Position = currentPoint.toPosition()
    private var currentGraphPoint: Point = currentPoint

    private var currentAngle: Double = 0.0
    private var currentSpeed: Double = initialSpeed
    private val occupiedIntersections = mutableSetOf<Point>()

    // Functions

    fun update(
        speedLimit: Double? = null,
        simulationTime: Double = 0.0,
        intersectionStopDistance: Double = 0.0,
        intersectionExitDistance: Double = 0.0,
        maxTravelDistance: Double? = null,
        brakingDeceleration: Double = type.getMaxAcceleration() / 3.6,
        graphUnitsPerMeter: Double = 1.0
    ) {
        releaseOccupiedIntersectionsIfCleared(simulationTime, intersectionExitDistance)

        if (path.isEmpty()) {
            currentSpeed = 0.0
            return
        }

        updateSpeed(speedLimit, brakingDeceleration)
        moveAlongPath(simulationTime, intersectionStopDistance, intersectionExitDistance, maxTravelDistance, graphUnitsPerMeter)
        releaseOccupiedIntersectionsIfCleared(simulationTime, intersectionExitDistance)
        checkArrivalAtDestination()
    }

    private fun updateSpeed(speedLimit: Double?, brakingDeceleration: Double) {
        val maxSpeedMs = min(type.getMaxSpeed() / 3.6, speedLimit ?: Double.MAX_VALUE)
        val acceleration = type.getMaxAcceleration() / 3.6
        currentSpeed = if (currentSpeed > maxSpeedMs) {
            max(maxSpeedMs, currentSpeed - brakingDeceleration * SIMULATION_STEP_SECONDS)
        } else {
            min(maxSpeedMs, currentSpeed + acceleration * SIMULATION_STEP_SECONDS)
        }
    }

    private fun moveAlongPath(
        simulationTime: Double,
        intersectionStopDistance: Double,
        intersectionExitDistance: Double,
        maxTravelDistance: Double?,
        graphUnitsPerMeter: Double
    ) {
        val requestedDistance = currentSpeed * SIMULATION_STEP_SECONDS * graphUnitsPerMeter
        var distanceToTravel = min(requestedDistance, maxTravelDistance ?: Double.MAX_VALUE)
        if (distanceToTravel < requestedDistance) {
            currentSpeed = (distanceToTravel / graphUnitsPerMeter) / SIMULATION_STEP_SECONDS
        }

        while (distanceToTravel > 0 && path.isNotEmpty()) {
            val nextWaypoint = path.first()
            currentAngle = calculateAngleTo(nextWaypoint)
            val distToNext = currentPosition.distanceTo(nextWaypoint)
            
            if (roadNetwork.isVehicleWaitingForIntersection(this, nextWaypoint) &&
                roadNetwork.isFirstWaitingVehicle(this, currentGraphPoint, nextWaypoint) &&
                !roadNetwork.canEnterIntersection(this, currentGraphPoint, nextWaypoint, simulationTime)
            ) {
                val distanceToStopLine = distToNext - intersectionStopDistance
                if (distanceToTravel >= distanceToStopLine) {
                    if (distanceToStopLine > 0.0 && distToNext > 0.0) {
                        val t = distanceToStopLine / distToNext
                        currentPosition = currentPosition.interpolateTo(nextWaypoint, t)
                    }
                    currentSpeed = 0.0
                    return
                }
            }

            if (distanceToTravel >= distToNext) {
                if (!roadNetwork.requestIntersectionAccess(this, currentGraphPoint, nextWaypoint, simulationTime)) {
                    currentSpeed = 0.0
                    return
                }

                distanceToTravel -= distToNext
                val enteredIntersection = roadNetwork.isIntersection(nextWaypoint)
                currentGraphPoint = path.removeAt(0)
                currentPosition = currentGraphPoint.toPosition()
                if (enteredIntersection) {
                    occupiedIntersections.add(currentGraphPoint)
                }
                releaseOccupiedIntersectionsIfCleared(simulationTime, intersectionExitDistance)
            } else {
                val t = distanceToTravel / distToNext
                currentPosition = currentPosition.interpolateTo(nextWaypoint, t)
                releaseOccupiedIntersectionsIfCleared(simulationTime, intersectionExitDistance)
                distanceToTravel = 0.0
            }
        }
    }

    private fun releaseOccupiedIntersectionsIfCleared(simulationTime: Double, intersectionExitDistance: Double) {
        val clearedIntersections = occupiedIntersections
            .filter { intersection -> currentPosition.distanceTo(intersection) >= intersectionExitDistance }

        clearedIntersections.forEach { intersection ->
            roadNetwork.releaseIntersection(
                this,
                intersection,
                simulationTime,
                INTERSECTION_CLEARANCE_TIME_SECONDS
            )
            occupiedIntersections.remove(intersection)
        }
    }

    private fun checkArrivalAtDestination() {
        if (path.isEmpty()) {
            val finalPoint = currentGraphPoint
            if (finalPoint is Sink) {
                finalPoint.setReceivedCount(finalPoint.getReceivedCount() + 1)
                roadNetwork.removeVehicle(this)
            }
        }
    }

    private fun calculateAngleTo(target: Point): Double {
        val dx = target.getX() - currentPosition.x
        val dy = target.getY() - currentPosition.y
        return atan2(dy, dx)
    }
    // Getter & Setter

    fun getType(): VehicleType = type

    fun getCurrentPosition(): Position = currentPosition

    fun getCurrentPoint(): Point = currentGraphPoint

    fun setCurrentPoint(value: Point) {
        currentGraphPoint = value
        currentPosition = value.toPosition()
    }

    fun getColor(): String = color

    fun getId(): Int = id

    // Sync relation with RoadNetwork
    fun getRoadNetwork(): RoadNetwork = roadNetwork
    fun setRoadNetwork(value: RoadNetwork) {
        if (roadNetwork === value) return
        val old = roadNetwork
        roadNetwork = value
        old.removeVehicle(this)
        value.addVehicle(this)
    }

    // Sync relation with Point
    fun getPoint(): Point? = point
    fun setPoint(value: Point?) {
        if (point === value) return
        val old = point
        point = value
        old?.setVehicle(null)
        value?.setVehicle(this)
    }

    fun getPath(): List<Point> = path

    fun getCurrentAngle(): Double = currentAngle

    fun getCurrentSpeed(): Double = currentSpeed

    fun getTargetTransition(): Transition? = targetTransition
}
