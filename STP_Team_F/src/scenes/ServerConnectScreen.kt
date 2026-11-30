package scenes

import korlibs.image.text.TextAlignment
import korlibs.korge.scene.Scene
import korlibs.korge.ui.uiButton
import korlibs.korge.ui.uiContainer
import korlibs.korge.view.SContainer
import korlibs.korge.view.align.centerXOnStage
import korlibs.korge.view.align.centerYOnStage
import korlibs.korge.view.roundRect
import korlibs.math.geom.RectCorners
import korlibs.math.geom.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import service.LevelLoading
import service.server.ServerConnectionClient
import service.server.ServerConnectionService
import utils.ColorMode
import utils.Colorization
import utils.Colorization.currentColorMode
import utils.Constants
import utils.Constants.onlinePlay
import utils.Strings
import utils.UI
import utils.clickedByMouseOrProjection
import utils.localizedText
import utils.renderButton
import utils.renderPopup

class ServerConnectScreen(
    private val serverClientFactory: () -> ServerConnectionClient = { ServerConnectionClient() }
) : Scene() {
    override suspend fun SContainer.sceneMain() {
        uiContainer {
            this.scale = UI.SCALE
            val root = this

            uiContainer {
                val width = 700.0
                val height = 400.0

                roundRect(Size(width, height), RectCorners(20), Colorization.menuBorder) {
                    centerXOnStage()
                    centerYOnStage()
                }

                roundRect(Size(width - 4, height - 4), RectCorners(18), Colorization.menuButton) {
                    centerXOnStage()
                    centerYOnStage()
                }

                localizedText({ Strings.establishConnection }, 20, Colorization.text, alignment = TextAlignment.MIDDLE_CENTER) {
                    centerXOnStage()
                    y = height / 2.0 - 20
                }

                // Online play button
                uiContainer {
                    size = UI.DEFAULT_BUTTON_SIZE
                    centerXOnStage()
                    y = height / 2.0 + 60

                    // Button visual
                    renderButton(
                        textProvider = { Strings.connect },
                        alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                    )

                    // Button logic
                    val onlinePlayAction = {
                        launch {
                            val serverConnectionClient = serverClientFactory()
                            ServerConnectionService.client = serverConnectionClient

                            try {
                                ServerConnectionService.clearConnectionLoss()
                                withContext(Dispatchers.IO) {
                                    serverConnectionClient.checkHttpConnection()
                                }
                                sceneContainer.changeTo { OnlineConnectionModeScene() }
                            } catch (cause: Throwable) {
                                if (cause is CancellationException) {
                                    runCatching { serverConnectionClient.close() }
                                    ServerConnectionService.client = null
                                    throw cause
                                }
                                runCatching { serverConnectionClient.close() }
                                ServerConnectionService.client = null
                                root.renderPopup(
                                    titleProvider = { Strings.settingsOnlineConnectFailedTitle },
                                    messageProvider = { cause.message ?: Strings.settingsOnlineConnectFailedMessage },
                                    primaryButtonProvider = { Strings.ok }
                                )
                                if (Constants.DEBUG_SIMULATION) println("Failed to establish online connection: ${cause.message}")
                            }
                        }
                    }

                    uiButton {
                        size = parent?.size!!
                        if (UI.HIDE_BUTTONS) { this.alpha = 0.0 }
                    }.clickedByMouseOrProjection(onlinePlayAction)
                }

                // Offline play button
                uiContainer {
                    size = UI.DEFAULT_BUTTON_SIZE
                    centerXOnStage()
                    y = height / 2.0 + 180

                    // Button visual
                    renderButton(
                        textProvider = { Strings.playOffline },
                        alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                    )

                    // Button logic
                    val offlinePlayAction = {
                        launch {
                            onlinePlay = false
                            val playableLevels = LevelLoading.playableLevels()
                            sceneContainer.changeTo { LevelOverviewScene(playableLevels, true) }
                        }
                    }

                    uiButton {
                        size = parent?.size!!
                        if (UI.HIDE_BUTTONS) { this.alpha = 0.0 }
                    }.clickedByMouseOrProjection(offlinePlayAction)
                }
            }
            this@sceneMain.installConnectionLossOverlay(
                launchAction = { action -> launch { action() } },
                onNewConnectionReady = {
                    val playableLevels = LevelLoading.playableLevels()
                    sceneContainer.changeTo { LevelOverviewScene(playableLevels, true) }
                }
            )
        }
    }
}
