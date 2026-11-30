package service.renderer

import korlibs.image.bitmap.Bitmap
import korlibs.image.color.RGBA
import korlibs.image.text.TextAlignment
import korlibs.korge.input.onClick
import korlibs.korge.ui.clicked
import korlibs.korge.ui.uiButton
import korlibs.korge.ui.uiContainer
import korlibs.korge.view.*
import korlibs.math.geom.RectCorners
import korlibs.math.geom.Size
import korlibs.math.geom.Size2D
import model.Source
import model.VehicleType
import service.SoundEffects
import service.VehicleBitmaps
import utils.*
import utils.Colorization.toLetter
import utils.Colorization.toRGBA
import utils.Colorization.colorBlind
import utils.Colorization.ObjectiveColors
import kotlin.collections.*
import utils.Constants.SOURCE_UI_WINDOW_WIDTH
import utils.Constants.SOURCE_UI_WINDOW_HEIGHT
import utils.Constants.SOURCE_UI_COLOR_BUTTON_OUTER_RADIUS
import utils.Constants.SOURCE_UI_COLOR_BUTTON_INNER_RADIUS
import utils.Constants.SOURCE_UI_COLOR_BUTTON_DISTANCE
import utils.Constants.SOURCE_UI_COLOR_BUTTON_PADDING
import utils.Constants.SOURCE_UI_BUTTON_DIST_X
import utils.Constants.SOURCE_UI_COUNTER_X
import utils.Constants.SOURCE_UI_PARAMETER_BUTTON_Y_PADDING
import utils.Constants.SOURCE_UI_PARAMETER_START_X
import utils.Constants.SOURCE_UI_PARAMETER_TEXT_LENGTH
import utils.Constants.SOURCE_UI_PARAMETER_Y_DIST
import utils.Constants.SOURCE_UI_PARAMETER_Y_PADDING
import utils.Constants.SOURCE_UI_TEXT_SIZE
import utils.Constants.SOURCE_UI_VEHICLE_BUTTON_MINUS_X
import utils.Constants.SOURCE_UI_VEHICLE_BUTTON_PLUS_X
import utils.Constants.SOURCE_UI_VERTICAL_BAR_PADDING
import utils.Constants.SOURCE_UI_VERTICAL_BAR_WIDTH
import utils.Constants.SOURCE_UI_VERTICAL_BAR_X
import utils.Constants.SOURCE_UI_WINDOW_MIN_DIST


