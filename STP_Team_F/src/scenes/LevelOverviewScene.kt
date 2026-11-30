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
import model.Level
import service.LevelLoading
import utils.ColorMode
import utils.Colorization
import utils.Colorization.currentColorMode
import utils.Constants
import utils.PerformanceLog
import utils.Strings
import utils.UI
import utils.localizedText
import utils.renderButton
import utils.shouldRenderProjectionInteractSquare
import service.renderer.VehicleBitmapCache
import service.camera.ProjectionButtonRegistry
import service.camera.ProjectionInputController
import utils.clickedByMouseOrProjection
import utils.UI.DARK_MODE_BUTTON_BORDER
import utils.UI.SQUARE_OFFSET


// This screen serves both as the level selector as well as the list of all saved constructions
class LevelOverviewScene (val levelList : List<Level>, val isLevelView : Boolean = true) : Scene() {
    override suspend fun SContainer.sceneMain() {
        val sceneStart = System.nanoTime()
        ProjectionButtonRegistry.clear()
        ProjectionInputController.start(this)

        val maxElements = 4                // Changeable variable for the maximum amount of displayed results per page
        val levelAmount = levelList.size   // Total amount of all levels / saves
        val xDist = 70.0                   // Distance from the edges of the screen on the x-Axis for buttons and list elements
        val innerBorder = 20               // Distance from rectangle to selectors on both x- and y-Axis
        val upperOuterBorder = 10
        val borderThickness = 6

        var currentPage = 0

        val selectorWidth = UI.WINDOW_WIDTH - (2 * xDist + 2 * innerBorder)
        val selectorHeight = 90
        val selectorDistY = 32

        uiContainer {
            this.scale = UI.SCALE
            val width = selectorWidth + (2 * innerBorder)
            val height = (selectorHeight * maxElements) + (selectorDistY * (maxElements - 1)) + (2 * innerBorder)
            position(xDist, upperOuterBorder)

            // Border
            roundRect(Size(width, height), RectCorners(20), Colorization.menuBorder)
            roundRect(Size(width - borderThickness, height - borderThickness), RectCorners(15), Colorization.applicationBackground) {
                position(borderThickness / 2, borderThickness / 2)
            }
        }

        // List of levels / saved constructions
        val listContainer = uiContainer { this.scale = UI.SCALE }

        // Refreshes the list after changing pages
        fun updateList() {
            val updateStart = System.nanoTime()
            listContainer.removeChildren()
            val currentResults = levelList.drop(currentPage * maxElements).take(maxElements)

            listContainer.apply {
                currentResults.forEachIndexed { index, level ->
                    // Creates clickable level selector
                    uiContainer {
                        size = Size(selectorWidth, selectorHeight)
                        position(xDist + innerBorder, upperOuterBorder + innerBorder + index * (selectorHeight + selectorDistY))

                        // Button visual
                        roundRect(Size(selectorWidth, selectorHeight), RectCorners(20), Colorization.menuBorder) { }
                        roundRect(Size(selectorWidth - borderThickness, selectorHeight - borderThickness), RectCorners(15), Colorization.menuButton) {
                            position(borderThickness / 2, borderThickness / 2)
                        }
                        localizedText({ Strings.levelLabel(level.getId()) }, 26, Colorization.text, alignment = TextAlignment.MIDDLE_LEFT) {
                            position(40, selectorHeight / 2)
                        }
                        localizedText({
                            if (isLevelView) {
                                Strings.levelDescription(level.getId(), level.getDescription())
                            } else {
                                Strings.formatSavedAt(level.getSavedAt())
                            }
                        }, 18, Colorization.text, alignment = TextAlignment.MIDDLE_LEFT) {
                            position(150, selectorHeight / 2)
                        }
                        if (shouldRenderProjectionInteractSquare()) {
                            // Interact Square
                            uiContainer {
                                val offset = SQUARE_OFFSET * 4
                                x = selectorWidth - selectorHeight + 10
                                y = offset / 2.0

                                roundRect(
                                    Size(selectorHeight - offset, selectorHeight - offset),
                                    RectCorners(8),
                                    Colorization.buttonSquareOuter
                                )
                                roundRect(
                                    Size(selectorHeight - offset - DARK_MODE_BUTTON_BORDER,
                                        selectorHeight - offset - DARK_MODE_BUTTON_BORDER),
                                    RectCorners(6),
                                    Colorization.buttonSquareInner)
                                {
                                    x = DARK_MODE_BUTTON_BORDER / 2.0
                                    y = DARK_MODE_BUTTON_BORDER / 2.0
                                }
                            }
                        }

                        // Button logic
                        val selectLevelAction = {
                            launch {
                                // Decide which view to switch to, depending on which one we are on right now
                                val level = if (isLevelView) {
                                    LevelLoading.playableLevelById(level.getId())
                                } else {
                                    val saveStateId = level.getSaveStateId()
                                    if (saveStateId != null) {
                                        LevelLoading.savedLevelBySaveStateId(saveStateId)
                                    } else {
                                        LevelLoading.savedLevelById(level.getId())
                                    }
                                }
                                if(level != null){
                                    val savedResults = level.getSimulationResults()
                                    val savedGraph = level.getRoadNetwork().getGraph()
                                    if (!isLevelView && savedResults.isNotEmpty() && savedGraph != null) {
                                        sceneContainer.changeTo {
                                            ResultScene(
                                                result = savedResults.last(),
                                                roadGraph = savedGraph,
                                                roadLevel = level,
                                                recordResult = false
                                            )
                                        }
                                    } else {
                                        sceneContainer.changeTo { RoadViewScene(level = level) }
                                    }
                                } else {
                                    print("Level $index could not be loaded, level overview: $isLevelView, index: $index\n")
                                }
                            }
                        }

                        uiButton {
                            size = parent?.size!!
                            if (UI.HIDE_BUTTONS) { this.alpha = 0.0 }
                        }.clickedByMouseOrProjection(selectLevelAction)
                    }
                }
            }
            PerformanceLog.logIfSlow("LevelOverviewScene.updateList items=${levelList.size}", updateStart)
        }

        updateList()

        // Buttons
        uiContainer {
            this.scale = UI.SCALE

            // Previous page button
            uiContainer {
                size = UI.DEFAULT_BUTTON_SIZE
                position(xDist, UI.Y_POS)

                // Button visual
                renderButton(
                    textProvider = { Strings.previousPage },
                    alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )

                // Button logic
                val previousPageAction = {
                    if (currentPage > 0) {
                        currentPage--
                        updateList()
                    }
                }

                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) { this.alpha = 0.0 }
                }.clickedByMouseOrProjection(previousPageAction)
            }

