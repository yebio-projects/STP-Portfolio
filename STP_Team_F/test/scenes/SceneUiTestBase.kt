package scenes

import korlibs.korge.scene.SceneContainer
import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.time.delay
import korlibs.korge.ui.UIButton
import korlibs.korge.view.Container
import korlibs.korge.view.Text
import korlibs.korge.view.descendantsOfType
import korlibs.time.milliseconds
import kotlin.test.fail

abstract class SceneUiTestBase : ViewsForTesting() {

    protected fun Container.findButtonWithText(
        text: String
    ): UIButton? {
        for (label in descendantsOfType<Text>()) {
            if (label.text != text) {
                continue
            }

            val button = label.parent
                ?.descendantsOfType<UIButton>()
                ?.firstOrNull()
                ?: label.parent
                    ?.parent
                    ?.descendantsOfType<UIButton>()
                    ?.firstOrNull()

            if (button != null) {
                return button
            }
        }

        return null
    }

    protected fun currentTexts(): List<String> {
        return views.stage
            .descendantsOfType<Text>()
            .map { text -> text.text }
            .filter { text -> text.isNotBlank() }
            .distinct()
    }

    protected suspend fun waitForButton(
        text: String,
        frames: Int = 600
    ): UIButton {
        repeat(frames) {
            views.stage.findButtonWithText(text)?.let {
                return it
            }

            views.stage.delay(16.milliseconds)
        }

        fail(
            "Button '$text' was not found. " +
                "Visible texts: ${currentTexts()}"
        )
    }

    protected suspend fun waitForText(
        text: String,
        frames: Int = 600
    ) {
        repeat(frames) {
            val found = views.stage
                .descendantsOfType<Text>()
                .any { actual -> actual.text == text }

            if (found) {
                return
            }

            views.stage.delay(16.milliseconds)
        }

        fail(
            "Text '$text' was not found. " +
                "Visible texts: ${currentTexts()}"
        )
    }

    protected suspend fun waitForTextToDisappear(
        text: String,
        frames: Int = 600
    ) {
        repeat(frames) {
            val stillVisible = views.stage
                .descendantsOfType<Text>()
                .any { actual -> actual.text == text }

            if (!stillVisible) {
                return
            }

            views.stage.delay(16.milliseconds)
        }

        fail(
            "Text '$text' did not disappear. " +
                "Visible texts: ${currentTexts()}"
        )
    }

    protected suspend fun waitUntil(
        message: String,
        frames: Int = 600,
        condition: () -> Boolean
    ) {
        repeat(frames) {
            if (condition()) {
                return
            }

            views.stage.delay(16.milliseconds)
        }

        fail(message)
    }

    protected suspend inline fun <reified T> waitForScene(
        container: SceneContainer,
        frames: Int = 600,
        noinline condition: (T) -> Boolean = { true }
    ): T {
        repeat(frames) {
            val scene = container.currentScene as? T

            if (scene != null && condition(scene)) {
                return scene
            }

            views.stage.delay(16.milliseconds)
        }

        fail(
            "Scene ${T::class.simpleName} was not reached. " +
                "Current scene: ${container.currentScene}"
        )
    }
}
