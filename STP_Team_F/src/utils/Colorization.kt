package utils

import korlibs.image.color.RGBA
import korlibs.image.color.Colors

enum class ColorMode {
    LIGHT,
    DARK,
}

// Manages all colors of the program to handle both a light and dark mode with distinct colorization
object Colorization {
    private var themeChangeListener: (() -> Unit)? = null

    // If variable changes, themeChangeListener is invoked:
    // { views.clearColor = Colorization.applicationBackground }
    var currentColorMode: ColorMode = ColorMode.DARK
        set(value) {
            if (field == value) return
            field = value
            themeChangeListener?.invoke()
        }

    // If variable changes, themeChangeListener is invoked:
    // { views.clearColor = Colorization.applicationBackground }
    var colorBlind = false
        set(value) {
            if (field == value) return
            field = value
            themeChangeListener?.invoke()
        }

    fun setThemeChangeListener(listener: (() -> Unit)?) {
        themeChangeListener = listener
    }

    var simulationRoadColorsActive: Boolean = false

    private data class Bundle(
        val applicationBackground: RGBA,
        val popUpBackground: RGBA,
        val popUpBackgroundAlpha: Double,
        val popUpButtonAlpha: Double,
        val menuBorder: RGBA,
        val menuButton: RGBA,
        val text: RGBA,
        val buttonBackground: RGBA,
        val buttonText: RGBA,
        val configButtonText: RGBA,
        val buttonSquareOuter: RGBA,
        val buttonSquareInner: RGBA,
        val roadLevel0: RGBA,
        val roadLevel1: RGBA,
        val roadLevel2: RGBA,
        val sinkBackground: RGBA,
        val sourceBackground: RGBA,
        val colorBlindObjective: RGBA,
        val roadDetectionOverlay: RGBA,
        val warning: RGBA,
        val serverFieldConnected: RGBA,
        val serverFieldSelected: RGBA,
        val serverFieldOccupied: RGBA,
        val colorBlindServerFieldConnected: RGBA,
        val colorBlindServerFieldSelected: RGBA,
        val colorBlindServerFieldOccupied: RGBA,
        val fallbackCarRoof: RGBA,
        val fallbackBikeSeat: RGBA,
        val fallbackTruckCab: RGBA,
        val fallbackTruckRoof: RGBA,
    )

    private val light = Bundle(
        applicationBackground = Colors["#a2a2a2"],
        popUpBackground = Colors.WHITE,
        popUpBackgroundAlpha = 0.7,
        popUpButtonAlpha = 0.5,
        menuBorder = Colors.BLACK,
        menuButton = Colors.WHITE,
        text = Colors.BLACK,
        buttonBackground = Colors.BLACK,
        buttonText = Colors.WHITE,
        configButtonText = Colors.WHITE,
        buttonSquareOuter = Colors.RED,
        buttonSquareInner = Colors.BLACK,
        roadLevel0 = Colors["#d63a32"],
        roadLevel1 = Colors["#2f9d55"],
        roadLevel2 = Colors["#2d73d9"],
        sinkBackground = Colors.BLACK,
        sourceBackground = Colors.BLACK,
        colorBlindObjective = Colors.WHITE,
        roadDetectionOverlay = Colors["#bd5656"],
        warning = Colors.RED,
        serverFieldConnected = Colors.YELLOW,
        serverFieldSelected = Colors.GREEN,
        serverFieldOccupied = Colors.RED,
        colorBlindServerFieldConnected = Colors["#7a7a7a"],
        colorBlindServerFieldSelected = Colors["#c8c8c8"],
        colorBlindServerFieldOccupied = Colors.WHITE,
        fallbackCarRoof = Colors.BLACK.withAd(0.5),
        fallbackBikeSeat = Colors.DARKSLATEGRAY,
        fallbackTruckCab = Colors.DIMGRAY,
        fallbackTruckRoof = Colors.LIGHTCYAN
    )

    private val dark = Bundle(
        applicationBackground = Colors.BLACK,
        popUpBackground = Colors.DARKGRAY,
        popUpBackgroundAlpha = 0.9,
        popUpButtonAlpha = 0.9,
        menuBorder = Colors.LIGHTGRAY,
        menuButton = Colors.BLACK,
        text = Colors.LIGHTGRAY,
        buttonBackground = Colors.LIGHTGRAY,
        buttonText = Colors.LIGHTGRAY,
        configButtonText = Colors.BLACK,
        buttonSquareOuter = Colors.RED,
        buttonSquareInner = Colors.BLACK,
        roadLevel0 = Colors["#f04b42"],
        roadLevel1 = Colors["#43c46d"],
        roadLevel2 = Colors["#4f8df0"],
        sinkBackground = Colors.LIGHTGRAY,
        sourceBackground = Colors.LIGHTGRAY,
        colorBlindObjective = Colors.BLACK,
        roadDetectionOverlay = Colors.DARKRED,
        warning = Colors.RED,
        serverFieldConnected = Colors.YELLOW,
        serverFieldSelected = Colors.GREEN,
        serverFieldOccupied = Colors.RED,
        colorBlindServerFieldConnected = Colors["#7a7a7a"],
        colorBlindServerFieldSelected = Colors["#c8c8c8"],
        colorBlindServerFieldOccupied = Colors.BLACK,
        fallbackCarRoof = Colors.BLACK.withAd(0.5),
        fallbackBikeSeat = Colors.DARKSLATEGRAY,
        fallbackTruckCab = Colors.DIMGRAY,
        fallbackTruckRoof = Colors.LIGHTCYAN
    )