class SourceConfigService(
    val source: Source,
    vehicleBitmaps: VehicleBitmaps = VehicleBitmaps()
) : Container() {
    companion object {
        private var activeInstance: SourceConfigService? = null
        var isBlocked = false

        /**
         * Hides and dereferences all active Source UI windows,
         * when called on class
         *
         * No Input or Output
         */
        fun closeAll() {
            activeInstance?.visible = false
            activeInstance = null
        }

        fun block() {
            isBlocked = true
            closeAll()
        }

        fun unblock() {
            isBlocked = false
        }
    }

    /**
     * Closes all Source UI windows and makes the current object visible,
     * when called on object of class
     *
     * No Input or Output
     */
    fun show() {
        if (isBlocked) return
        closeAll()
        visible = true
        activeInstance = this
    }

    val redService = vehicleColorService(source, "red", vehicleBitmaps)
    val blueService = vehicleColorService(source, "blue", vehicleBitmaps)
    val yellowService = vehicleColorService(source, "yellow", vehicleBitmaps)
    val greenService = vehicleColorService(source, "green", vehicleBitmaps)

    val services = listOf(
        Pair(redService, "red"),
        Pair(blueService, "blue"),
        Pair(yellowService, "yellow"),
        Pair(greenService,"green")
    )

    init {
        visible = false
        val positions = definePosition(source)
        position(positions.first, positions.second)

        roundRect(
            Size2D(SOURCE_UI_WINDOW_WIDTH, SOURCE_UI_WINDOW_HEIGHT),
            RectCorners(8.0),
            Colorization.popUpBackground
        ) {
            alpha = Colorization.popUpBackgroundAlpha
        }

        services.forEach { (service, _) ->
            addChild(service)
        }

        // Color bar at the top of the window that holds all of the vehicle color options
        for((index, servicePair) in services.withIndex()) {
            val (service, colorString) = servicePair
            // Colored button
            uiContainer {
                x = SOURCE_UI_COLOR_BUTTON_PADDING + index * SOURCE_UI_COLOR_BUTTON_DISTANCE
                y = SOURCE_UI_COLOR_BUTTON_PADDING

                val toggleColorAction = debouncedAction {
                    SoundEffects.playClick()
                    toggleVisibility(service)
                }
                circle(SOURCE_UI_COLOR_BUTTON_OUTER_RADIUS, Colorization.buttonBackground) {
                    onClick {
                        toggleColorAction()
                    }
                }
                circle(SOURCE_UI_COLOR_BUTTON_INNER_RADIUS) {
                    if(colorBlind) {
                        text(colorString.toLetter(), SOURCE_UI_TEXT_SIZE, Colorization.text, alignment = TextAlignment.MIDDLE_CENTER) {
                            x = SOURCE_UI_COLOR_BUTTON_OUTER_RADIUS - 1.5
                            y = SOURCE_UI_COLOR_BUTTON_OUTER_RADIUS
                        }

                    }

                    var color = when(service) {
                        redService -> ObjectiveColors.RED
                        blueService -> ObjectiveColors.BLUE
                        yellowService -> ObjectiveColors.YELLOW
                        greenService -> ObjectiveColors.GREEN
                        else -> Colorization.colorBlindObjective
                    }

                    fill = if(colorBlind) Colorization.colorBlindObjective else color

                    val diff = SOURCE_UI_COLOR_BUTTON_OUTER_RADIUS - SOURCE_UI_COLOR_BUTTON_INNER_RADIUS
                    position(diff, diff)
                }
            }
        }

        // Black vertical bar to separate vehicle amount and parameters
        roundRect(
            Size2D(SOURCE_UI_VERTICAL_BAR_WIDTH, SOURCE_UI_WINDOW_HEIGHT - 2 * SOURCE_UI_VERTICAL_BAR_PADDING),
            RectCorners(SOURCE_UI_VERTICAL_BAR_WIDTH / 2),
            Colorization.menuBorder)
        {
            position(SOURCE_UI_VERTICAL_BAR_X, SOURCE_UI_VERTICAL_BAR_PADDING)
        }
    }

    // Hides all Source UI windows beside the input
    private fun toggleVisibility(selected: Container) {
        val newVisibility = !selected.visible
        val newMouseEnabled = !selected.mouseEnabled

        redService.visible = false
        redService.mouseEnabled = false

        blueService.visible = false
        blueService.mouseEnabled = false

        yellowService.visible = false
        yellowService.mouseEnabled = false

        greenService.visible = false
        greenService.mouseEnabled = false

        selected.visible = newVisibility
        selected.mouseEnabled = newMouseEnabled
    }

    /**
     * Calculates where the UI window should be positioned
     *
     * Input: [source] - the source the UI window belongs to
     * Output: A pair consisting of (x, y) coordinates for the window position
     */
    private fun definePosition(source: Source): Pair<Double, Double> {
        val posX = source.getScreenX()
        val posY = source.getScreenY()

        // x-Axis
        val maxX = (UI.WINDOW_WIDTH - SOURCE_UI_WINDOW_WIDTH).coerceAtLeast(0.0)
        val minX = if (maxX > 2 * SOURCE_UI_WINDOW_MIN_DIST) SOURCE_UI_WINDOW_MIN_DIST else 0.0
        val maxXBound = if (maxX > 2 * SOURCE_UI_WINDOW_MIN_DIST) {
            maxX - SOURCE_UI_WINDOW_MIN_DIST
        } else {
            maxX
        }
        val x = posX.coerceIn(minX, maxXBound)

        // y-Axis
        val maxY = (UI.WINDOW_HEIGHT - SOURCE_UI_WINDOW_HEIGHT).coerceAtLeast(0.0)
        val minY = if (maxY > 2 * SOURCE_UI_WINDOW_MIN_DIST) SOURCE_UI_WINDOW_MIN_DIST else 0.0
        val maxYBound = if (maxY > 2 * SOURCE_UI_WINDOW_MIN_DIST) {
            maxY - SOURCE_UI_WINDOW_MIN_DIST
        } else {
            maxY
        }
        val y = (posY - SOURCE_UI_WINDOW_HEIGHT).coerceIn(minY, maxYBound)

        return Pair(x, y)
    }
}

