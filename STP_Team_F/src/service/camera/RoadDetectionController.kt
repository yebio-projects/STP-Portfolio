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
import model.Graph
import utils.Constants

class RoadDetectionController(
    private val service: CameraRoadDetectionService
) {
    private var elapsed = 0.0
    private var updater: CloseableCancellable? = null

    private var isRunning = false          // NEW: periodic mode
    private var isProcessing = false       // snapshot guard
    private var captureDelaySeconds = 0.0
    private var waitingForCapture = false
    private var captureInFlight = false

    @Volatile
    private var pendingGraph: Graph? = null

    @Volatile
    private var pendingError: Throwable? = null

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    // This function starts the Continuous RoadDetection
    fun start(
        scene: SContainer,
        beforeCapture: () -> Unit = {},
        afterCapture: () -> Unit = {},
        onGraph: (Graph) -> Unit
    ) {
        stop() // ensures single active updater

        isRunning = true
        elapsed = 0.0
        ProjectionInputController.useRoadBuildDetectionInterval()

        updater = scene.addUpdater { dt ->
            if (!isRunning) return@addUpdater

            pendingGraph?.let { graph ->
                pendingGraph = null
                onGraph(graph)
                afterCapture()
                isProcessing = false
                captureInFlight = false
                return@addUpdater
            }

            pendingError?.let { error ->
                pendingError = null
                println("Detection error: ${error.message}")
                afterCapture()
                isProcessing = false
                captureInFlight = false
                return@addUpdater
            }

            if (waitingForCapture) {
                captureDelaySeconds -= dt.seconds
                if (captureDelaySeconds <= 0.0 && !captureInFlight) {
                    waitingForCapture = false
                    captureInFlight = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                service.createGraphFromCameraSnapshot()
                            }
                        }.onSuccess { graph ->
                            pendingGraph = graph
                        }.onFailure { error ->
                            pendingError = error
                        }
                    }
                }
                return@addUpdater
            }

            elapsed += dt.seconds

            if (elapsed < Constants.detectionInterval|| isProcessing) return@addUpdater

            elapsed = 0.0
            isProcessing = true

            scope.launch {
                try {
                    val graph = withContext(Dispatchers.IO) {
                        service.createGraphFromCameraSnapshot()
                    }
                    withContext(Dispatchers.Main) {
                        onGraph(graph)
                    }
                } catch (e: Exception) {
                    if (Constants.DEBUG_SIMULATION) println("Detection error: ${e.message}")
                } finally {
                    isProcessing = false
                }
            }
            beforeCapture()
            captureDelaySeconds = Constants.ROAD_DETECTION_PROJECTED_ROAD_CAPTURE_DELAY_MS / 1000.0
            waitingForCapture = true
        }
    }

    // This function stops the Continuous RoadDetection
    fun stop() {
        isRunning = false
        isProcessing = false
        captureDelaySeconds = 0.0
        waitingForCapture = false
        captureInFlight = false
        pendingGraph = null
        pendingError = null

        updater?.close()
        updater = null

        elapsed = 0.0
        ProjectionInputController.useDefaultDetectionInterval()
        service.close()
        scope.coroutineContext.cancelChildren()
    }
}
