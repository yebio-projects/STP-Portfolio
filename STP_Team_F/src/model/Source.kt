package model

import utils.Constants.DEFAULT_BIKE_FREQUENCY
import utils.Constants.DEFAULT_BIKE_LENGTH
import utils.Constants.DEFAULT_BIKE_MAX_ACCELERATION
import utils.Constants.DEFAULT_BIKE_MAX_SPEED
import utils.Constants.DEFAULT_BIKE_STARTING_SPEED
import utils.Constants.DEFAULT_CAR_FREQUENCY
import utils.Constants.DEFAULT_CAR_LENGTH
import utils.Constants.DEFAULT_CAR_MAX_ACCELERATION
import utils.Constants.DEFAULT_CAR_MAX_SPEED
import utils.Constants.DEFAULT_CAR_STARTING_SPEED
import utils.Constants.DEFAULT_TRUCK_FREQUENCY
import utils.Constants.DEFAULT_TRUCK_LENGTH
import utils.Constants.DEFAULT_TRUCK_MAX_ACCELERATION
import utils.Constants.DEFAULT_TRUCK_MAX_SPEED
import utils.Constants.DEFAULT_TRUCK_STARTING_SPEED

private data class VehicleTypeKey(
    val name: String,
    val color: String
)

private val DEFAULT_VEHICLE_TYPE_KEYS = listOf(
    VehicleTypeKey("Car", "red"),
    VehicleTypeKey("Bike", "red"),
    VehicleTypeKey("Truck", "red"),
    VehicleTypeKey("Car", "blue"),
    VehicleTypeKey("Bike", "blue"),
    VehicleTypeKey("Truck", "blue"),
    VehicleTypeKey("Car", "yellow"),
    VehicleTypeKey("Bike", "yellow"),
    VehicleTypeKey("Truck", "yellow"),
    VehicleTypeKey("Car", "green"),
    VehicleTypeKey("Bike", "green"),
    VehicleTypeKey("Truck", "green")
)

private fun defaultVehicleType(name: String, color: String): VehicleType {
    return when (name) {
        "Car" -> VehicleType(
            name = "Car",
            length = DEFAULT_CAR_LENGTH,
            color = color,
            maxSpeed = DEFAULT_CAR_MAX_SPEED,
            maxAcceleration = DEFAULT_CAR_MAX_ACCELERATION,
            startSpeed = DEFAULT_CAR_STARTING_SPEED,
            timeDiff = DEFAULT_CAR_FREQUENCY
        )

        "Bike" -> VehicleType(
            name = "Bike",
            length = DEFAULT_BIKE_LENGTH,
            color = color,
            maxSpeed = DEFAULT_BIKE_MAX_SPEED,
            maxAcceleration = DEFAULT_BIKE_MAX_ACCELERATION,
            startSpeed = DEFAULT_BIKE_STARTING_SPEED,
            timeDiff = DEFAULT_BIKE_FREQUENCY
        )

        "Truck" -> VehicleType(
            name = "Truck",
            length = DEFAULT_TRUCK_LENGTH,
            color = color,
            maxSpeed = DEFAULT_TRUCK_MAX_SPEED,
            maxAcceleration = DEFAULT_TRUCK_MAX_ACCELERATION,
            startSpeed = DEFAULT_TRUCK_STARTING_SPEED,
            timeDiff = DEFAULT_TRUCK_FREQUENCY
        )

        else -> error("Unsupported vehicle type: $name")
    }
}

class Source(
    x: Double,
    y: Double,
    elevation: Int,
    graph: Graph,
    private val direction: Double,
    private var spawnCount: Int,
    private var vehicleSpawnQueue: MutableList<VehicleType>,
    private var screenX: Double = -1.0,
    private var screenY: Double = -1.0,
    private var vehicleTypeParametersList: MutableList<VehicleType> = mutableListOf(),
) : Point(x, y, elevation, graph) {

    init {
        normalizeVehicleTypeParameters()
    }

    // Getter & Setter
    fun getDirection(): Double = direction

    fun getScreenX(): Double = screenX
    fun getScreenY(): Double = screenY

    fun setScreenX(value: Double) {
        screenX = value
    }

    fun setScreenY(value: Double) {
        screenY = value
    }

    fun getSpawnCount(): Int = spawnCount
    fun setSpawnCount(value: Int) {
        spawnCount = value
    }

    fun getVehicleSpawnQueue(): MutableList<VehicleType> = vehicleSpawnQueue

    fun getVehicleTypeParametersList(): MutableList<VehicleType> = vehicleTypeParametersList

    fun getVehicleTypeParameters(name: String, color: String): VehicleType {
        return vehicleTypeParametersList.firstOrNull { it.getName() == name && it.getColor() == color }
            ?: defaultVehicleType(name, color).also {
                vehicleTypeParametersList.add(it)
                normalizeVehicleTypeParameters()
            }
    }

    fun addVehicle(type: VehicleType){
        val vehicleType = vehicleTypeParametersList.firstOrNull {
            it.getName() == type.getName() && it.getColor() == type.getColor()
        } ?: type.also {
            vehicleTypeParametersList.add(it)
            normalizeVehicleTypeParameters()
        }

        if (vehicleType !== type) {
            vehicleType.setMaxSpeed(type.getMaxSpeed())
            vehicleType.setMaxAcceleration(type.getMaxAcceleration())
            vehicleType.setStartSpeed(type.getStartSpeed())
            vehicleType.setTimeDiff(type.getTimeDiff())
        }

        vehicleSpawnQueue.add(vehicleType)
    }

    fun removeVehicle(type: VehicleType) {
        val index = vehicleSpawnQueue.indexOfFirst {
            it.getName() == type.getName() && it.getColor() == type.getColor()
        }
        if (index != -1) {
            vehicleSpawnQueue.removeAt(index)
        }
    }

    /**
     * Adds default values to any vehicle in vehicleQueue that isn't present in vehicleParametersList,
     * to keep consistency between both lists and populate default values for playableLevels
     *
     * Input: Nothing
     *
     * Output: Nothing - changes [vehicleTypeParametersList] and [vehicleSpawnQueue]
     */
    private fun normalizeVehicleTypeParameters() {
        val existingParameterList = vehicleTypeParametersList.toList()
        val existingQueue = vehicleSpawnQueue.toList()
        val parametersByKey = LinkedHashMap<VehicleTypeKey, VehicleType>()

        existingParameterList.forEach { parameters ->
            parametersByKey.putIfAbsent(parameters.key(), parameters)
        }

        existingQueue.forEach { vehicleType ->
            parametersByKey.putIfAbsent(vehicleType.key(), vehicleType)
        }

        DEFAULT_VEHICLE_TYPE_KEYS.forEach { key ->
            parametersByKey.putIfAbsent(key, defaultVehicleType(key.name, key.color))
        }

        vehicleTypeParametersList.clear()
        vehicleTypeParametersList.addAll(DEFAULT_VEHICLE_TYPE_KEYS.map { key ->
            parametersByKey.getValue(key)
        })

        vehicleSpawnQueue.clear()
        vehicleSpawnQueue.addAll(existingQueue.map { vehicleType ->
            parametersByKey.getValue(vehicleType.key())
        })
    }

    private fun VehicleType.key(): VehicleTypeKey = VehicleTypeKey(getName(), getColor())
}
