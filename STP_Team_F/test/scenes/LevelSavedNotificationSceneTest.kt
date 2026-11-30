package scenes

import korlibs.korge.scene.sceneContainer
import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.view.Text
import korlibs.korge.view.descendantsOfType
import utils.Constants
import utils.Strings
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LevelSavedNotificationSceneTest : ViewsForTesting() {

    @Test
    fun displaysSavedLevelNotificationTexts() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay

        try {
            /*
             * Keep the connection-loss overlay inactive during this UI test.
             */
            Constants.onlinePlay = false

            val container = sceneContainer()

            container.changeTo {
                LevelSavedNotificationScene()
            }

            val texts = assertNotNull(
                container.currentScene?.sceneView
            )
                .descendantsOfType<Text>()
                .map { text -> text.text }

            assertTrue(
                Strings.savedLevelNotificationRow1 in texts
            )

            assertTrue(
                Strings.savedLevelNotificationRow2 in texts
            )

            assertTrue(
                Strings.savedLevelNotificationRow3 in texts
            )

            assertTrue(
                Strings.backToSavedLevels in texts
            )
        } finally {
            Constants.onlinePlay = previousOnlinePlay
        }
    }
}