            // Next page button
            uiContainer {
                size = UI.DEFAULT_BUTTON_SIZE
                position((UI.WINDOW_WIDTH - (xDist + UI.BUTTON_WIDTH)), UI.Y_POS)

                // Button visual
                renderButton(
                    textProvider = { Strings.nextPage },
                    alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )

                // Button logic
                val nextPageAction = {
                    if ((currentPage + 1) * maxElements < levelAmount) {
                        currentPage++
                        updateList()
                    }
                }

                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) { this.alpha = 0.0 }
                }.clickedByMouseOrProjection(nextPageAction)
            }

            // Button to switch between level overview and saved levels
            uiContainer {
                size = UI.DEFAULT_BUTTON_SIZE
                centerXOnStage()
                y = UI.Y_POS

                // Switch to saved levels
                if (isLevelView) {

                    // Button visual
                    renderButton(
                        textProvider = { Strings.savedLevels },
                        alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                    )

                    // Button logic
                    val savedLevelsAction = {
                        launch {
                            currentPage = 0
                            val savedLevels = LevelLoading.savedLevels()
                            sceneContainer.changeTo { LevelOverviewScene(savedLevels, false) }
                        }
                    }

                    uiButton {
                        size = parent?.size!!
                        if (UI.HIDE_BUTTONS) { this.alpha = 0.0 }
                    }.clickedByMouseOrProjection(savedLevelsAction)

                // Switch to level overview
                } else {

                    // Button visual
                    renderButton(
                        textProvider = { Strings.backToOverview },
                        alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                    )

                    // Button logic
                    val backToOverviewAction = {
                        launch {
                            currentPage = 0
                            val playableLevels = LevelLoading.playableLevels()
                            sceneContainer.changeTo { LevelOverviewScene(playableLevels, true) }
                        }
                    }

                    uiButton {
                        size = parent?.size!!
                        if (UI.HIDE_BUTTONS) { this.alpha = 0.0 }
                    }.clickedByMouseOrProjection(backToOverviewAction)
                }
            }
        }
        VehicleBitmapCache.preload()
        installConnectionLossOverlay(
            launchAction = { action -> launch { action() } },
            onNewConnectionReady = {
                val playableLevels = LevelLoading.playableLevels()
                sceneContainer.changeTo { LevelOverviewScene(playableLevels, true) }
            }
        )
        PerformanceLog.logIfSlow("LevelOverviewScene.sceneMain total items=${levelList.size}", sceneStart)
    }
}