/**
 * Creates an initial Container that houses everything behind one of the colored top bar buttons,
 * including the different vehicles and their amount buttons, as well as their extendable parameters
 *
 * Input: [source] - the source this UI is managing
 *        [color] - the color of the top bar button this is managing (one vehicleColorService per color for each source)
 * Output: a uiContainer
 */
private fun Container.vehicleColorService(
    source: Source,
    color: String,
    vehicleBitmaps: VehicleBitmaps
): Container {
    return uiContainer {
        visible = false
        val car = source.getVehicleTypeParameters("Car", color)
        val bike = source.getVehicleTypeParameters("Bike", color)
        val truck = source.getVehicleTypeParameters("Truck", color)

        val parameters = mutableListOf<Container>()

        /**
         * Creates a button for every vehicleType of this Containers color, with the vehicle being displayed in the correct color.
         * On click, the parameter list to the right is shown, giving the user insight and control over the vehicles stats.
         */
        fun drawVehicle(vehicleType: VehicleType): Container {
            return uiContainer {
                y = when(vehicleType.getName()) {
                    "Car" -> 60.0
                    "Bike" -> 100.0
                    else -> 140.0   // Truck
                }
                uiContainer {
                    x = SOURCE_UI_COLOR_BUTTON_PADDING
                    val width = 45.0
                    val height = 2 * SOURCE_UI_COLOR_BUTTON_INNER_RADIUS
                    // Button visual
                    roundRect(Size(width, height), RectCorners(15), Colorization.buttonBackground) {
                        alpha = Colorization.popUpButtonAlpha
                    }
                    val selectVehicleTypeAction = debouncedAction {
                            SoundEffects.playClick()
                            val typeName = vehicleType.getName()
                            val carContainer = parameters[0]
                            val bikeContainer = parameters[1]
                            val truckContainer = parameters[2]

                            when (typeName) {
                                "Car" -> {
                                    carContainer.visible = true
                                    bikeContainer.visible = false
                                    truckContainer.visible = false
                                }

                                "Bike" -> {
                                    carContainer.visible = false
                                    bikeContainer.visible = true
                                    truckContainer.visible = false
                                }

                                else -> {
                                    carContainer.visible = false
                                    bikeContainer.visible = false
                                    truckContainer.visible = true
                                }
                            }
                    }
                    val button = uiButton("", Size2D(width, height))
                        .clicked {
                            selectVehicleTypeAction()
                        }
                    button.alpha = 0.0
                }
                // Vehicle
                createVehicleRow(vehicleType, source, vehicleBitmaps)
            }
        }

        val types = listOf(car, bike, truck)
        for(vehicleType in types) {
            drawVehicle(vehicleType)
            parameters += createParameterList(vehicleType)
        }
    }
}

/**
 * A vehicleRow is the visual of the vehicle being displayed on top of its button
 * and the amount of that vehicle coming out of the sink, including the buttons to in- and decrease that amount
 */
