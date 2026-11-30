package scenes

import korlibs.image.text.TextAlignment
import korlibs.korge.scene.Scene
import korlibs.korge.ui.clicked
import korlibs.korge.ui.uiButton
import korlibs.korge.ui.uiContainer
import korlibs.korge.view.Container
import korlibs.korge.view.SContainer
import korlibs.korge.view.position
import korlibs.korge.view.roundRect
import korlibs.math.geom.RectCorners
import korlibs.math.geom.Size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import model.Graph
import model.Level
import service.LevelLoading
import service.SoundEffects
import service.camera.ProjectionButtonRegistry
import service.camera.ProjectionInputController
import service.server.ServerConnectionClient
import service.server.ServerConnectionService
import utils.AppLanguage
import utils.ColorMode
import utils.Colorization
import utils.Colorization.colorBlind
import utils.Colorization.currentColorMode
import utils.Constants
import utils.Constants.SETTINGS_MENU_BUTTON_WIDTH
import utils.PerformanceLog
import utils.Strings
import utils.UI
import utils.localizedText
import utils.renderButton
import utils.clickedByMouseOrProjection
import utils.renderPopup

// This screen comes up after saving a level successfully
class SettingsScene(
    val roadGraph: Graph,
    val roadLevel: Level,
    val currentPage: Int = 0,
    private val occupiedTableErrorVisible: Boolean = false,
    private val serverClientFactory: () -> ServerConnectionClient = { ServerConnectionClient() }
) : Scene() {
    override suspend fun SContainer.sceneInit() {
        val sceneStart = System.nanoTime()
        ProjectionButtonRegistry.clear()
        ProjectionInputController.start(this)
        var sceneNavigationInProgress = false

        fun navigateOnce(action: suspend () -> Unit) {
            if (sceneNavigationInProgress) return
            sceneNavigationInProgress = true
            launch {
                try {
                    action()
                } finally {
                    sceneNavigationInProgress = false
                }
            }
        }

        if (currentPage == 2) {
            launch {
                runCatching {
                    PerformanceLog.measureSuspend("SettingsScene.refreshWorldFields") {
                    ServerConnectionService.activeOnlineClient()?.refreshWorldFields()
                    }
                }.onFailure { cause ->
                    if (Constants.DEBUG_SIMULATION) println("[ServerConnection] Could not refresh matrix: ${cause.message}")
                }
            }
        }

        fun refreshSettingsScene() {
            navigateOnce {
                sceneContainer.changeTo { SettingsScene(roadGraph, roadLevel, currentPage) }
            }
        }

        val maxSettingsPage = 2

        uiContainer {
            this.scale = UI.SCALE
            val settingsRoot = this

            // Settings list
            uiContainer {
                size = Size(Constants.SETTINGS_BOX_WIDTH, Constants.SETTINGS_BOX_HEIGHT)
                x = (UI.WINDOW_WIDTH - Constants.SETTINGS_BOX_WIDTH) / 2
                y = (UI.WINDOW_HEIGHT - Constants.SETTINGS_BOX_HEIGHT) / 2

                // Background
                uiContainer {
                    roundRect(
                        Size(Constants.SETTINGS_BOX_WIDTH, Constants.SETTINGS_BOX_HEIGHT), RectCorners(20),
                        Colorization.menuBorder
                    ) {
                    }

                    roundRect(
                        Size(
                            Constants.SETTINGS_BOX_WIDTH - Constants.SETTINGS_LINE_HEIGHT,
                            Constants.SETTINGS_BOX_HEIGHT - Constants.SETTINGS_LINE_HEIGHT
                        ), RectCorners(18), Colorization.menuButton
                    ) {
                        position(2, 2)
                    }
                }

                when (currentPage) {
                    0 -> {
                        settingsSection(
                            y = Constants.SETTINGS_PADDING_Y,
                            labelProvider = { Strings.colorBlindMode }
                        ) {
                            settingsActionButton(
                                x = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - Constants.SETTINGS_BUTTON_WIDTH,
                                textProvider = { if (colorBlind) Strings.disable else Strings.enable },
                                onClick = {
                                    colorBlind = !colorBlind
                                    refreshSettingsScene()
                                }
                            )
                        }

                        settingsSection(
                            y = Constants.SETTINGS_PADDING_Y + Constants.SETTINGS_BUTTON_DIST_Y,
                            labelProvider = { Strings.weather }
                        ) {
                            lateinit var sunButtonVisual: Container
                            lateinit var rainButtonVisual: Container
                            lateinit var snowButtonVisual: Container

                            fun updateWeatherButtonSelection() {
                                sunButtonVisual.alpha = if (Constants.mu == Constants.WEATHER_SUN) 0.5 else 1.0
                                rainButtonVisual.alpha = if (Constants.mu == Constants.WEATHER_RAIN) 0.5 else 1.0
                                snowButtonVisual.alpha = if (Constants.mu == Constants.WEATHER_SNOW) 0.5 else 1.0
                            }

                            sunButtonVisual = settingsActionButton(
                                x = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - Constants.SETTINGS_BUTTON_WIDTH,
                                textProvider = { Strings.weatherSun },
                                onClick = {
                                    Constants.mu = Constants.WEATHER_SUN
                                    updateWeatherButtonSelection()
                                }
                            )

                            rainButtonVisual = settingsActionButton(
                                x = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - 2 * Constants.SETTINGS_BUTTON_WIDTH - Constants.SETTINGS_BUTTON_DIST_X,
                                textProvider = { Strings.weatherRain },
                                onClick = {
                                    Constants.mu = Constants.WEATHER_RAIN
                                    updateWeatherButtonSelection()
                                }
                            )

                            snowButtonVisual = settingsActionButton(
                                x = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - 3 * Constants.SETTINGS_BUTTON_WIDTH - 2 * Constants.SETTINGS_BUTTON_DIST_X,
                                textProvider = { Strings.weatherSnow },
                                onClick = {
                                    Constants.mu = Constants.WEATHER_SNOW
                                    updateWeatherButtonSelection()
                                }
                            )

                            updateWeatherButtonSelection()
                        }

                        settingsSection(
                            y = Constants.SETTINGS_PADDING_Y + 2 * Constants.SETTINGS_BUTTON_DIST_Y,
                            labelProvider = { Strings.language },
                            divider = false
                        ) {
                            lateinit var germanButtonVisual: Container
                            lateinit var englishButtonVisual: Container

                            fun updateLanguageButtonSelection() {
                                germanButtonVisual.alpha = if (Strings.currentLanguage == AppLanguage.GERMAN) 0.5 else 1.0
                                englishButtonVisual.alpha = if (Strings.currentLanguage == AppLanguage.ENGLISH) 0.5 else 1.0
                            }

                            germanButtonVisual = settingsActionButton(
                                x = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - Constants.SETTINGS_BUTTON_WIDTH,
                                textProvider = { Strings.languageGerman },
                                onClick = {
                                    Strings.currentLanguage = AppLanguage.GERMAN
                                    updateLanguageButtonSelection()
                                }
                            )

                            englishButtonVisual = settingsActionButton(
                                x = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - 2 * Constants.SETTINGS_BUTTON_WIDTH - Constants.SETTINGS_BUTTON_DIST_X,
                                textProvider = { Strings.languageEnglish },
                                onClick = {
                                    Strings.currentLanguage = AppLanguage.ENGLISH
                                    updateLanguageButtonSelection()
                                }
                            )

                            updateLanguageButtonSelection()
                        }
                    }

                    1 -> {
                        settingsSection(
                            y = Constants.SETTINGS_PADDING_Y,
                            labelProvider = { Strings.darkMode }
                        ) {
                            settingsActionButton(
                                x = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - Constants.SETTINGS_BUTTON_WIDTH,
                                textProvider = {
                                    if (currentColorMode == ColorMode.DARK) Strings.disable else Strings.enable
                                },
                                onClick = {
                                    SoundEffects.playClick()
                                    currentColorMode = if (currentColorMode == ColorMode.DARK) {
                                        ColorMode.LIGHT
                                    } else {
                                        ColorMode.DARK
                                    }
                                    refreshSettingsScene()
                                },
                                playSound = false
                            )
                        }

                        settingsSection(
                            y = Constants.SETTINGS_PADDING_Y + Constants.SETTINGS_BUTTON_DIST_Y,
                            labelProvider = { Strings.cameraDetectionSpeed }
                        ) {
                            val controlX =
                                Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - Constants.SETTINGS_BUTTON_WIDTH

                            settingsStepperControl(
                                controlX = controlX,
                                valueTextProvider = { "${Constants.detectionInterval}s" },
                                onDecrease = {
                                    if (Constants.detectionInterval - 1 > 0) {
                                        Constants.detectionInterval--
                                    }
                                },
                                onIncrease = {
                                    Constants.detectionInterval++
                                }
                            )
                        }

                        settingsSection(
                            y = Constants.SETTINGS_PADDING_Y + 2 * Constants.SETTINGS_BUTTON_DIST_Y,
                            labelProvider = { Strings.simulationSpeed },
                            divider = false
                        ) {
                            val controlX =
                                Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - Constants.SETTINGS_BUTTON_WIDTH

                            settingsStepperControl(
                                controlX = controlX,
                                valueTextProvider = { "${Constants.SIMULATION_SPEED}x" },
                                onDecrease = {
                                    if (Constants.SIMULATION_SPEED > Constants.MIN_SIMULATION_SPEED) {
                                        Constants.SIMULATION_SPEED--
                                    }
                                },
                                onIncrease = {
                                    if (Constants.SIMULATION_SPEED < Constants.MAX_SIMULATION_SPEED) {
                                        Constants.SIMULATION_SPEED++
                                    }
                                }
                            )
                        }
                    }

                    else -> {
                        settingsSection(
                            y = Constants.SETTINGS_PADDING_Y,
                            labelProvider = { Strings.charucoCalibration }
                        ) {
                            settingsActionButton(
                                x = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X - Constants.SETTINGS_BUTTON_WIDTH,
                                textProvider = { Strings.openCharucoCalibration },
                                onClick = {
                                    navigateOnce {
                                        sceneContainer.changeTo { CharucoCalibrationScene(roadGraph, roadLevel) }
                                    }
                                }
                            )
                        }

                        settingsSection(
                            y = Constants.SETTINGS_PADDING_Y + Constants.SETTINGS_BUTTON_DIST_Y,
                            height = Constants.SETTINGS_BUTTON_DIST_Y,
                            labelProvider = { Strings.settingsCurrentWorld },
                            dividerY = Constants.SETTINGS_BUTTON_DIST_Y - Constants.SETTINGS_LINE_HEIGHT / 2
                        ) {
                            val contentWidth = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X
                            val serverClient = ServerConnectionService.activeOnlineClient()
                            val worldLabel = serverClient?.getCurrentWorldId()?.ifBlank { null }
                                ?: Strings.settingsNoCurrentWorld
                            val displayedWorldLabel = if (worldLabel.length > MAX_DISPLAYED_WORLD_ID_LENGTH) {
                                worldLabel.take(MAX_DISPLAYED_WORLD_ID_LENGTH - 3) + "..."
                            } else {
                                worldLabel
                            }
                            val worldTextSize = if (displayedWorldLabel.length > 28) {
                                16.0
                            } else {
                                Constants.SETTINGS_TEXT_SIZE
                            }

                            localizedText(
                                { displayedWorldLabel },
                                worldTextSize,
                                Colorization.text,
                                alignment = TextAlignment.MIDDLE_LEFT
                            ) {
                                position(contentWidth - UI.BUTTON_WIDTH - 80.0, UI.BUTTON_HEIGHT / 2 + 6)
                            }

                            settingsActionButton(
                                x = contentWidth - UI.BUTTON_WIDTH,
                                y = UI.BUTTON_HEIGHT + 8.0,
                                width = UI.BUTTON_WIDTH,
                                textProvider = {
                                    if (Constants.onlinePlay) {
                                        Strings.settingsChangeWorldField
                                    } else {
                                        Strings.settingsConnectOnline
                                    }
                                },
                                onClick = {
                                    navigateOnce {
                                        if (Constants.onlinePlay) {
                                            sceneContainer.changeTo {
                                                JoinWorldFieldSelectionScene(
                                                    JoinFieldSelectionMode.Settings(
                                                        roadGraph = roadGraph,
                                                        roadLevel = roadLevel,
                                                        returnPage = currentPage
                                                    )
                                                )
                                            }
                                        } else {
                                            connectOnlineFromSettings(settingsRoot)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Buttons
            uiContainer {
                this.scale = UI.SCALE

                settingsActionButton(
                    x = (UI.WINDOW_WIDTH - Constants.SETTINGS_BOX_WIDTH) / 2,
                    y = UI.Y_POS,
                    width = SETTINGS_MENU_BUTTON_WIDTH,
                    textProvider = { Strings.previousPage },
                    onClick = {
                        navigateOnce {
                            sceneContainer.changeTo {
                                SettingsScene(roadGraph, roadLevel, maxOf(0, currentPage - 1))
                            }
                        }
                    }
                )

                settingsActionButton(
                    x = (UI.WINDOW_WIDTH - Constants.SETTINGS_BOX_WIDTH) / 2 + (Constants.SETTINGS_BOX_WIDTH - SETTINGS_MENU_BUTTON_WIDTH),
                    y = UI.Y_POS,
                    width = SETTINGS_MENU_BUTTON_WIDTH,
                    textProvider = { Strings.nextPage },
                    onClick = {
                        navigateOnce {
                            sceneContainer.changeTo {
                                SettingsScene(roadGraph, roadLevel, minOf(maxSettingsPage, currentPage + 1))
                            }
                        }
                    }
                )

                settingsActionButton(
                    x = (UI.WINDOW_WIDTH - SETTINGS_MENU_BUTTON_WIDTH) / 2,
                    y = UI.Y_POS,
                    width = SETTINGS_MENU_BUTTON_WIDTH,
                    textProvider = { Strings.backToLevel },
                    onClick = {
                        navigateOnce {
                            sceneContainer.changeTo { RoadViewScene(roadGraph, roadLevel) }
                        }
                    }
                )
            }

            if (occupiedTableErrorVisible) {
                renderOccupiedTableErrorDialog()
            }
        }
        installConnectionLossOverlay(
            launchAction = { action -> launch { action() } },
            onNewConnectionReady = {
                val playableLevels = LevelLoading.playableLevels()
                sceneContainer.changeTo { LevelOverviewScene(playableLevels, true) }
            }
        )
        PerformanceLog.logIfSlow("SettingsScene.sceneInit total page=$currentPage", sceneStart)
    }

    private suspend fun connectOnlineFromSettings(root: Container) {
        Constants.onlinePlay = false
        ServerConnectionService.clearConnectionLoss()

        val existingClient = ServerConnectionService.client
        val canReuseExistingClient = existingClient != null &&
            existingClient.getConnectedFieldId() == null &&
            withContext(Dispatchers.IO) { !existingClient.checkConnectionStatus() }
        val client = if (canReuseExistingClient) {
            existingClient
        } else {
            runCatching { existingClient?.close() }
            serverClientFactory()
        }

        ServerConnectionService.client = client

        try {
            PerformanceLog.measureSuspend("SettingsScene.checkHttpConnection") {
                withContext(Dispatchers.IO) {
                    client.checkHttpConnection()
                }
            }
            sceneContainer.changeTo {
                OnlineConnectionModeScene(
                    OnlineConnectionMode.Settings(
                        roadGraph = roadGraph,
                        roadLevel = roadLevel,
                        returnPage = currentPage,
                        ownsTemporaryClient = true
                    )
                )
            }
        } catch (cause: Throwable) {
            if (cause is CancellationException) {
                runCatching { client.close() }
                if (ServerConnectionService.client === client) {
                    ServerConnectionService.client = null
                }
                throw cause
            }
            runCatching { client.close() }
            if (ServerConnectionService.client === client) {
                ServerConnectionService.client = null
            }
            root.renderPopup(
                titleProvider = { Strings.settingsOnlineConnectFailedTitle },
                messageProvider = { Strings.settingsOnlineConnectFailedMessage },
                primaryButtonProvider = { Strings.retry }
            )
            if (Constants.DEBUG_SIMULATION) println("Failed to establish online connection from settings: ${cause.message}")
        }
    }

    private fun Container.renderOccupiedTableErrorDialog() {
        lateinit var dialogOverlay: Container
        dialogOverlay = uiContainer {
            size = Size(UI.WINDOW_WIDTH.toDouble(), UI.WINDOW_HEIGHT.toDouble())

            uiButton {
                size = parent!!.size
                alpha = 0.0
            }.clicked { }

            val dialogWidth = 400.0
            val dialogHeight = 135.0
            val borderThickness = 4.0
            val closeButtonWidth = 120.0
            val closeButtonHeight = 45.0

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

                localizedText(
                    { Strings.tableOccupiedError },
                    Constants.SETTINGS_TEXT_SIZE,
                    Colorization.text,
                    alignment = TextAlignment.MIDDLE_CENTER
                ) {
                    position(dialogWidth / 2, 48.0)
                }

                uiContainer {
                    size = Size(closeButtonWidth, closeButtonHeight)
                    position((dialogWidth - closeButtonWidth) / 2, 75.0)

                    roundRect(Size(closeButtonWidth, closeButtonHeight), RectCorners(12), Colorization.menuBorder)
                    roundRect(
                        Size(closeButtonWidth - borderThickness, closeButtonHeight - borderThickness),
                        RectCorners(10),
                        Colorization.menuButton
                    ) {
                        position(borderThickness / 2, borderThickness / 2)
                    }

                    localizedText(
                        { Strings.close },
                        UI.BUTTON_TEXT_SIZE,
                        Colorization.text,
                        alignment = TextAlignment.MIDDLE_CENTER
                    ) {
                        position(closeButtonWidth / 2, closeButtonHeight / 2 + 2)
                    }

                    val closeDialogAction = {
                        dialogOverlay.removeFromParent()
                    }

                    uiButton {
                        size = parent!!.size
                        alpha = 0.0
                    }.clickedByMouseOrProjection(closeDialogAction)
                }
            }
        }
    }

    private fun Container.settingsSection(
        y: Double,
        height: Double = UI.BUTTON_HEIGHT,
        labelProvider: () -> String,
        divider: Boolean = true,
        dividerY: Double = UI.BUTTON_HEIGHT + Constants.SETTINGS_PADDING_Y - Constants.SETTINGS_LINE_HEIGHT / 2,
        content: Container.() -> Unit
    ) {
        val contentWidth = Constants.SETTINGS_BOX_WIDTH - 2 * Constants.SETTINGS_PADDING_X

        uiContainer {
            size = Size(contentWidth, height)
            position(Constants.SETTINGS_PADDING_X, y)

            localizedText(
                labelProvider,
                Constants.SETTINGS_TEXT_SIZE,
                Colorization.text,
                alignment = TextAlignment.MIDDLE_LEFT
            ) {
                position(0, UI.BUTTON_HEIGHT / 2 + 6)
            }

            if (divider) {
                roundRect(
                    Size(contentWidth, Constants.SETTINGS_LINE_HEIGHT - 1),
                    RectCorners(2),
                    Colorization.menuBorder
                ) {
                    position(0, dividerY)
                }
            }
            content()
        }
    }

    private fun Container.settingsActionButton(
        x: Double,
        y: Double = 0.0,
        width: Double = Constants.SETTINGS_BUTTON_WIDTH,
        height: Double = UI.BUTTON_HEIGHT,
        textProvider: () -> String,
        onClick: () -> Unit,
        alphaVal: Double = if (currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA,
        playSound: Boolean = true
    ): Container {
        lateinit var buttonVisual: Container

        uiContainer {
            size = Size(width, height)
            position(x, y)

            buttonVisual = renderButton(
                width,
                textProvider = textProvider,
                alphaVal = alphaVal,
                interactable = false
            )

            uiButton {
                size = parent!!.size
                if (UI.HIDE_BUTTONS) {
                    this.alpha = 0.0
                }
            }.clickedByMouseOrProjection(onClick, playSound = playSound)
        }

        return buttonVisual
    }

    private fun Container.settingsStepperControl(
        controlX: Double,
        valueTextProvider: () -> String,
        onDecrease: () -> Unit,
        onIncrease: () -> Unit
    ) {
        val controlWidth = Constants.SETTINGS_BUTTON_WIDTH
        val adjustmentButtonWidth = Constants.ADJUSTMENT_BUTTON_WIDTH
        val speedButtonSpacing = Constants.ADJUSTMENT_BUTTON_SPACING
        val valueWidth = controlWidth - 2 * adjustmentButtonWidth - 2 * speedButtonSpacing

        settingsActionButton(
            x = controlX,
            width = adjustmentButtonWidth,
            textProvider = { "-" },
            onClick = onDecrease
        )

        renderButton(
            valueWidth,
            textProvider = valueTextProvider,
            alphaVal = if (currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA,
            interactable = false
        ).position(controlX + adjustmentButtonWidth + speedButtonSpacing, 0)

        settingsActionButton(
            x = controlX + controlWidth - adjustmentButtonWidth,
            width = adjustmentButtonWidth,
            textProvider = { "+" },
            onClick = onIncrease
        )
    }

    private companion object {
        const val MAX_DISPLAYED_WORLD_ID_LENGTH = 46
    }
}
