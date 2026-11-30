package utils

import korlibs.image.color.RGBA
import korlibs.image.text.TextAlignment
import korlibs.korge.view.Text
import korlibs.korge.view.addUpdater
import korlibs.korge.ui.uiContainer
import korlibs.math.geom.Size
import korlibs.korge.view.Container
import korlibs.korge.view.centered
import korlibs.korge.view.circle
import korlibs.korge.view.graphics
import korlibs.korge.view.roundRect
import korlibs.korge.view.solidRect
import korlibs.korge.view.text
import korlibs.math.geom.Angle
import korlibs.math.geom.RectCorners
import utils.Colorization.colorBlind
import utils.Colorization.toLetter
import utils.Colorization.toRGBA
import utils.Constants.SOURCE_UI_TEXT_SIZE
import utils.UI.DARK_MODE_BUTTON_BORDER
import utils.UI.SQUARE_OFFSET

// A collection of static values, used all around the utils.UI
object UI {
    const val SCALE = 1.0                                           // Changes the size of the entire window and fits the utils.UI to it, keeping all of its ratios [default = 1.0]
    const val HIDE_BUTTONS = true                                   // Hides uiButtons to have fancier buttons [default = true]

    const val WINDOW_WIDTH = 1080                                   // Size of the entire window on the x-Axis [default = 1080]
    const val WINDOW_HEIGHT = 600                                   // Size of the entire window on the y-Axis [default = 600]

    const val BUTTON_HEIGHT = 50.0                                  // Height of all buttons
    const val BUTTON_WIDTH = 240.0                                  // Width of the standard buttons
    const val DARK_MODE_BUTTON_BORDER = 4
    const val SQUARE_OFFSET = 8.0
    val DEFAULT_BUTTON_SIZE = Size(BUTTON_WIDTH, BUTTON_HEIGHT)     // Size of the default buttons used in all scenes
    const val BUTTON_TEXT_SIZE = 18
    const val BUTTON_ALPHA = 0.4
    const val Y_POS = 530.0                                         // Position of all buttons on the y-Axis
}

fun shouldRenderProjectionInteractSquare(): Boolean {
    return Constants.PROJECTION_INPUT_MODE == ProjectionInputMode.ARUCO
}

/**
 * Renders a button overlay, to replace uiButton appearance
 *
 * Arguments:
 * - width, height: size of the button
 * - textProvider: supplies the label shown in the middle of the button
 * - color: changes the color of the button, the alpha stays somewhat transparent though
 *
 * Returns:
 * - Nothing, just visualizes the button
 */
fun Container.renderButton(
    width: Double = UI.BUTTON_WIDTH,
    height: Double = UI.BUTTON_HEIGHT,
    textProvider: () -> String = { "" },
    color: RGBA = Colorization.buttonBackground,
    textColor: RGBA = Colorization.buttonText,
    borderColor: RGBA = color,
    darkModeInnerColor: RGBA = Colorization.menuButton,
    alphaVal: Double = UI.BUTTON_ALPHA,
    interactable: Boolean = true,
) : Container {
    return uiContainer {
        roundRect(Size(width, height), RectCorners(15), borderColor) {
            alpha = alphaVal
        }

        // Border in dark mode
        if(Colorization.currentColorMode == ColorMode.DARK){
            roundRect(Size(width - DARK_MODE_BUTTON_BORDER, height - DARK_MODE_BUTTON_BORDER), RectCorners(13), darkModeInnerColor) {
                x = DARK_MODE_BUTTON_BORDER / 2.0
                y = DARK_MODE_BUTTON_BORDER / 2.0
                alpha = alphaVal
            }
        } else if (borderColor != color) {
            roundRect(Size(width - DARK_MODE_BUTTON_BORDER, height - DARK_MODE_BUTTON_BORDER), RectCorners(13), color) {
                x = DARK_MODE_BUTTON_BORDER / 2.0
                y = DARK_MODE_BUTTON_BORDER / 2.0
                alpha = alphaVal
            }
        }

        localizedText(textProvider, UI.BUTTON_TEXT_SIZE, textColor, alignment = TextAlignment.MIDDLE_LEFT) {
            x = 15.0
            y = height / 2.0 + 2
        }

        if(interactable && shouldRenderProjectionInteractSquare()){
            // Interact square
            uiContainer {
                x = width - (height + SQUARE_OFFSET)
                y = SQUARE_OFFSET / 2.0

                roundRect(
                    Size(height - SQUARE_OFFSET, height - SQUARE_OFFSET),
                    RectCorners(8),
                    Colorization.buttonSquareOuter
                )
                roundRect(
                    Size(height - SQUARE_OFFSET - DARK_MODE_BUTTON_BORDER, height - SQUARE_OFFSET - DARK_MODE_BUTTON_BORDER),
                    RectCorners(6),
                    Colorization.buttonSquareInner)
                {
                    x = DARK_MODE_BUTTON_BORDER / 2.0
                    y = DARK_MODE_BUTTON_BORDER / 2.0
                }
            }
        }
    }
}