private fun Container.createVehicleRow(
    vehicleType: VehicleType,
    source: Source,
    vehicleBitmaps: VehicleBitmaps
): Container {
    return uiContainer {

        // Counter
        val count = text(
            source.getVehicleSpawnQueue().count {
            (it.getName() == vehicleType.getName()) && (it.getColor() == vehicleType.getColor())
            }.toString(),
            SOURCE_UI_TEXT_SIZE,
            Colorization.text
        ).position(SOURCE_UI_COUNTER_X, 0)

        // Update counter visually
        fun updateCount() {
            count.text =
                source.getVehicleSpawnQueue().count {
                    (it.getName() == vehicleType.getName()) && (it.getColor() == vehicleType.getColor())
                }.toString()
        }
        updateCount()

        // Vehicle
        uiContainer {
            x = 22.0 + SOURCE_UI_COLOR_BUTTON_PADDING
            y = 12.0

            createVehicleView(vehicleType, vehicleBitmaps)
        }

        val radius = 13.0

        // Plus button (add vehicle)
        val addVehicleAction = debouncedAction {
            SoundEffects.playClick()
            source.addVehicle(vehicleType)
            updateCount()
        }
        uiContainer(Size2D(2 * radius, 2 * radius)) {
            renderCircleButton(radius, "+")
            x = SOURCE_UI_VEHICLE_BUTTON_PLUS_X
        }.onClick {
            addVehicleAction()
        }

        // Minus button (remove vehicle)
       val removeVehicleAction = debouncedAction {
           SoundEffects.playClick()
           source.removeVehicle(vehicleType)
           updateCount()
       }
       uiContainer(Size2D(2 * radius, 2 * radius)) {
           renderCircleButton(radius, "-")
           x = SOURCE_UI_VEHICLE_BUTTON_MINUS_X
       }.onClick {
           removeVehicleAction()
       }
    }
}

/**
 * A parameterList exists for every vehicleType of every color, for each sink.
 * It displays the current stats of the vehicleType in its color and lets the user change them.
 */
fun Container.createParameterList(
    vehicleType: VehicleType
): Container {
    return uiContainer {
        visible = false

        // Text
        uiContainer {
            x = SOURCE_UI_PARAMETER_START_X
            y = SOURCE_UI_PARAMETER_Y_PADDING

            // Max Acceleration
            uiContainer {
                localizedText(
                    { "${Strings.sourceConfigAcceleration}: ${vehicleType.getMaxAcceleration()} km/(h*s)" },
                    SOURCE_UI_TEXT_SIZE,
                    Colorization.text,
                    TextAlignment.MIDDLE_LEFT
                )
            }

            // Max Speed
            uiContainer {
                y = SOURCE_UI_PARAMETER_Y_DIST
                localizedText(
                    { "${Strings.sourceConfigMaxSpeed}: ${vehicleType.getMaxSpeed()} km/h" },
                    SOURCE_UI_TEXT_SIZE,
                    Colorization.text,
                    TextAlignment.MIDDLE_LEFT
                    )
            }

            // Start Speed
            uiContainer {
                y = 2 * SOURCE_UI_PARAMETER_Y_DIST
                localizedText(
                    { "${Strings.sourceConfigStartSpeed}: ${vehicleType.getStartSpeed()} km/h" },
                    SOURCE_UI_TEXT_SIZE,
                    Colorization.text,
                    TextAlignment.MIDDLE_LEFT
                )
            }

            // Time Diff
            uiContainer {
                y = 3 * SOURCE_UI_PARAMETER_Y_DIST
                localizedText(
                    { "${Strings.sourceConfigSpawnInterval}: ${vehicleType.getTimeDiff()} ${Strings.sourceConfigSecondsUnit}" },
                    SOURCE_UI_TEXT_SIZE,
                    Colorization.text,
                    TextAlignment.MIDDLE_LEFT
                )
            }
        }

        // Minus Buttons
        uiContainer {
            x = SOURCE_UI_PARAMETER_START_X + SOURCE_UI_PARAMETER_TEXT_LENGTH
            y = SOURCE_UI_PARAMETER_BUTTON_Y_PADDING

            val subtractFunctions = listOf(
                { vehicleType.setMaxAcceleration((vehicleType.getMaxAcceleration() - 10.0).coerceAtLeast(10.0)) },
                { vehicleType.setMaxSpeed((vehicleType.getMaxSpeed() - 10.0).coerceAtLeast(10.0)) },
                { vehicleType.setStartSpeed((vehicleType.getStartSpeed() - 10.0).coerceAtLeast(10.0)) },
                { vehicleType.setTimeDiff((vehicleType.getTimeDiff() - 0.5).coerceAtLeast(0.5)) }
            )
            for((index, function) in subtractFunctions.withIndex()) {
                val subtractAction = debouncedAction {
                    SoundEffects.playClick()
                    function()
                }
                uiContainer {
                    y = index * SOURCE_UI_PARAMETER_Y_DIST
                    renderCircleButton(text = "-")
                    uiButton("", Size2D(SOURCE_UI_COLOR_BUTTON_INNER_RADIUS * 2, SOURCE_UI_COLOR_BUTTON_INNER_RADIUS * 2)).onClick {
                        subtractAction()
                    }?.alpha(0.0)
                }
            }
        }

        // Plus Buttons
        uiContainer {
            x = SOURCE_UI_PARAMETER_START_X + SOURCE_UI_PARAMETER_TEXT_LENGTH + SOURCE_UI_BUTTON_DIST_X
            y = SOURCE_UI_PARAMETER_BUTTON_Y_PADDING

            val addFunctions = listOf(
                { vehicleType.setMaxAcceleration(vehicleType.getMaxAcceleration() + 10.0) },
                { vehicleType.setMaxSpeed((vehicleType.getMaxSpeed() + 10.0)) },
                { vehicleType.setStartSpeed((vehicleType.getStartSpeed() + 10.0)) },
                { vehicleType.setTimeDiff((vehicleType.getTimeDiff() + 0.5)) }
            )
            for((index, function) in addFunctions.withIndex()) {
                val addAction = debouncedAction {
                    SoundEffects.playClick()
                    function()
                }
                uiContainer {
                    y = index * SOURCE_UI_PARAMETER_Y_DIST
                    renderCircleButton(text = "+")
                    uiButton("", Size2D(SOURCE_UI_COLOR_BUTTON_INNER_RADIUS * 2, SOURCE_UI_COLOR_BUTTON_INNER_RADIUS * 2)).onClick {
                        addAction()
                    }?.alpha(0.0)
                }
            }
        }
    }
}

