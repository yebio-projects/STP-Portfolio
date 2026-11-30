package scenes

import korlibs.korge.scene.sceneContainer
import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.view.Text
import korlibs.korge.view.descendantsOfType
import service.server.ServerConnectionService
import utils.Strings
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SettingsSceneTest : ViewsForTesting() {

    @Test
    fun pageOneDisplaysDarkModeAndSpeedSettings() = viewsTest {
        val (graph, level) = createSceneTestData()
        val container = sceneContainer()

        container.changeTo {
            SettingsScene(
                roadGraph = graph,
                roadLevel = level,
                currentPage = 1
            )
        }

        val texts = assertNotNull(
            container.currentScene?.sceneView
        )
            .descendantsOfType<Text>()
            .map { it.text }

        assertTrue(Strings.darkMode in texts)
        assertTrue(Strings.cameraDetectionSpeed in texts)
        assertTrue(Strings.simulationSpeed in texts)
    }

    @Test
    fun pageTwoDisplaysCalibrationAndWorldSettings() = viewsTest {
        val previousClient = ServerConnectionService.client

        try {
            ServerConnectionService.client = null

            val (graph, level) = createSceneTestData()
            val container = sceneContainer()

            container.changeTo {
                SettingsScene(
                    roadGraph = graph,
                    roadLevel = level,
                    currentPage = 2
                )
            }

            val texts = assertNotNull(
                container.currentScene?.sceneView
            )
                .descendantsOfType<Text>()
                .map { it.text }

            assertTrue(Strings.charucoCalibration in texts)
            assertTrue(Strings.settingsCurrentWorld in texts)
            assertTrue(Strings.settingsNoCurrentWorld in texts)
        } finally {
            ServerConnectionService.client = previousClient
        }
    }

    @Test
    fun displaysOccupiedTableError() = viewsTest {
        val (graph, level) = createSceneTestData()
        val container = sceneContainer()

        container.changeTo {
            SettingsScene(
                roadGraph = graph,
                roadLevel = level,
                occupiedTableErrorVisible = true
            )
        }

        val texts = assertNotNull(
            container.currentScene?.sceneView
        )
            .descendantsOfType<Text>()
            .map { it.text }

        assertTrue(Strings.tableOccupiedError in texts)
        assertTrue(Strings.close in texts)
    }
}
