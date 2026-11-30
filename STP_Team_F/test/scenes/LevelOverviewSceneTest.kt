package scenes

import korlibs.korge.scene.sceneContainer
import korlibs.korge.time.delay
import korlibs.time.milliseconds
import model.Graph
import model.Level
import model.Sink
import model.Source
import model.VehicleType
import service.LevelJsonStore
import service.camera.ProjectionInputController
import service.server.ServerConnectionService
import utils.AppLanguage
import utils.Constants
import utils.Strings
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LevelOverviewSceneTest : SceneUiTestBase() {

    private fun createOverviewLevel(id: Int): Level {
        val graph = Graph()

        val source = Source(
            0.0,
            0.0,
            0,
            graph,
            0.0,
            0,
            mutableListOf<VehicleType>()
        )

        val sink = Sink(
            1.0,
            0.0,
            0,
            "red",
            0,
            graph
        )

        return Level(
            id,
            "Overview Level $id",
            listOf(sink),
            source
        )
    }

    private fun createOverviewLevels(
        amount: Int
    ): List<Level> {
        return List(amount) { id ->
            createOverviewLevel(id)
        }
    }

    private fun prepareSceneGlobals() {
        Constants.onlinePlay = false
        ServerConnectionService.client = null
        ServerConnectionService.clearConnectionLoss()
    }

    private fun cleanupSceneGlobals() {
        ServerConnectionService.client = null
        ServerConnectionService.clearConnectionLoss()
    }

    @Test
    fun displaysFirstPageAndNavigationControls() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousLanguage = Strings.currentLanguage

        try {
            prepareSceneGlobals()
            Strings.currentLanguage = AppLanguage.GERMAN

            val levels = createOverviewLevels(6)
            val container = sceneContainer()

            container.changeTo {
                LevelOverviewScene(
                    levelList = levels,
                    isLevelView = true
                )
            }

            waitForScene<LevelOverviewScene>(container) {
                it.isLevelView
            }

            waitForText(Strings.levelLabel(0))
            waitForText(Strings.levelLabel(1))
            waitForText(Strings.levelLabel(2))
            waitForText(Strings.levelLabel(3))

            waitForButton(Strings.previousPage)
            waitForButton(Strings.nextPage)
            waitForButton(Strings.savedLevels)

            val texts = currentTexts()

            assertTrue(Strings.levelLabel(0) in texts)
            assertTrue(Strings.levelLabel(1) in texts)
            assertTrue(Strings.levelLabel(2) in texts)
            assertTrue(Strings.levelLabel(3) in texts)

            assertFalse(
                Strings.levelLabel(4) in texts,
                "The fifth level must not be visible on page one."
            )

            assertTrue(
                Strings.levelDescription(
                    0,
                    levels[0].getDescription()
                ) in texts
            )

            assertTrue(Strings.previousPage in texts)
            assertTrue(Strings.nextPage in texts)
            assertTrue(Strings.savedLevels in texts)
        } finally {
            cleanupSceneGlobals()
            Constants.onlinePlay = previousOnlinePlay
            Strings.currentLanguage = previousLanguage
        }
    }

    @Test
    fun nextAndPreviousPageChangeDisplayedLevels() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay

        try {
            prepareSceneGlobals()

            val levels = createOverviewLevels(6)
            val container = sceneContainer()

            container.changeTo {
                LevelOverviewScene(
                    levelList = levels,
                    isLevelView = true
                )
            }

            waitForScene<LevelOverviewScene>(container)

            waitForText(Strings.levelLabel(0))

            assertFalse(
                Strings.levelLabel(4) in currentTexts()
            )

            waitForButton(
                Strings.nextPage
            ).simulateClick()

            waitForText(Strings.levelLabel(4))
            waitForText(Strings.levelLabel(5))

            assertFalse(
                Strings.levelLabel(0) in currentTexts()
            )

            waitForButton(
                Strings.previousPage
            ).simulateClick()

            waitForText(Strings.levelLabel(0))

            assertFalse(
                Strings.levelLabel(4) in currentTexts()
            )
        } finally {
            cleanupSceneGlobals()
            Constants.onlinePlay = previousOnlinePlay
        }
    }

    @Test
    fun pageButtonsRespectFirstAndLastPageBoundaries() =
        viewsTest {
            val previousOnlinePlay = Constants.onlinePlay

            try {
                prepareSceneGlobals()

                val levels = createOverviewLevels(6)
                val container = sceneContainer()

                container.changeTo {
                    LevelOverviewScene(
                        levelList = levels,
                        isLevelView = true
                    )
                }

                waitForScene<LevelOverviewScene>(container)
                waitForText(Strings.levelLabel(0))

                /*
                 * On page zero the previous-page action must do nothing.
                 */
                waitForButton(
                    Strings.previousPage
                ).simulateClick()

                views.stage.delay(32.milliseconds)

                assertTrue(
                    Strings.levelLabel(0) in currentTexts()
                )

                assertFalse(
                    Strings.levelLabel(4) in currentTexts()
                )

                /*
                 * Move to the final page.
                 */
                waitForButton(
                    Strings.nextPage
                ).simulateClick()

                waitForText(Strings.levelLabel(4))

                /*
                 * On the final page another next click must do nothing.
                 */
                waitForButton(
                    Strings.nextPage
                ).simulateClick()

                views.stage.delay(32.milliseconds)

                assertTrue(
                    Strings.levelLabel(4) in currentTexts()
                )

                assertTrue(
                    Strings.levelLabel(5) in currentTexts()
                )

                assertFalse(
                    Strings.levelLabel(0) in currentTexts()
                )
            } finally {
                cleanupSceneGlobals()
                Constants.onlinePlay = previousOnlinePlay
            }
        }

    @Test
    fun emptyLevelListStillDisplaysNavigationControls() =
        viewsTest {
            val previousOnlinePlay = Constants.onlinePlay

            try {
                prepareSceneGlobals()

                val container = sceneContainer()

                container.changeTo {
                    LevelOverviewScene(
                        levelList = emptyList(),
                        isLevelView = true
                    )
                }

                val scene =
                    waitForScene<LevelOverviewScene>(container)

                waitForButton(Strings.previousPage)
                waitForButton(Strings.nextPage)
                waitForButton(Strings.savedLevels)

                assertTrue(scene.levelList.isEmpty())

                assertFalse(
                    Strings.levelLabel(0) in currentTexts()
                )
            } finally {
                cleanupSceneGlobals()
                Constants.onlinePlay = previousOnlinePlay
            }
        }

    @Test
    fun savedLevelViewDisplaysSavedDateAndBackButton() =
        viewsTest {
            val previousOnlinePlay = Constants.onlinePlay
            val saveFile = File(
                "build/tmp/level-overview-saved-view.json"
            )

            saveFile.parentFile?.mkdirs()
            saveFile.delete()

            try {
                prepareSceneGlobals()

                val store = LevelJsonStore(saveFile.path)
                val level = createOverviewLevel(3)

                store.saveLevel(level)

                val savedLevel = store
                    .loadLevels()
                    .single()

                val container = sceneContainer()

                container.changeTo {
                    LevelOverviewScene(
                        levelList = listOf(savedLevel),
                        isLevelView = false
                    )
                }

                val scene =
                    waitForScene<LevelOverviewScene>(container) {
                        !it.isLevelView
                    }

                waitForText(
                    Strings.levelLabel(savedLevel.getId())
                )

                waitForText(
                    Strings.formatSavedAt(
                        savedLevel.getSavedAt()
                    )
                )

                waitForButton(Strings.backToOverview)

                assertFalse(scene.isLevelView)

                assertTrue(
                    Strings.backToOverview in currentTexts()
                )

                assertFalse(
                    Strings.savedLevels in currentTexts()
                )
            } finally {
                cleanupSceneGlobals()
                Constants.onlinePlay = previousOnlinePlay
                saveFile.delete()
            }
        }

    @Test
    fun savedLevelsButtonOpensSavedLevelOverview() =
        viewsTest {
            val previousOnlinePlay = Constants.onlinePlay
            val previousSavedLevels = Constants.savedLevels

            val saveFile = File(
                "build/tmp/level-overview-switch-saved.json"
            )

            saveFile.parentFile?.mkdirs()
            saveFile.delete()

            try {
                prepareSceneGlobals()

                val savedStore = LevelJsonStore(saveFile.path)
                val savedLevel = createOverviewLevel(7)

                savedStore.saveLevel(savedLevel)
                Constants.savedLevels = savedStore

                val container = sceneContainer()

                container.changeTo {
                    LevelOverviewScene(
                        levelList = createOverviewLevels(2),
                        isLevelView = true
                    )
                }

                waitForScene<LevelOverviewScene>(container) {
                    it.isLevelView
                }

                waitForButton(
                    Strings.savedLevels
                ).simulateClick()

                val savedOverview =
                    waitForScene<LevelOverviewScene>(container) {
                        !it.isLevelView
                    }

                assertFalse(savedOverview.isLevelView)
                assertEquals(1, savedOverview.levelList.size)
                assertEquals(
                    7,
                    savedOverview.levelList.single().getId()
                )

                waitForText(Strings.levelLabel(7))
                waitForButton(Strings.backToOverview)
            } finally {
                cleanupSceneGlobals()
                Constants.savedLevels = previousSavedLevels
                Constants.onlinePlay = previousOnlinePlay
                saveFile.delete()
            }
        }

    @Test
    fun backToOverviewButtonReturnsToPlayableLevels() =
        viewsTest {
            val previousOnlinePlay = Constants.onlinePlay

            try {
                prepareSceneGlobals()

                val container = sceneContainer()

                container.changeTo {
                    LevelOverviewScene(
                        levelList = listOf(
                            createOverviewLevel(10)
                        ),
                        isLevelView = false
                    )
                }

                waitForScene<LevelOverviewScene>(container) {
                    !it.isLevelView
                }

                waitForButton(
                    Strings.backToOverview
                ).simulateClick()

                val playableOverview =
                    waitForScene<LevelOverviewScene>(container) {
                        it.isLevelView
                    }

                assertTrue(playableOverview.isLevelView)
                assertTrue(
                    playableOverview.levelList.isNotEmpty()
                )
            } finally {
                cleanupSceneGlobals()
                Constants.onlinePlay = previousOnlinePlay
            }
        }

    @Test
    fun selectingMissingPlayableLevelKeepsOverviewOpen() =
        viewsTest {
            val previousOnlinePlay = Constants.onlinePlay

            try {
                prepareSceneGlobals()

                /*
                 * ID 999 is not part of the bundled playable levels.
                 */
                val missingLevel =
                    createOverviewLevel(999)

                val container = sceneContainer()

                container.changeTo {
                    LevelOverviewScene(
                        levelList = listOf(missingLevel),
                        isLevelView = true
                    )
                }

                val originalScene =
                    waitForScene<LevelOverviewScene>(container)

                waitForButton(
                    Strings.levelLabel(999)
                ).simulateClick()

                views.stage.delay(100.milliseconds)

                assertSame(
                    originalScene,
                    container.currentScene,
                    "A missing stored level must not leave the overview."
                )
            } finally {
                cleanupSceneGlobals()
                Constants.onlinePlay = previousOnlinePlay
            }
        }
}