    private val current: Bundle
        get() = when (currentColorMode) {
            ColorMode.LIGHT -> light
            ColorMode.DARK -> dark
        }

    val applicationBackground: RGBA get() = current.applicationBackground
    val popUpBackground: RGBA get() = current.popUpBackground
    val popUpBackgroundAlpha: Double get() = current.popUpBackgroundAlpha
    val popUpButtonAlpha: Double get() = current.popUpButtonAlpha
    val menuBorder: RGBA get() = current.menuBorder
    val menuButton: RGBA get() = current.menuButton
    val text: RGBA get() = current.text
    val buttonBackground: RGBA get() = current.buttonBackground
    val buttonText: RGBA get() = current.buttonText
    val configButtonText: RGBA get() = current.configButtonText
    val buttonSquareOuter: RGBA get() = current.buttonSquareOuter
    val buttonSquareInner: RGBA get() = current.buttonSquareInner
    val roadLevel0: RGBA get() = current.roadLevel0
    val roadLevel1: RGBA get() = current.roadLevel1
    val roadLevel2: RGBA get() = current.roadLevel2
    val sinkBackground: RGBA get() = current.sinkBackground
    val sourceBackground: RGBA get() = current.sourceBackground
    val colorBlindObjective: RGBA get() = current.colorBlindObjective
    val colorBlindSourceSinkText: RGBA get() = Colors.BLACK
    val roadDetectionOverlay: RGBA get() = current.roadDetectionOverlay
    val warning: RGBA get() = current.warning
    val serverFieldConnected: RGBA
        get() = if (colorBlind) current.colorBlindServerFieldConnected else current.serverFieldConnected
    val serverFieldSelected: RGBA
        get() = if (colorBlind) current.colorBlindServerFieldSelected else current.serverFieldSelected
    val serverFieldOccupied: RGBA
        get() = if (colorBlind) current.colorBlindServerFieldOccupied else current.serverFieldOccupied
    val serverFieldOccupiedHatch: RGBA get() = current.menuBorder
    val fallbackCarRoof: RGBA get() = current.fallbackCarRoof
    val fallbackBikeSeat: RGBA get() = current.fallbackBikeSeat
    val fallbackTruckCab: RGBA get() = current.fallbackTruckCab
    val fallbackTruckRoof: RGBA get() = current.fallbackTruckRoof

    // The Colors used for sinks and sources
    object ObjectiveColors {
        val RED = Colors.RED
        val BLUE = Colors.BLUE
        val GREEN = Colors.GREEN
        val YELLOW = Colors.YELLOW
    }

    /**
     * Converts a color name String to the RGBA value
     *
     * Input: called on a String variable
     *
     * Output: RGBA value
     */
    fun String.toRGBA(): RGBA {
        return when (lowercase()) {
            "red" -> ObjectiveColors.RED
            "blue" -> ObjectiveColors.BLUE
            "green" -> ObjectiveColors.GREEN
            "yellow" -> ObjectiveColors.YELLOW
            else -> Colors[this]
        }
    }

    /**
     * Converts an RGBA (like Colors.*) value to the colorblind letter
     *
     * Input: called on an RGBA variable
     *
     * Output: single letter in form of a String
     */
    fun RGBA.toLetter(): String {
        return when (this) {
            ObjectiveColors.RED -> "A"
            ObjectiveColors.BLUE -> "B"
            ObjectiveColors.GREEN -> "C"
            ObjectiveColors.YELLOW -> "D"
            else -> toString()
        }
    }

    /**
     * Converts a color name String to the colorblind letter
     *
     * Input: called on a String variable
     *
     * Output: single letter in form of a String
     *
     */
    fun String.toLetter(): String {
        return when (lowercase()) {
            "red" -> "A"
            "blue" -> "B"
            "green" -> "C"
            "yellow" -> "D"
            else -> toString()
        }
    }

    fun roadCenterColor(): RGBA {
        return if (simulationRoadColorsActive) {
            Colors.WHITE
        } else {
            Colors["#d8d8d8"]
        }
    }

    fun roadBorderColorForElevation(elevation: Int): RGBA {
        if (colorBlind) {
            return when (elevation) {
                1 -> Colors["#767676"]
                2 -> Colors["#a8a8a8"]
                else -> Colors["#3a3a3a"]
            }
        }
        return when (elevation) {
            1 -> roadLevel1
            2 -> roadLevel2
            else -> roadLevel0
        }
    }

    /**
     * Selects the visible road color for a graph edge elevation.
     *
     * Arguments:
     * - elevation: Highest elevation of the edge endpoints.
     *
     * Returns:
     * - The side-strip color for the current UI color mode.
     *
     * Behavior:
     * - Keeps elevated roads distinguishable in both colorful and colorblind mode.
     * - Falls back to the level-0 color for unsupported or unknown elevations.
     */
    fun roadColorForElevation(elevation: Int) : RGBA = roadBorderColorForElevation(elevation)
}
