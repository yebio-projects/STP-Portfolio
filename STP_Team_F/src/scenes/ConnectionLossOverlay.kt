package scenes

import korlibs.image.color.Colors
import korlibs.image.text.TextAlignment
import korlibs.korge.ui.uiButton
import korlibs.korge.ui.uiContainer
import korlibs.korge.view.Container
import korlibs.korge.view.SContainer
import korlibs.korge.view.addUpdater
import korlibs.korge.view.position
import korlibs.korge.view.roundRect
import korlibs.korge.view.solidRect
import korlibs.math.geom.RectCorners
import korlibs.math.geom.Size
import service.SoundEffects
import kotlinx.coroutines.CancellationException
import service.server.ServerConnectionClient
import service.server.ServerConnectionAcknowledgmentTimeoutException
import service.server.ServerConnectionService
import utils.ColorMode
import utils.Colorization
import utils.Colorization.currentColorMode
import utils.Constants
import utils.Strings
import utils.UI
import utils.clickedByMouseOrProjection
import utils.localizedText
import utils.renderButton
import utils.renderConnectionTimeoutPopup

private enum class ConnectionLossOverlayMessage {
    CONNECTION_LOST,
    RECONNECT_FAILED,
    NEW_CONNECTION_FAILED
}

fun SContainer.installConnectionLossOverlay(
    launchAction: (suspend () -> Unit) -> Unit,
    onConnectionLossVisible: (() -> Unit)? = null,
    onNewConnectionReady: suspend () -> Unit
) {
    addUpdater {
        if (
            Constants.onlinePlay &&
            ServerConnectionService.connectionLossEvent != null &&
            !ServerConnectionService.connectionLossDialogOpen
        ) {
            ServerConnectionService.connectionLossDialogOpen = true
            SoundEffects.stopAll()
            onConnectionLossVisible?.invoke()
            showConnectionLossOverlay(
                launchAction = launchAction,
                onNewConnectionReady = onNewConnectionReady
            )
        }
    }
}

private fun SContainer.showConnectionLossOverlay(
    launchAction: (suspend () -> Unit) -> Unit,
    onNewConnectionReady: suspend () -> Unit
) {
    var message = ConnectionLossOverlayMessage.CONNECTION_LOST
    lateinit var overlay: Container

    fun messageText(): String {
        return when (message) {
            ConnectionLossOverlayMessage.CONNECTION_LOST -> Strings.serverConnectionLostMessage
            ConnectionLossOverlayMessage.RECONNECT_FAILED -> Strings.serverConnectionReconnectFailed
            ConnectionLossOverlayMessage.NEW_CONNECTION_FAILED -> Strings.serverConnectionNewConnectionFailed
        }
    }

    fun dismissOverlay() {
        ServerConnectionService.connectionLossDialogOpen = false
        overlay.removeFromParent()
    }

    overlay = uiContainer {
        size = Size(UI.WINDOW_WIDTH, UI.WINDOW_HEIGHT)

        solidRect(UI.WINDOW_WIDTH, UI.WINDOW_HEIGHT, Colors.BLACK) {
            alpha = 0.45
        }

        uiButton {
            size = Size(UI.WINDOW_WIDTH, UI.WINDOW_HEIGHT)
            alpha = 0.0
        }.clickedByMouseOrProjection({ }, playSound = false)

        uiContainer {
            val width = 720.0
            val height = 360.0
            val borderThickness = 4.0

            size = Size(width, height)
            position((UI.WINDOW_WIDTH - width) / 2.0, (UI.WINDOW_HEIGHT - height) / 2.0)

            roundRect(Size(width, height), RectCorners(20), Colorization.menuBorder)
            roundRect(Size(width - borderThickness, height - borderThickness), RectCorners(18), Colorization.menuButton) {
                position(borderThickness / 2.0, borderThickness / 2.0)
            }

            localizedText(
                { Strings.serverConnectionLostTitle },
                30.0,
                Colorization.text,
                alignment = TextAlignment.MIDDLE_CENTER
            ) {
                position(width / 2.0, 65.0)
            }

            localizedText(
                { messageText() },
                20.0,
                Colorization.text,
                alignment = TextAlignment.MIDDLE_CENTER
            ) {
                position(width / 2.0, 115.0)
            }

            fun button(y: Double, textProvider: () -> String, action: () -> Unit) {
                uiContainer {
                    size = UI.DEFAULT_BUTTON_SIZE
                    x = (width - UI.BUTTON_WIDTH) / 2.0
                    this.y = y

                    renderButton(
                        textProvider = textProvider,
                        alphaVal = if (currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                    )

                    uiButton {
                        size = parent?.size!!
                        if (UI.HIDE_BUTTONS) alpha = 0.0
                    }.clickedByMouseOrProjection(action)
                }
            }

            suspend fun reconnectToLastField() {
                val client = ServerConnectionService.client
                if (client == null) {
                    message = ConnectionLossOverlayMessage.RECONNECT_FAILED
                    return
                }

                try {
                    client.reconnectToLastField()
                    ServerConnectionService.clearConnectionLoss()
                    dismissOverlay()
                } catch (_: ServerConnectionAcknowledgmentTimeoutException) {
                    renderConnectionTimeoutPopup(
                        launchAction = launchAction,
                        onReconnect = {
                            reconnectToLastField()
                        },
                        onOfflinePlay = {
                            Constants.onlinePlay = false
                            val currentClient = ServerConnectionService.client
                            ServerConnectionService.client = null
                            ServerConnectionService.clearConnectionLoss()
                            runCatching { currentClient?.close() }
                            dismissOverlay()
                        }
                    )
                } catch (cause: CancellationException) {
                    throw cause
                } catch (cause: Throwable) {
                    if (Constants.DEBUG_SIMULATION) println("[ServerConnection] Reconnect failed: ${cause.message}")
                    message = ConnectionLossOverlayMessage.RECONNECT_FAILED
                }
            }

            button(160.0, { Strings.serverConnectionReconnect }) {
                launchAction {
                    reconnectToLastField()
                }
            }

            button(220.0, { Strings.serverConnectionNewConnection }) {
                launchAction {
                    val oldClient = ServerConnectionService.client
                    val newClient = ServerConnectionClient()

                    try {
                        newClient.prepareWorld()
                        runCatching { oldClient?.close() }
                        ServerConnectionService.client = newClient
                        Constants.onlinePlay = true
                        ServerConnectionService.clearConnectionLoss()
                        dismissOverlay()
                        onNewConnectionReady()
                    } catch (cause: CancellationException) {
                        runCatching { newClient.close() }
                        throw cause
                    } catch (cause: Throwable) {
                        runCatching { newClient.close() }
                        if (Constants.DEBUG_SIMULATION) println("[ServerConnection] New connection failed: ${cause.message}")
                        message = ConnectionLossOverlayMessage.NEW_CONNECTION_FAILED
                    }
                }
            }

            button(280.0, { Strings.serverConnectionContinueOffline }) {
                launchAction {
                    Constants.onlinePlay = false
                    val client = ServerConnectionService.client
                    ServerConnectionService.client = null
                    ServerConnectionService.clearConnectionLoss()
                    runCatching { client?.close() }
                    dismissOverlay()
                }
            }
        }
    }
}