fun Container.renderCircleButton(
    radius: Double = 13.0,
    text: String = "",
    color: RGBA = Colorization.buttonBackground,
) : Container {
    return uiContainer {
        circle(radius, color) {
            alpha = Colorization.popUpButtonAlpha
        }

        text(text, SOURCE_UI_TEXT_SIZE, Colorization.configButtonText, alignment = TextAlignment.MIDDLE_CENTER) {
            x = radius + 1.0
            y = radius + 3.0
        }
    }
}

/**
 * Renders text that automatically refreshes when the language setting changes.
 */
fun Container.localizedText(
    textProvider: () -> String,
    textSize: Number = UI.BUTTON_TEXT_SIZE,
    color: RGBA = Colorization.buttonText,
    alignment: TextAlignment = TextAlignment.MIDDLE_CENTER,
    init: Text.() -> Unit = {}
): Text {
    val label = text(textProvider(), textSize, color, alignment = alignment) {
        init()
    }
    addUpdater {
        val translated = textProvider()
        if (label.text != translated) {
            label.text = translated
        }
    }
    return label
}

/**
 * Render a rectangle for vehicles to come out of.
 * with a colored arrow indicating the color of the required vehicle color.
 * When using colorblind mode, the arrow is replaced by a letter, corresponding to the vehicle 'color'
 *
 * Arguments:
 * - posX, posY: coordinates of the source
 * - directionDeg: angle (degree) the source is facing
 * - colorBlind: current setting off colorblind mode (true = on)
 *
 * Returns:
 * - Nothing, just visualizes the source
 */
fun Container.renderSource(
    posX: Double,
    posY: Double,
    directionDeg: Double
) {
    x = posX
    y = posY
    rotation = Angle.fromDegrees(directionDeg)

    // Draw Rectangle
    solidRect(
        Constants.ROAD_RENDERER_ENDPOINT_LENGTH / 1.5,
        Constants.ROAD_RENDERER_TOTAL_STROKE_WIDTH,
        Colorization.sourceBackground
    ) {
        centered
    }
    renderSourceSymbolGray()
}

/**
 * Renders a funnel for vehicles to drive into,
 * with a colored arrow indicating the color of the required vehicle color.
 * When using colorblind mode, the arrow is replaced by a letter, corresponding to the vehicle 'color'
 *
 * Arguments:
 * - posX, posY: coordinates of the source
 * - directionDeg: angle (degree) the source is facing
 * - colorBlind: current setting off colorblind mode (true = on)
 *
 * Returns:
 * - Nothing, just visualizes the sink
 */
fun Container.renderSink(
    posX: Double,
    posY: Double,
    directionDeg: Double,
    symbolColor: String,
) {
    rotation = Angle.fromDegrees(directionDeg)

    val width = UI.WINDOW_WIDTH.toDouble()
    val height = UI.WINDOW_HEIGHT.toDouble()
    val edgeDist = 10.0

    x = when (posX) {
        0.0 -> edgeDist
        width -> width - edgeDist
        else -> posX.coerceIn(edgeDist, width - edgeDist)
    }

    y = when (posY) {
        0.0 -> edgeDist
        height -> height - edgeDist
        else -> posY.coerceIn(edgeDist, height - edgeDist)
    }

    // Funnel shape to indicate vehicles to drive into it
    graphics {
        fill(Colorization.sinkBackground) {
            val height = 12
            val roadSideWidth = 20
            val screenSideWith = 8

            moveTo(-height, -roadSideWidth)
            lineTo(height, -screenSideWith)
            lineTo(height, screenSideWith)
            lineTo(-height, roadSideWidth)
            close()
        }
    }
    renderSymbol(directionDeg, symbolColor)
}

private fun Container.renderSourceSymbolGray() {
    graphics {
        fill(Colorization.colorBlindObjective) {
            moveTo(4.0, 0.0)
            lineTo(-4.0, -5.0)
            lineTo(-4.0, 5.0)
            close()
        }
    }
}

private fun Container.renderSymbol(
    directionDeg: Double,
    color: String
) {

    // Colored triangle shows which color the sinks requires (colorful mode)
    if (!colorBlind) {
        graphics {
            fill(color.toRGBA()) {
                moveTo(4.0, 0.0)
                lineTo(-4.0, -5.0)
                lineTo(-4.0, 5.0)
                close()
            }
        }
    // Letter to replace color as an indicator (colorblind mode)
    } else {
        text(color.toLetter(), 20, Colorization.colorBlindSourceSinkText, alignment = TextAlignment.MIDDLE_CENTER) {
            rotation = Angle.fromDegrees(-directionDeg)
            y = 2.0
        }
    }
}
