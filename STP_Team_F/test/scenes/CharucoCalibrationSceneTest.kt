package scenes

import korlibs.korge.scene.sceneContainer
import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.view.Text
import korlibs.korge.view.descendantsOfType
import kotlinx.coroutines.delay
import utils.AppLanguage
import utils.Constants
import utils.Strings
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

class CharucoCalibrationSceneTest : ViewsForTesting() {

    /**
     * Waits until sceneMain() has created the expected text elements.
     */
    private suspend fun waitForTexts(
        vararg expectedTexts: String
    ): List<String> {
        repeat(100) {
            val texts = currentTexts()

            if (expectedTexts.all { expected ->
                    expected in texts
                }
            ) {
                return texts
            }

            delay(10)
        }

        val texts = currentTexts()

        fail(
            "Expected texts were not rendered: " +
                expectedTexts.joinToString() +
                ". Actual texts: $texts"
        )
    }

    /**
     * Returns all currently rendered non-empty texts.
     */
    private fun currentTexts(): List<String> {
        return views.stage
            .descendantsOfType<Text>()
            .map { text -> text.text }
            .filter { text -> text.isNotBlank() }
    }

    @Test
    fun displaysCalibrationControlsForSettingsExit() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousLanguage = Strings.currentLanguage

        try {
            Constants.onlinePlay = false
            Strings.currentLanguage = AppLanguage.GERMAN

            val container = sceneContainer()

            container.changeTo {
                CharucoCalibrationScene(
                    exitTarget = CalibrationExitTarget.SETTINGS
                )
            }

            val texts = waitForTexts(
                Strings.runCharucoCalibration,
                Strings.charucoCalibrationBack
            )

            assertTrue(
                Strings.runCharucoCalibration in texts,
                "Run-calibration button should be displayed."
            )

            assertTrue(
                Strings.charucoCalibrationBack in texts,
                "Back button should be displayed for settings exit."
            )

            assertFalse(
                Strings.charucoCalibrationContinue in texts,
                "Continue button should not be displayed for settings exit."
            )
        } finally {
            Constants.onlinePlay = previousOnlinePlay
            Strings.currentLanguage = previousLanguage
        }
    }

    @Test
    fun displaysContinueButtonForServerConnectionExit() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousLanguage = Strings.currentLanguage

        try {
            Constants.onlinePlay = false
            Strings.currentLanguage = AppLanguage.GERMAN

            val container = sceneContainer()

            container.changeTo {
                CharucoCalibrationScene(
                    exitTarget = CalibrationExitTarget.SERVER_CONNECT
                )
            }

            val texts = waitForTexts(
                Strings.runCharucoCalibration,
                Strings.charucoCalibrationContinue
            )

            assertTrue(
                Strings.runCharucoCalibration in texts,
                "Run-calibration button should be displayed."
            )

            assertTrue(
                Strings.charucoCalibrationContinue in texts,
                "Continue button should be displayed for server-connect exit."
            )

            assertFalse(
                Strings.charucoCalibrationBack in texts,
                "Back button should not be displayed for server-connect exit."
            )
        } finally {
            Constants.onlinePlay = previousOnlinePlay
            Strings.currentLanguage = previousLanguage
        }
    }
}
