package utils

import korlibs.image.text.TextAlignment
import korlibs.korge.ui.uiButton
import korlibs.korge.ui.uiContainer
import korlibs.korge.view.Container
import korlibs.korge.view.position
import korlibs.korge.view.roundRect
import korlibs.math.geom.RectCorners
import korlibs.math.geom.Size

fun Container.renderPopup(
    titleProvider: () -> String,
    messageProvider: () -> String,
    primaryButtonProvider: () -> String = { Strings.close },
    secondaryButtonProvider: (() -> String)? = null,
    onPrimary: () -> Unit = {},
    onSecondary: (() -> Unit)? = null
): Container {
    lateinit var overlay: Container
    overlay = uiContainer {
        size = Size(UI.WINDOW_WIDTH.toDouble(), UI.WINDOW_HEIGHT.toDouble())

        roundRect(size, RectCorners(0), Colorization.popUpBackground) {
            alpha = Colorization.popUpBackgroundAlpha
        }
        uiButton {
            size = parent!!.size
            alpha = 0.0
        }.clickedByMouseOrProjection({ }, playSound = false)

        val dialogWidth = 440.0
        val dialogHeight = if (secondaryButtonProvider == null) 170.0 else 220.0
        val borderThickness = 4.0
        val buttonWidth = 150.0
        val buttonHeight = UI.BUTTON_HEIGHT

        uiContainer {
            size = Size(dialogWidth, dialogHeight)
            position(
                (UI.WINDOW_WIDTH - dialogWidth) / 2,
                (UI.WINDOW_HEIGHT - dialogHeight) / 2
            )

            roundRect(Size(dialogWidth, dialogHeight), RectCorners(16), Colorization.menuBorder)
            roundRect(
                Size(dialogWidth - borderThickness, dialogHeight - borderThickness),
                RectCorners(14),
                Colorization.menuButton
            ) {
                position(borderThickness / 2, borderThickness / 2)
            }

            localizedText(titleProvider, 24, Colorization.text, alignment = TextAlignment.MIDDLE_CENTER) {
                position(dialogWidth / 2, 42.0)
            }
            localizedText(messageProvider, 18, Colorization.text, alignment = TextAlignment.MIDDLE_CENTER) {
                position(dialogWidth / 2, 82.0)
            }

            fun Container.popupButton(
                xPosition: Double,
                yPosition: Double,
                textProvider: () -> String,
                action: () -> Unit
            ) {
                uiContainer {
                    size = Size(buttonWidth, buttonHeight)
                    position(xPosition, yPosition)
                    renderButton(
                        width = buttonWidth,
                        height = buttonHeight,
                        textProvider = textProvider,
                        alphaVal = if (Colorization.currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA,
                        interactable = false
                    )
                    uiButton {
                        size = parent!!.size
                        if (UI.HIDE_BUTTONS) alpha = 0.0
                    }.clickedByMouseOrProjection {
                        overlay.removeFromParent()
                        action()
                    }
                }
            }

            if (secondaryButtonProvider == null) {
                popupButton(
                    (dialogWidth - buttonWidth) / 2,
                    110.0,
                    primaryButtonProvider,
                    onPrimary
                )
            } else {
                popupButton(
                    70.0,
                    145.0,
                    primaryButtonProvider,
                    onPrimary
                )
                popupButton(
                    dialogWidth - 70.0 - buttonWidth,
                    145.0,
                    secondaryButtonProvider,
                    onSecondary ?: {}
                )
            }
        }
    }
    return overlay
}

fun Container.renderConnectionTimeoutPopup(
    launchAction: (suspend () -> Unit) -> Unit,
    onReconnect: suspend () -> Unit,
    onOfflinePlay: suspend () -> Unit
) {
    renderPopup(
        titleProvider = { Strings.serverConnectionTimeoutTitle },
        messageProvider = { Strings.serverConnectionTimeoutMessage },
        primaryButtonProvider = { Strings.serverConnectionReconnect },
        secondaryButtonProvider = { Strings.playOffline },
        onPrimary = { launchAction { onReconnect() } },
        onSecondary = { launchAction { onOfflinePlay() } }
    )
}
