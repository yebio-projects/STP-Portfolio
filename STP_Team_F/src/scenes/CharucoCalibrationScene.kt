package scenes

import korlibs.image.color.Colors
import korlibs.image.format.readBitmap
import korlibs.image.text.TextAlignment
import korlibs.io.file.std.localVfs
import korlibs.korge.scene.Scene
import korlibs.korge.ui.uiButton
import korlibs.korge.ui.uiContainer
import korlibs.korge.view.Container
import korlibs.korge.view.SContainer
import korlibs.korge.view.Text
import korlibs.korge.view.align.centerXOnStage
import korlibs.korge.view.container
import korlibs.korge.view.image
import korlibs.korge.view.text
import korlibs.math.geom.Size2D
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import model.Graph
import model.Level
import service.LevelLoading
import service.camera.CharucoCalibrationService
import service.camera.ProjectionButtonRegistry
import service.camera.SharedCameraService
import utils.ColorMode
import utils.Colorization.currentColorMode
import utils.Constants
import utils.Strings
import utils.UI
import utils.clickedByMouseOrProjection
import utils.renderButton
import kotlin.time.Duration.Companion.milliseconds

enum class CalibrationExitTarget {
    SETTINGS,
    SERVER_CONNECT
}

class CharucoCalibrationScene(
    private val roadGraph: Graph? = null,
    private val roadLevel: Level? = null,
    private val exitTarget: CalibrationExitTarget = CalibrationExitTarget.SETTINGS
) : Scene() {
    private val cameraRoadDetectionService = SharedCameraService.cameraRoadDetectionService
    private var calibrationRunning = false
    private var boardRenderJob: Job? = null

    override suspend fun sceneAfterDestroy() {
        boardRenderJob?.cancel()
    }

    override suspend fun sceneBeforeLeaving() {
        boardRenderJob?.cancel()
    }

    override suspend fun SContainer.sceneMain() {
        ProjectionButtonRegistry.clear()

        val boardLayer = container()
        boardRenderJob = launch {
            runCatching {
                val boardPath = CharucoCalibrationService.writeProjectionBoard()
                val boardBitmap = localVfs(boardPath.toString()).readBitmap()
                if (!isActive || boardLayer.parent == null) return@launch

                boardLayer.image(boardBitmap) {
                    scaleX = UI.WINDOW_WIDTH.toDouble() / boardBitmap.width
                    scaleY = UI.WINDOW_HEIGHT.toDouble() / boardBitmap.height
                }
            }.onFailure { cause ->
                if (cause is CancellationException) throw cause
                if (Constants.DEBUG_SIMULATION) println("Failed to render ChArUco calibration board: ${cause.message}")
            }
        }

        val statusText = text("", textSize = 22.0, color = Colors.WHITE, alignment = TextAlignment.MIDDLE_CENTER) {
            centerXOnStage()
            y = 40.0
            visible = false
        }

        lateinit var controls: Container
        controls = uiContainer {
            this.scale = UI.SCALE

            uiContainer {
                size = Size2D(Constants.SETTINGS_MENU_BUTTON_WIDTH, UI.BUTTON_HEIGHT)
                x = (UI.WINDOW_WIDTH - Constants.SETTINGS_MENU_BUTTON_WIDTH) / 2.0 - 130.0
                y = UI.Y_POS

                renderButton(
                    width = Constants.SETTINGS_MENU_BUTTON_WIDTH,
                    textProvider = { Strings.runCharucoCalibration },
                    alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )

                val runCalibrationAction = {
                    startCalibrationCapture(statusText, controls)
                }

                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) this.alpha = 0.0
                }.clickedByMouseOrProjection(runCalibrationAction)
            }

            uiContainer {
                size = Size2D(Constants.SETTINGS_MENU_BUTTON_WIDTH, UI.BUTTON_HEIGHT)
                x = (UI.WINDOW_WIDTH - Constants.SETTINGS_MENU_BUTTON_WIDTH) / 2.0 + 130.0
                y = UI.Y_POS

                renderButton(
                    width = Constants.SETTINGS_MENU_BUTTON_WIDTH,
                    textProvider = {
                        when (exitTarget) {
                            CalibrationExitTarget.SETTINGS -> Strings.charucoCalibrationBack
                            CalibrationExitTarget.SERVER_CONNECT -> Strings.charucoCalibrationContinue
                        }
                    },
                    alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )

                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) this.alpha = 0.0
                }.clickedByMouseOrProjection(::navigateFromCalibration)
            }
        }
        installConnectionLossOverlay(
            launchAction = { action -> launch { action() } },
            onConnectionLossVisible = {
                boardRenderJob?.cancel()
            },
            onNewConnectionReady = {
                val playableLevels = LevelLoading.playableLevels()
                sceneContainer.changeTo { LevelOverviewScene(playableLevels, true) }
            }
        )
    }

    private fun startCalibrationCapture(statusText: Text, controls: Container) {
        if (calibrationRunning) return

        launch {
            calibrationRunning = true
            try {
                statusText.visible = false
                controls.visible = false
                delay(500.milliseconds)

                val result = runCatching {
                    cameraRoadDetectionService.createCalibrationFromCameraSnapshot()
                }

                statusText.visible = true
                statusText.color = if (result.getOrNull()?.success == true) Colors.LIGHTGREEN else Colors.RED
                statusText.text = if (result.getOrNull()?.success == true) {
                    Strings.charucoCalibrationReady
                } else {
                    val qualityMessage = result.getOrNull()?.qualityMessage
                    val missingIds = result.getOrNull()?.missingCornerIds?.joinToString(", ")
                    when {
                        !qualityMessage.isNullOrBlank() -> "${Strings.charucoCalibrationFailed}: $qualityMessage"
                        missingIds.isNullOrBlank() ->
                        Strings.charucoCalibrationFailed
                        else -> "${Strings.charucoCalibrationFailed}: $missingIds"
                    }
                }
            } finally {
                calibrationRunning = false
                controls.visible = true
            }
        }
    }

    private fun navigateFromCalibration() {
        if (calibrationRunning) return

        launch {
            when (exitTarget) {
                CalibrationExitTarget.SETTINGS -> {
                    val graph = requireNotNull(roadGraph) {
                        "Calibration settings exit requires a road graph."
                    }
                    val level = requireNotNull(roadLevel) {
                        "Calibration settings exit requires a road level."
                    }
                    sceneContainer.changeTo { SettingsScene(graph, level, 2) }
                }
                CalibrationExitTarget.SERVER_CONNECT -> {
                    sceneContainer.changeTo { ServerConnectScreen() }
                }
            }
        }
    }
}
