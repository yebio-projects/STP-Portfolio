package utils

import korlibs.korge.ui.UIButton
import korlibs.korge.ui.clicked
import service.SoundEffects
import service.camera.ProjectionButtonRegistry

private const val BUTTON_CLICK_COOLDOWN_MS = 120L

fun UIButton.clickedByMouseOrProjection(action: () -> Any?): UIButton {
    return clickedByMouseOrProjection(action, playSound = true)
}

fun UIButton.clickedByMouseOrProjection(
    action: () -> Any?,
    playSound: Boolean
): UIButton {
    var lastClickAtMillis = 0L
    val wrappedAction = clickAction@{
        val now = System.currentTimeMillis()
        if (now - lastClickAtMillis >= BUTTON_CLICK_COOLDOWN_MS) {
            lastClickAtMillis = now
        } else {
            return@clickAction
        }
        if (playSound) SoundEffects.playClick()
        action()
    }

    ProjectionButtonRegistry.register(this, wrappedAction)
    clicked { wrappedAction() }
    return this
}
