package service.camera

import korlibs.io.lang.CloseableCancellable
import korlibs.korge.view.SContainer
import korlibs.korge.view.addUpdater
import korlibs.time.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import service.ProjectionInputPosition
import service.ProjectionTouchDetectionService
import utils.Constants
import utils.ProjectionInputMode
import kotlin.math.hypot

object ProjectionInputController {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val cameraService = SharedCameraService.cameraRoadDetectionService
    private val recentTouchPositions = ArrayDeque<ProjectionInputPosition>()

    private var updater: CloseableCancellable? = null
    private var elapsedSinceDetection = 0.0
    private var isProcessing = false
    private var heldButtonId: Int? = null
    private var holdSeconds = 0.0
    private var cooldownSeconds = 0.0
    private var latestInputPosition: ProjectionInputPosition? = null
    private var latestInputAgeSeconds = Double.POSITIVE_INFINITY
    private var detectionIntervalSeconds = Constants.PROJECTION_CONTROL_DETECTION_INTERVAL_SECONDS
    private var usesRoadBuildDetectionInterval = false

    fun start(scene: SContainer) {
        updater?.close()
        useDefaultDetectionInterval()
        elapsedSinceDetection = 0.0
        heldButtonId = null
        holdSeconds = 0.0
        latestInputPosition = null
        latestInputAgeSeconds = Double.POSITIVE_INFINITY
        recentTouchPositions.clear()
        if (Constants.PROJECTION_INPUT_MODE == ProjectionInputMode.FINGER_TOUCH) {
            ProjectionTouchDetectionService.startRun()
        }

        updater = scene.addUpdater { dt ->
            val deltaSeconds = dt.seconds
            cooldownSeconds = (cooldownSeconds - deltaSeconds).coerceAtLeast(0.0)
            latestInputAgeSeconds += deltaSeconds
            elapsedSinceDetection += deltaSeconds

            if (elapsedSinceDetection >= detectionIntervalSeconds && !isProcessing) {
                elapsedSinceDetection = 0.0
                requestInputPosition()
            }

            updateHeldButton(deltaSeconds)
        }
    }

    fun stop() {
        updater?.close()
        updater = null
        isProcessing = false
        recentTouchPositions.clear()
        scope.coroutineContext.cancelChildren()
    }

    fun useRoadBuildDetectionInterval() {
        detectionIntervalSeconds = Constants.PROJECTION_CONTROL_ROAD_BUILD_DETECTION_INTERVAL_SECONDS
        usesRoadBuildDetectionInterval = true
    }

    fun useDefaultDetectionInterval() {
        detectionIntervalSeconds = Constants.PROJECTION_CONTROL_DETECTION_INTERVAL_SECONDS
        usesRoadBuildDetectionInterval = false
    }

    private fun requestInputPosition() {
        isProcessing = true
        scope.launch {
            val position = runCatching {
                withContext(Dispatchers.IO) {
                    val cameraFrame = cameraService.captureCameraFrame()
                    try {
                        detectInputPosition(cameraFrame)
                    } finally {
                        cameraFrame.release()
                    }
                }
            }.getOrNull()

            latestInputPosition = position
            latestInputAgeSeconds = 0.0
            isProcessing = false
        }
    }

    private fun detectInputPosition(cameraFrame: org.bytedeco.opencv.opencv_core.Mat): ProjectionInputPosition? {
        return when (Constants.PROJECTION_INPUT_MODE) {
            ProjectionInputMode.ARUCO -> ProjectionMarkerDetectionService.detectInputPosition(cameraFrame)
            ProjectionInputMode.FINGER_TOUCH -> stabilizeTouchPosition(
                ProjectionTouchDetectionService.detectInputPosition(cameraFrame)
            )
        }
    }

    private fun stabilizeTouchPosition(rawPosition: ProjectionInputPosition?): ProjectionInputPosition? {
        if (rawPosition == null) {
            recentTouchPositions.clear()
            return null
        }

        recentTouchPositions.lastOrNull()?.let { previous ->
            val jump = hypot(rawPosition.x - previous.x, rawPosition.y - previous.y)
            if (jump > Constants.PROJECTION_TOUCH_MAX_FRAME_JUMP_PX) {
                recentTouchPositions.clear()
                return null
            }
        }

        recentTouchPositions.addLast(rawPosition)
        while (recentTouchPositions.size > Constants.PROJECTION_TOUCH_SMOOTHING_FRAMES.coerceAtLeast(1)) {
            recentTouchPositions.removeFirst()
        }

        val count = recentTouchPositions.size.toDouble()
        return ProjectionInputPosition(
            x = recentTouchPositions.sumOf { it.x } / count,
            y = recentTouchPositions.sumOf { it.y } / count,
            confidence = recentTouchPositions.sumOf { it.confidence } / count
        )
    }

    private fun updateHeldButton(deltaSeconds: Double) {
        if (cooldownSeconds > 0.0 || latestInputAgeSeconds > activeInputStaleSeconds()) {
            resetHold()
            return
        }

        val position = latestInputPosition ?: run {
            resetHold()
            return
        }

        val button = ProjectionButtonRegistry.buttonAt(position.x, position.y) ?: run {
            resetHold()
            return
        }

        if (heldButtonId != button.id) {
            heldButtonId = button.id
            holdSeconds = 0.0
            return
        }

        holdSeconds += deltaSeconds
        if (holdSeconds >= Constants.PROJECTION_CONTROL_HOLD_SECONDS) {
            cooldownSeconds = Constants.PROJECTION_CONTROL_AFTER_PRESS_COOLDOWN_SECONDS
            resetHold()
            button.action()
        }
    }

    private fun resetHold() {
        heldButtonId = null
        holdSeconds = 0.0
    }

    private fun activeInputStaleSeconds(): Double {
        return if (usesRoadBuildDetectionInterval) {
            Constants.PROJECTION_CONTROL_ROAD_BUILD_DETECTION_INTERVAL_SECONDS +
                Constants.PROJECTION_CONTROL_HOLD_SECONDS
        } else {
            Constants.PROJECTION_CONTROL_MARKER_STALE_SECONDS
        }
    }
}
