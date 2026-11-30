import korlibs.korge.*
import korlibs.korge.input.keys
import korlibs.korge.input.onClick
import korlibs.korge.scene.sceneContainer
import korlibs.korge.view.Container
import korlibs.korge.view.Stage
import korlibs.korge.view.addUpdater
import korlibs.korge.view.container
import korlibs.korge.view.position
import korlibs.korge.view.solidRect
import korlibs.korge.view.text
import korlibs.event.Key
import korlibs.image.color.Colors
import korlibs.image.color.RGBA
import korlibs.image.text.TextAlignment
import korlibs.math.geom.Anchor2D
import korlibs.math.geom.ScaleMode
import korlibs.math.geom.Size
import korlibs.render.CreateDefaultGameWindow
import korlibs.render.GameWindow
import korlibs.render.GameWindowCreationConfig
import korlibs.render.awt.AwtGameWindow
import korlibs.render.awt.NewAwtGameWindow
import scenes.CalibrationExitTarget
import scenes.CharucoCalibrationScene
import service.SoundEffects
import service.server.ServerConnectionService
import utils.Colorization
import utils.Constants
import utils.UI
import java.awt.Component as AwtComponent
import java.awt.Point as AwtPoint
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import javax.swing.JFrame

private const val TITLE_BAR_HEIGHT = 32.0
private const val WINDOW_BUTTON_WIDTH = 46.0
private const val WINDOW_BUTTON_TEXT_SIZE = 14.0

suspend fun main() {
    try {
        // Initialize window
        Korge(
            windowSize = Size(UI.WINDOW_WIDTH * UI.SCALE, UI.WINDOW_HEIGHT * UI.SCALE),
            backgroundColor = Colorization.applicationBackground,
            title = "Verkehrsinfarkt",
            displayMode = KorgeDisplayMode(
                scaleMode = ScaleMode.SHOW_ALL,
                scaleAnchor = Anchor2D.CENTER,
                clipBorders = true
            ),
            gameWindow = if (Constants.ENABLE_CUSTOM_FULLSCREEN_WINDOW) {
                CreateDefaultGameWindow(GameWindowCreationConfig(decorated = false))
            } else {
                null
            }
        ) {
            SoundEffects.load()
            if (Constants.ENABLE_CUSTOM_FULLSCREEN_WINDOW) {
                installWindowDrag(views.gameWindow)
                installWindowChrome(views.gameWindow)

                keys {
                    justDown(Key.F11) {
                        views.gameWindow.fullscreen = !views.gameWindow.fullscreen
                    }
                    justDown(Key.ESCAPE) {
                        if (views.gameWindow.fullscreen) {
                            views.gameWindow.fullscreen = false
                        }
                    }
                }
            }

            // Create themeChangeListener
            Colorization.setThemeChangeListener {
                views.clearColor = Colorization.applicationBackground
            }

            val sceneLayer = container {
                addUpdater {
                    if (!Constants.ENABLE_CUSTOM_FULLSCREEN_WINDOW || views.gameWindow.fullscreen) {
                        position(0.0, 0.0)
                        scaleX = 1.0
                        scaleY = 1.0
                    } else {
                        val contentScale = (UI.WINDOW_HEIGHT - TITLE_BAR_HEIGHT) / UI.WINDOW_HEIGHT
                        position((UI.WINDOW_WIDTH * (1.0 - contentScale)) / 2.0, TITLE_BAR_HEIGHT)
                        scaleX = contentScale
                        scaleY = contentScale
                    }
                }
            }

            // Load first Scene
            sceneLayer.sceneContainer().changeTo {
                CharucoCalibrationScene(exitTarget = CalibrationExitTarget.SERVER_CONNECT)
            }
        }
    } finally {
        runCatching { ServerConnectionService.client?.close() }
        ServerConnectionService.client = null
    }
}

private fun Stage.installWindowChrome(gameWindow: GameWindow) {
    container {
        visible = !gameWindow.fullscreen
        addUpdater {
            visible = !gameWindow.fullscreen
        }

        solidRect(UI.WINDOW_WIDTH.toDouble(), TITLE_BAR_HEIGHT, Colorization.menuButton)
        text("Verkehrsinfarkt", textSize = 14.0, color = Colorization.buttonText, alignment = TextAlignment.MIDDLE_LEFT) {
            position(12.0, TITLE_BAR_HEIGHT / 2.0)
        }

        val frame = gameWindow.awtFrame()
        windowButton("__", UI.WINDOW_WIDTH - WINDOW_BUTTON_WIDTH * 3) {
            frame?.extendedState = JFrame.ICONIFIED
        }
        windowButton("[]", UI.WINDOW_WIDTH - WINDOW_BUTTON_WIDTH * 2) {
            gameWindow.fullscreen = true
        }
        windowButton("X", UI.WINDOW_WIDTH - WINDOW_BUTTON_WIDTH, closeColor = Colors["#b3261e"]) {
            gameWindow.close(0)
        }
    }
}

private fun Container.windowButton(
    label: String,
    x: Double,
    closeColor: RGBA = Colors.TRANSPARENT,
    action: () -> Unit,
) {
    container {
        position(x, 0.0)
        solidRect(WINDOW_BUTTON_WIDTH, TITLE_BAR_HEIGHT, closeColor)
        text(label, textSize = WINDOW_BUTTON_TEXT_SIZE, color = Colorization.buttonText, alignment = TextAlignment.MIDDLE_CENTER) {
            position(WINDOW_BUTTON_WIDTH / 2.0, TITLE_BAR_HEIGHT / 2.0)
        }
        onClick {
            action()
        }
    }
}

private fun installWindowDrag(gameWindow: GameWindow) {
    val frame = gameWindow.awtFrame() ?: return
    var dragStart: AwtPoint? = null
    var frameStart: AwtPoint? = null

    fun isTitleDragArea(event: MouseEvent): Boolean {
        val buttonAreaStart = frame.width - (WINDOW_BUTTON_WIDTH * 3).toInt()
        return !gameWindow.fullscreen &&
            event.y in 0..TITLE_BAR_HEIGHT.toInt() &&
            event.x < buttonAreaStart &&
            (frame.extendedState and JFrame.MAXIMIZED_BOTH) != JFrame.MAXIMIZED_BOTH
    }

    val mouseListener = object : MouseAdapter() {
        override fun mousePressed(event: MouseEvent) {
            if (!isTitleDragArea(event)) return
            dragStart = event.locationOnScreen
            frameStart = frame.location
        }

        override fun mouseReleased(event: MouseEvent) {
            dragStart = null
            frameStart = null
        }
    }

    val mouseMotionListener = object : MouseMotionAdapter() {
        override fun mouseDragged(event: MouseEvent) {
            val start = dragStart ?: return
            val origin = frameStart ?: return
            frame.setLocation(
                origin.x + event.locationOnScreen.x - start.x,
                origin.y + event.locationOnScreen.y - start.y
            )
        }
    }

    listOf<AwtComponent>(frame, frame.contentPane, frame.rootPane).forEach { component ->
        component.addMouseListener(mouseListener)
        component.addMouseMotionListener(mouseMotionListener)
    }
}

private fun GameWindow.awtFrame(): JFrame? = when (this) {
    is AwtGameWindow -> frame
    is NewAwtGameWindow -> frame
    else -> null
}
