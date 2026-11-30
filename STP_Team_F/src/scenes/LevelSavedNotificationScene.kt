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
import kotlinx.coroutines.launch
import service.LevelLoading
import service.camera.ProjectionButtonRegistry
import service.camera.ProjectionInputController
import utils.ColorMode
import utils.Colorization
import utils.Colorization.currentColorMode
import utils.Constants
import utils.Strings
import utils.UI
import utils.localizedText
import utils.renderButton
import utils.clickedByMouseOrProjection

// This screen comes up after saving a level successfully
class LevelSavedNotificationScene : Scene() {
    override suspend fun SContainer.sceneInit() {
        ProjectionButtonRegistry.clear()
        ProjectionInputController.start(this)

        uiContainer {
            this.scale = UI.SCALE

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
            }

            localizedText({ Strings.savedLevelNotificationRow1 }, 20, Colorization.text, alignment = TextAlignment.MIDDLE_CENTER) {
                centerXOnStage()
                y = UI.WINDOW_HEIGHT / 2.0 - 22
            }
            localizedText({ Strings.savedLevelNotificationRow2 }, 20, Colorization.text, alignment = TextAlignment.MIDDLE_CENTER) {
                centerXOnStage()
                y = UI.WINDOW_HEIGHT / 2.0
            }
            localizedText({ Strings.savedLevelNotificationRow3 }, 20, Colorization.text, alignment = TextAlignment.MIDDLE_CENTER) {
                centerXOnStage()
                y = UI.WINDOW_HEIGHT / 2.0 + 22
            }

            // Button to return to the saved levels view
            uiContainer {
                size = UI.DEFAULT_BUTTON_SIZE
                centerXOnStage()
                y = UI.Y_POS

                // Button visual
                renderButton(
                    textProvider = { Strings.backToSavedLevels },
                    alphaVal = if(currentColorMode == ColorMode.DARK) 1.0 else UI.BUTTON_ALPHA
                )

                // Button logic
                val backToSavedLevelsAction = {
                    launch {
                        val savedLevels = LevelLoading.savedLevels()
                        sceneContainer.changeTo { LevelOverviewScene(savedLevels, false) }
                    }
                }

                uiButton {
                    size = parent?.size!!
                    if (UI.HIDE_BUTTONS) { this.alpha = 0.0 }
                }.clickedByMouseOrProjection(backToSavedLevelsAction)
            }
        }
        installConnectionLossOverlay(
            launchAction = { action -> launch { action() } },
            onNewConnectionReady = {
                val playableLevels = LevelLoading.playableLevels()
                sceneContainer.changeTo { LevelOverviewScene(playableLevels, true) }
            }
        )
    }

}