private fun Container.createVehicleView(
    vehicleType: VehicleType,
    vehicleBitmaps: VehicleBitmaps
): Container {
    val bitmap = bitmapForVehicle(vehicleType, vehicleBitmaps)
    val color = vehicleType.getColor().toRGBA()

    return container {
        if (bitmap != null) {
            drawVehicleBitmap(vehicleType, bitmap)
        } else {
            drawFallbackVehicle(vehicleType, color)
        }

        drawColorBlindLabel(color)
    }
}

private fun Container.drawVehicleBitmap(
    vehicleType: VehicleType,
    bitmap: Bitmap
) {
    val (targetWidth, targetHeight) = calculateVehiclePreviewSize(vehicleType, bitmap)

    image(bitmap) {
        size(targetWidth, targetHeight)
        position(-targetWidth / 2, -targetHeight / 2)
        smoothing = true
    }
}

private fun calculateVehiclePreviewSize(
    vehicleType: VehicleType,
    bitmap: Bitmap
): Pair<Double, Double> {
    val (maxWidth, maxHeight) = previewBoundsFor(vehicleType)
    val bitmapRatio = bitmap.width.toDouble() / bitmap.height.toDouble()
    val boxRatio = maxWidth / maxHeight

    return if (bitmapRatio > boxRatio) {
        Pair(maxWidth, maxWidth / bitmapRatio)
    } else {
        Pair(maxHeight * bitmapRatio, maxHeight)
    }
}

private fun previewBoundsFor(vehicleType: VehicleType): Pair<Double, Double> {
    return when (vehicleType.getName()) {
        "Bike", "Motorcycle" -> Pair(36.0, 16.0)
        "Truck" -> Pair(38.0, 18.0)
        else -> Pair(32.0, 14.0)
    }
}

private fun Container.drawFallbackVehicle(
    vehicleType: VehicleType,
    color: RGBA
) {
    val vehicleLength = vehicleType.getLength() * 6
    val vehicleWidth = vehicleLength / 2

    when (vehicleType.getName()) {
        "Car" -> drawFallbackCar(vehicleLength, vehicleWidth, color)
        "Bike", "Motorcycle" -> drawFallbackBike(vehicleLength, vehicleWidth, color)
        "Truck" -> drawFallbackTruck(vehicleLength, vehicleWidth, color)
    }
}

