package service.camera

import model.Graph
import org.bytedeco.opencv.global.opencv_videoio
import org.bytedeco.opencv.opencv_core.Mat
import org.bytedeco.opencv.opencv_videoio.VideoCapture
import utils.Constants
import utils.PerformanceLog
import java.util.Locale

class CameraRoadDetectionService(
    private val detector: RoadDetection = RoadDetection(),
    private val cameraIndex: Int = Constants.ROAD_DETECTION_CAMERA_INDEX
) {
    private var capture: VideoCapture? = null

    fun createGraphFromCameraSnapshot(): Graph {
        val totalStart = System.nanoTime()
        debugLog { "[CameraDetection] start cameraIndex=$cameraIndex" }

        val frame = captureFrame()
        try {
            debugLog {
                "[CameraDetection] snapshot ready size=${frame.cols()}x${frame.rows()} channels=${frame.channels()}"
            }

            val graphStart = System.nanoTime()
            val graph = detector.createRoadDetectionLevelFromMat(frame)
            debugLog {
                "[CameraDetection] graph detection took ${formatDurationSince(graphStart)} " +
                    "points=${graph.getPoints().size} edges=${graph.getEdges().size}"
            }
            debugLog { "[CameraDetection] total took ${formatDurationSince(totalStart)}" }
            return graph
        } finally {
            frame.release()
        }
    }

    fun createCalibrationFromCameraSnapshot(): CharucoCalibrationResult {
        val totalStart = System.nanoTime()
        debugLog { "[CameraDetection] start ChArUco calibration cameraIndex=$cameraIndex" }

        val frame = captureFrame()
        try {
            val result = CharucoCalibrationService.calibrateFromCameraImage(frame)
            debugLog {
                "[CameraDetection] ChArUco calibration success=${result.success} " +
                    "corners=${result.detectedCorners} used=${result.usedCorners} missing=${result.missingCornerIds} " +
                    "inliers=${result.inlierCorners} inlierRatio=${String.format(Locale.US, "%.2f", result.inlierRatio)} " +
                    "quadrants=${result.coveredQuadrants} quality=${result.qualityMessage} " +
                    "took ${formatDurationSince(totalStart)}"
            }
            return result
        } finally {
            frame.release()
        }
    }

    fun captureCameraFrame(): Mat = captureFrame()

    @Synchronized
    private fun captureFrame(): Mat {
        val capture = openCapture()

        val readStart = System.nanoTime()
        repeat(3) { attempt ->
            val frame = Mat()
            try {
                val frameRead = capture.read(frame)
                /*debugLog {
                    "[CameraDetection] frame read attempt=${attempt + 1} read=$frameRead empty=${frame.empty()} " +
                        "size=${frame.cols()}x${frame.rows()} took ${formatDurationSince(readStart)}"
                }

                 */
                if (frameRead && !frame.empty()) {
                    val cloneStart = System.nanoTime()
                    val clonedFrame = frame.clone()
                    debugLog { "[CameraDetection] frame clone took ${formatDurationSince(cloneStart)}" }
                    return clonedFrame
                }
            } finally {
                frame.release()
            }
        }

        throw IllegalStateException("Camera returned an empty frame after multiple attempts")
    }

    private fun openCapture(): VideoCapture {
        val existingCapture = capture
        if (existingCapture != null && existingCapture.isOpened) {
            debugLog { "[CameraDetection] reusing open VideoCapture($cameraIndex)" }
            return existingCapture
        }

        val cameraIndices = cameraIndicesToTry()

        for (candidateIndex in cameraIndices) {
            for (backend in preferredBackends()) {
                val openStart = System.nanoTime()
                val newCapture = VideoCapture()
                val opened = newCapture.open(candidateIndex, backend)
                debugLog {
                    "[CameraDetection] VideoCapture($candidateIndex, backend=$backend) opened=$opened " +
                        "isOpened=${newCapture.isOpened} in ${formatDurationSince(openStart)}"
                }

                if (!opened || !newCapture.isOpened) {
                    newCapture.release()
                    continue
                }

                capture = newCapture
                configureCapture(newCapture)
                warmUpCapture(newCapture)
                debugLog { "[CameraDetection] using cameraIndex=$candidateIndex backend=$backend" }
                return newCapture
            }
        }

        throw IllegalStateException(
            "Could not open any camera. Tried indices ${cameraIndices.joinToString(", ")}."
        )
    }

    private fun configureCapture(capture: VideoCapture) {
        val configureStart = System.nanoTime()
        capture.set(opencv_videoio.CAP_PROP_FRAME_WIDTH, Constants.ROAD_DETECTION_CAMERA_WIDTH)
        capture.set(opencv_videoio.CAP_PROP_FRAME_HEIGHT, Constants.ROAD_DETECTION_CAMERA_HEIGHT)
        debugLog {
            "[CameraDetection] requested camera size " +
                "${Constants.ROAD_DETECTION_CAMERA_WIDTH.toInt()}x${Constants.ROAD_DETECTION_CAMERA_HEIGHT.toInt()} " +
                "actual=${capture.get(opencv_videoio.CAP_PROP_FRAME_WIDTH).toInt()}x${capture.get(opencv_videoio.CAP_PROP_FRAME_HEIGHT).toInt()} " +
                "configure took ${formatDurationSince(configureStart)}"
        }
    }

    private fun warmUpCapture(capture: VideoCapture) {
        val warmupFrame = Mat()
        try {
            val warmupStart = System.nanoTime()
            var successfulWarmupReads = 0
            repeat(Constants.ROAD_DETECTION_CAMERA_WARMUP_FRAMES) {
                if (capture.read(warmupFrame) && !warmupFrame.empty()) {
                    successfulWarmupReads++
                }
            }
            debugLog {
                "[CameraDetection] warmup frames requested=${Constants.ROAD_DETECTION_CAMERA_WARMUP_FRAMES} " +
                    "successful=$successfulWarmupReads took ${formatDurationSince(warmupStart)}"
            }
        } finally {
            warmupFrame.release()
        }
    }

    private fun preferredBackends(): List<Int> {
        val isMacos = System.getProperty("os.name")
            ?.contains("Mac", ignoreCase = true) == true

        return if (isMacos) listOf(
            opencv_videoio.CAP_AVFOUNDATION,
            opencv_videoio.CAP_ANY
        ) else listOf(opencv_videoio.CAP_ANY)
    }

    private fun cameraIndicesToTry(): List<Int> {
        val maxProbeIndex = 3
        val preferred = cameraIndex.coerceAtLeast(0)
        val indices = mutableListOf(preferred)
        for (candidate in 0..maxProbeIndex) {
            if (candidate != preferred) indices.add(candidate)
        }
        return indices
    }

    @Synchronized
    private fun closeLocked(startNanos: Long) {
        val activeCapture = capture ?: return
        try {
            activeCapture.release()
            capture = null
            debugLog { "[CameraDetection] camera release took ${formatDurationSince(startNanos)}" }
        } finally {
            PerformanceLog.logIfSlow("CameraRoadDetectionService.close", startNanos)
        }
    }

    fun close() {
        closeLocked(System.nanoTime())
    }

    private fun debugLog(message: () -> String) {
        if (Constants.DEBUG_SIMULATION) {
            println(message())
        }
    }

    private fun formatDurationSince(startNanos: Long): String {
        val millis = (System.nanoTime() - startNanos) / 1_000_000.0
        return String.format(Locale.US, "%.1f ms", millis)
    }
}
