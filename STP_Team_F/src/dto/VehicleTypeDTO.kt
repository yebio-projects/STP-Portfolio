package dto

import kotlinx.serialization.Serializable
import model.VehicleType

@Serializable
data class VehicleTypeDTO(
    val speed: Double,
    val name: String,
    val acceleration: Double,
    val length: Double,
    val timeDiff: Double,
    val color: String,
    val startSpeed: Double
)

// Converts a VehicleType object to a VehicleType DTO.
fun VehicleType.toDTO(): VehicleTypeDTO {
    return VehicleTypeDTO(
        speed = getMaxSpeed(),
        name = getName(),
        acceleration = getMaxAcceleration(),
        length = getLength(),
        timeDiff=getTimeDiff(),
        color = getColor(),
        startSpeed = getStartSpeed()
    )
}

// Converts a VehicleType DTO to a VehicleType object.
fun VehicleTypeDTO.toDomain(): VehicleType {

    return VehicleType(
        maxSpeed = speed,
        name = name,
        maxAcceleration = acceleration,
        length = length,
        color = color,
        timeDiff = timeDiff,
        startSpeed = startSpeed
    )
}
