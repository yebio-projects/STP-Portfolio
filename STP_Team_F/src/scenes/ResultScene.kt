package scenes

import korlibs.image.text.TextAlignment
import korlibs.korge.scene.Scene
import korlibs.korge.ui.uiButton
import korlibs.korge.ui.uiContainer
import korlibs.korge.view.SContainer
import korlibs.korge.view.align.centerXOnStage
import korlibs.korge.view.position
import korlibs.korge.view.roundRect
import korlibs.math.geom.RectCorners
import korlibs.math.geom.Size
import kotlinx.coroutines.launch
import model.Graph
import model.Level
import model.SimpleSimulationResult
import service.LevelLoading
import service.SoundEffects
import service.camera.ProjectionButtonRegistry
import service.camera.ProjectionInputController
import utils.ColorMode
import utils.Colorization
import utils.Colorization.currentColorMode
import utils.Constants
import utils.PerformanceLog
import utils.Strings
import utils.UI
import utils.localizedText
import utils.renderButton
import utils.clickedByMouseOrProjection

class ResultScene(
    // Constructor
    private val result: SimpleSimulationResult,
    private val roadGraph: Graph,
    private val roadLevel: Level,
    private val recordResult: Boolean = true
) : Scene() {

    private val levelResults: List<SimpleSimulationResult> by lazy {
        if (recordResult) {
            roadLevel.addSimulationResult(result)
        }
        roadLevel.getSimulationResults()
    }

    override suspend fun SContainer.sceneMain() {
        val sceneStart = System.nanoTime()
        ProjectionButtonRegistry.clear()
        ProjectionInputController.start(this)
        SoundEffects.load()
        SoundEffects.stopCongestionWarning()

        if (result.isCongested || result.isDeadlocked) {
            SoundEffects.playDeadlock()
        } else {
            SoundEffects.playSuccess()
        }

        uiContainer {
            this.scale = UI.SCALE

            // Card Container
            uiContainer {
                val width = 800.0
                val height = 460.0
                size = Size(width, height)
                x = (UI.WINDOW_WIDTH - width) / 2
                y = (UI.WINDOW_HEIGHT - height) / 2

                val paddingX = 60.0
                val borderThickness = 4.0

                // Background card
                roundRect(Size(width, height), RectCorners(20), Colorization.menuBorder)
                roundRect(
                    Size(width - borderThickness, height - borderThickness),
                    RectCorners(18),
                    Colorization.menuButton
                ) {
                    position(borderThickness / 2, borderThickness / 2)
                }

                val hasFailed = result.isCongested || result.isDeadlocked
                var firstDisplayedRunIndex = maxOf(0, levelResults.size - RESULTS_PER_PAGE)

                // 1. title
                localizedText({
                    if (hasFailed) Strings.simulationFailed else Strings.simulationSuccessful
                }, 32.0, Colorization.text, alignment = TextAlignment.MIDDLE_LEFT) {
                    position(paddingX, 55.0)
                }

                // 2. statistics comparison
                val statisticRows = listOf(
                    { Strings.vehiclesSpawned },
                    { Strings.arrivedVehicles },
                    { Strings.congestion },
                    { Strings.deadlock },
                    { Strings.averageSpeed },
                    { Strings.simulationDuration }
                )
                val rowStartY = 135.0
                val rowDistance = 37.0

                statisticRows.forEachIndexed { index, label ->
                    localizedText(label, 20.0, Colorization.text, alignment = TextAlignment.MIDDLE_LEFT) {
                        position(paddingX, rowStartY + index * rowDistance)
                    }
                }

                val comparisonContainer = uiContainer()

                fun renderComparison() {
                    val renderStart = System.nanoTime()
                    comparisonContainer.removeChildren()
                    val displayedResults = levelResults.drop(firstDisplayedRunIndex).take(RESULTS_PER_PAGE)

                    comparisonContainer.apply {
                        displayedResults.forEachIndexed { columnIndex, comparedResult ->
                            val runNumber = firstDisplayedRunIndex + columnIndex + 1
                            val columnX = 370.0 + columnIndex * 145.0

                            localizedText(
                                { "${Strings.run} $runNumber" }, 20.0, Colorization.text,
                                alignment = TextAlignment.MIDDLE_LEFT
                            ) {
                                position(columnX, 95.0)
                            }

                            val values = listOf(
                                { comparedResult.totalVehiclesSpawned.toString() },
                                { comparedResult.arrivedVehiclesCount.toString() },
                                { Strings.booleanLabel(comparedResult.isCongested) },
                                { Strings.booleanLabel(comparedResult.isDeadlocked) },
                                { "%.1f km/h".format(comparedResult.averageSpeedKmh) },
                                { "%.1f ${Strings.seconds}".format(comparedResult.simulationDurationSeconds) }
                            )

                            values.forEachIndexed { index, value ->
                                localizedText(value, 18.0, Colorization.text, alignment = TextAlignment.MIDDLE_LEFT) {
                                    position(columnX, rowStartY + index * rowDistance)
                                }
                            }
                        }
                    }
                    PerformanceLog.logIfSlow("ResultScene.renderComparison results=${levelResults.size}", renderStart)
                }

                renderComparison()

                if (levelResults.size > RESULTS_PER_PAGE) {
                    localizedText({ "<" }, 24.0, Colorization.text, alignment = TextAlignment.MIDDLE_LEFT) {
                        position(320.0, 95.0)
                    }
                    uiButton {
                        size = Size(40.0, 40.0)
                        position(305.0, 75.0)
                        alpha = 0.0
                    }.clickedByMouseOrProjection {
                        if (firstDisplayedRunIndex > 0) {
                            firstDisplayedRunIndex--
                            renderComparison()
                        }
                    }

                    localizedText({ ">" }, 24.0, Colorization.text, alignment = TextAlignment.MIDDLE_LEFT) {
                        position(750.0, 95.0)
                    }
                    uiButton {
                        size = Size(40.0, 40.0)
                        position(735.0, 75.0)
                        alpha = 0.0
                    }.clickedByMouseOrProjection {
                        if (firstDisplayedRunIndex + RESULTS_PER_PAGE < levelResults.size) {
                            firstDisplayedRunIndex++
                            renderComparison()
                        }
                    }
                }

                var currentY = 398.0

                // Dynamic Fault Indication
                if (hasFailed) {
                    localizedText({ Strings.error }, 20.0, Colorization.text, alignment = TextAlignment.MIDDLE_LEFT) {
                        position(paddingX, 370.0)
                    }

                    if (result.isCongested) {
                        localizedText(
                            { Strings.sourceBlocked },
                            16.0,
                            Colorization.text,
                            alignment = TextAlignment.MIDDLE_LEFT
                        ) {
                            position(paddingX, currentY)
                        }
                        currentY += 24.0
                    }

                    if (result.isDeadlocked) {
                        localizedText(
                            { Strings.deadlockExplanation },
                            16.0,
                            Colorization.text,
                            alignment = TextAlignment.MIDDLE_LEFT
                        ) {
                            position(paddingX, currentY)
                        }
                        currentY += 24.0
                    }
                }
            }

            // button "back to simulation" at the bottom
            uiContainer {
                size = UI.DEFAULT_BUTTON_SIZE
                centerXOnStage()
                y = UI.Y_POS

                // button visual
                renderButton(
                    textProvider = { Strings.backToSimulation },
                    alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )

                // button logic
                val backToSimulationAction = {
                    launch {
                        // switch to simulation with old graph and level
                        sceneContainer.changeTo { RoadViewScene(roadGraph, roadLevel) }
                    }
                }

                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) {
                        this.alpha = 0.0
                    }
                }.clickedByMouseOrProjection(backToSimulationAction)
            }
        }
        installConnectionLossOverlay(
            launchAction = { action -> launch { action() } },
            onNewConnectionReady = {
                val playableLevels = LevelLoading.playableLevels()
                sceneContainer.changeTo { LevelOverviewScene(playableLevels, true) }
            }
        )
        PerformanceLog.logIfSlow("ResultScene.sceneMain total results=${levelResults.size}", sceneStart)
    }

    private companion object {
        const val RESULTS_PER_PAGE = 3
    }
}