private fun Container.drawFallbackCar(
    vehicleLength: Double,
    vehicleWidth: Double,
    color: RGBA
) {
    solidRect(vehicleLength, vehicleWidth * 0.8, color)
        .position(-vehicleLength / 2, -vehicleWidth * 0.4)

    solidRect(vehicleLength * 0.5, vehicleWidth * 0.7, Colorization.fallbackCarRoof)
        .position(-vehicleLength * 0.15, -vehicleWidth * 0.35)
}

private fun Container.drawFallbackBike(
    vehicleLength: Double,
    vehicleWidth: Double,
    color: RGBA
) {
    val bikeWidth = vehicleWidth * 0.5

    solidRect(vehicleLength, bikeWidth, color)
        .position(-vehicleLength / 2, -bikeWidth / 2)

    solidRect(vehicleLength * 0.2, bikeWidth * 0.8, Colorization.fallbackBikeSeat)
        .position(0.0, -bikeWidth / 2.5)
}

private fun Container.drawFallbackTruck(
    vehicleLength: Double,
    vehicleWidth: Double,
    color: RGBA
) {
    solidRect(vehicleLength * 0.75, vehicleWidth, color)
        .position(-vehicleLength / 2, -vehicleWidth / 2)

    solidRect(vehicleLength * 0.2, vehicleWidth * 0.9, Colorization.fallbackTruckCab)
        .position(vehicleLength / 4, -vehicleWidth * 0.45)

    solidRect(vehicleLength * 0.05, vehicleWidth * 0.8, Colorization.fallbackTruckRoof)
        .position(vehicleLength * 0.4, -vehicleWidth * 0.4)
}

private fun Container.drawColorBlindLabel(color: RGBA) {
    if (!colorBlind) return

    text(
        color.toLetter(),
        18,
        Colorization.text,
        alignment = TextAlignment.MIDDLE_LEFT
    ).position(24.0, 11.0)
}

private fun bitmapForVehicle(
    type: VehicleType,
    vehicleBitmaps: VehicleBitmaps
): Bitmap? {
    return when (type.getName()) {
        "Car" -> bitmapForCar(type.getColor(), vehicleBitmaps)
        "Bike", "Motorcycle" -> bitmapForMotorcycle(type.getColor(), vehicleBitmaps)
        "Truck" -> bitmapForTruck(type.getColor(), vehicleBitmaps)
        else -> null
    }
}

private fun bitmapForCar(color: String, vehicleBitmaps: VehicleBitmaps): Bitmap? {
    if (colorBlind) return vehicleBitmaps.whiteCarBitmap

    return when (color.lowercase()) {
        "blue" -> vehicleBitmaps.blueCarBitmap
        "red" -> vehicleBitmaps.redCarBitmap
        "yellow" -> vehicleBitmaps.yellowCarBitmap
        "green" -> vehicleBitmaps.greenCarBitmap
        else -> vehicleBitmaps.whiteCarBitmap
    }
}

private fun bitmapForMotorcycle(color: String, vehicleBitmaps: VehicleBitmaps): Bitmap? {
    if (colorBlind) return vehicleBitmaps.whiteMotorcycleBitmap
    return when (color.lowercase()) {
        "blue" -> vehicleBitmaps.blueMotorcycleBitmap
        "red" -> vehicleBitmaps.redMotorcycleBitmap
        "yellow" -> vehicleBitmaps.yellowMotorcycleBitmap
        "green" -> vehicleBitmaps.greenMotorcycleBitmap
        else -> vehicleBitmaps.whiteMotorcycleBitmap
    }
}

private fun bitmapForTruck(color: String, vehicleBitmaps: VehicleBitmaps): Bitmap? {
    if (colorBlind) return vehicleBitmaps.whiteTruckBitmap

    return when (color.lowercase()) {
        "blue" -> vehicleBitmaps.blueTruckBitmap
        "red" -> vehicleBitmaps.redTruckBitmap
        "yellow" -> vehicleBitmaps.yellowTruckBitmap
        "green" -> vehicleBitmaps.greenTruckBitmap
        else -> vehicleBitmaps.whiteTruckBitmap
    }
}
