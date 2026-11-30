package scenes

import korlibs.korge.scene.sceneContainer
import korlibs.korge.tests.ViewsForTesting
import service.SoundEffects
import service.camera.ProjectionInputController
import model.SimpleSimulationResult
import utils.Constants
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ResultSceneTest : ViewsForTesting() {

    @Test
    fun opensSuccessfulResultScene() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay

        try {
            Constants.onlinePlay = false

            val (graph, level) = createSceneTestData()

            val result = SimpleSimulationResult(
                isCongested = false,
                isDeadlocked = false,
                totalVehiclesSpawned = 5,
                arrivedVehiclesCount = 4,
                averageSpeedKmh = 32.5,
                simulationDurationSeconds = 60.0
            )

            val container = sceneContainer()

            container.changeTo {
                ResultScene(
                    result = result,
                    roadGraph = graph,
                    roadLevel = level,
                    recordResult = false
                )
            }

            val currentScene = assertNotNull(container.currentScene)

            assertTrue(
                currentScene is ResultScene,
                "The current scene should be ResultScene."
            )

            assertNotNull(
                currentScene.sceneView,
                "ResultScene should have a scene view."
            )
        } finally {
            SoundEffects.stopAll()
            Constants.onlinePlay = previousOnlinePlay
        }
    }

    @Test
    fun opensCongestionResultScene() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay

        try {
            Constants.onlinePlay = false

            val (graph, level) = createSceneTestData()

            val result = SimpleSimulationResult(
                isCongested = true,
                isDeadlocked = false,
                totalVehiclesSpawned = 5,
                arrivedVehiclesCount = 2,
                averageSpeedKmh = 8.0,
                simulationDurationSeconds = 90.0
            )

            val container = sceneContainer()

            container.changeTo {
                ResultScene(
                    result = result,
                    roadGraph = graph,
                    roadLevel = level,
                    recordResult = false
                )
            }

            val currentScene = assertNotNull(container.currentScene)

            assertTrue(
                currentScene is ResultScene,
                "A congestion result should open ResultScene."
            )

            assertNotNull(
                currentScene.sceneView,
                "ResultScene should have a scene view."
            )
        } finally {
            SoundEffects.stopAll()
            Constants.onlinePlay = previousOnlinePlay
        }
    }

    @Test
    fun opensDeadlockResultScene() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay

        try {
            Constants.onlinePlay = false

            val (graph, level) = createSceneTestData()

            val result = SimpleSimulationResult(
                isCongested = false,
                isDeadlocked = true,
                totalVehiclesSpawned = 6,
                arrivedVehiclesCount = 1,
                averageSpeedKmh = 2.0,
                simulationDurationSeconds = 120.0
            )

            val container = sceneContainer()

            container.changeTo {
                ResultScene(
                    result = result,
                    roadGraph = graph,
                    roadLevel = level,
                    recordResult = false
                )
            }

            val currentScene = assertNotNull(container.currentScene)

            assertTrue(
                currentScene is ResultScene,
                "A deadlock result should open ResultScene."
            )

            assertNotNull(
                currentScene.sceneView,
                "ResultScene should have a scene view."
            )
        } finally {
            SoundEffects.stopAll()
            Constants.onlinePlay = previousOnlinePlay
        }
    }
}
