package service

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.bytedeco.opencv.global.opencv_core.CV_8UC3
import org.bytedeco.opencv.global.opencv_imgcodecs.imwrite
import org.bytedeco.opencv.global.opencv_imgproc.FONT_HERSHEY_SIMPLEX
import org.bytedeco.opencv.global.opencv_imgproc.INTER_LINEAR
import org.bytedeco.opencv.global.opencv_imgproc.LINE_AA
import org.bytedeco.opencv.global.opencv_imgproc.circle
import org.bytedeco.opencv.global.opencv_imgproc.line
import org.bytedeco.opencv.global.opencv_imgproc.putText
import org.bytedeco.opencv.global.opencv_imgproc.resize
import org.bytedeco.opencv.global.opencv_imgproc.warpAffine
import org.bytedeco.opencv.opencv_core.Mat
import org.bytedeco.opencv.opencv_core.Point
import org.bytedeco.opencv.opencv_core.Point2f
import org.bytedeco.opencv.opencv_core.Rect
import org.bytedeco.opencv.opencv_core.Scalar
import org.bytedeco.opencv.opencv_core.Size
import org.bytedeco.opencv.global.opencv_imgproc.getRotationMatrix2D
import service.camera.CharucoCalibrationService
import utils.Constants
import utils.UI
import java.nio.FloatBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Comparator
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class HandLandmark(
    val index: Int,
    val imageX: Double,
    val imageY: Double
)

data class ProjectionTouchDetectionResult(
    val inputPosition: ProjectionInputPosition?,
    val landmarks: List<HandLandmark>,
    val indexTip: HandLandmark?,
    val gestureValid: Boolean,
    val confidence: Double,
    val processingMillis: Double,
    val reason: String
)

private data class PreprocessedImage(
    val data: FloatArray,
    val resizedWidth: Int,
    val resizedHeight: Int,
    val padX: Int,
    val padY: Int,
    val inputWidth: Int,
    val inputHeight: Int
)

private data class PalmCandidate(
    val score: Double,
    val size: Double,
    val rotationRadians: Double,
    val centerX: Double,
    val centerY: Double
)

private data class HandRect(
    val centerX: Double,
    val centerY: Double,
    val width: Double,
    val height: Double,
    val angleDegrees: Double,
    val palmScore: Double
)

private data class HandCrop(
    val image: Mat,
    val cropX: Int,
    val cropY: Int,
    val paddedCenterX: Double,
    val paddedCenterY: Double,
    val padX: Double,
    val padY: Double,
    val angleDegrees: Double,
    val palmScore: Double
)

object ProjectionTouchDetectionService {
    private const val MODEL_NAME = "PINTO hand detection and tracking ONNX"
    private const val PALM_INPUT_SIZE = 192
    private const val LANDMARK_INPUT_SIZE = 224
    private const val INDEX_TIP = 8

    private val diagnosticsDir: Path = Paths.get(System.getProperty("user.dir"), "resources/finger-diagnostics")
    private val handConnections = listOf(
        0 to 1, 1 to 2, 2 to 3, 3 to 4,
        0 to 5, 5 to 6, 6 to 7, 7 to 8,
        5 to 9, 9 to 10, 10 to 11, 11 to 12,
        9 to 13, 13 to 14, 14 to 15, 15 to 16,
        13 to 17, 17 to 18, 18 to 19, 19 to 20,
        0 to 17
    )

    private var savedDebugFrames = 0
    private var maxDebugFrames = Constants.PROJECTION_TOUCH_DEBUG_MAX_FRAMES
    private var runPrepared = false

    private val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private val sessionOptions: OrtSession.SessionOptions by lazy {
        OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(1)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            setCPUArenaAllocator(false)
            setMemoryPatternOptimization(false)
        }
    }
    private val palmSession: OrtSession by lazy {
        createModelSession("palm", Constants.PROJECTION_TOUCH_PALM_MODEL_PATH)
    }
    private val landmarkSession: OrtSession by lazy {
        createModelSession("landmark", Constants.PROJECTION_TOUCH_LANDMARK_MODEL_PATH)
    }

    private fun createModelSession(label: String, path: String): OrtSession {
        return runCatching {
            environment.createSession(loadModelBytes(path), sessionOptions)
        }.onSuccess {
            debugLog("Loaded $label ONNX model session from $path")
        }.onFailure { error ->
            debugLog("Failed to load $label ONNX model session from $path: ${error.message ?: error::class.simpleName}")
        }.getOrThrow()
    }

    private fun loadModelBytes(path: String): ByteArray {
        val resourcePath = path.removePrefix("resources/")
        val classLoader = ProjectionTouchDetectionService::class.java.classLoader

        classLoader.getResourceAsStream(resourcePath)?.use { stream ->
            val bytes = stream.readBytes()
            debugLog("Found bundled touch detection model: $resourcePath (${bytes.size} bytes)")
            return bytes
        }

        val filePath = Paths.get(path)
        if (Files.isRegularFile(filePath)) {
            val bytes = Files.readAllBytes(filePath)
            debugLog("Found touch detection model on filesystem: ${filePath.toAbsolutePath()} (${bytes.size} bytes)")
            return bytes
        }

        debugLog("Missing touch detection model. Tried classpath '$resourcePath' and file '${filePath.toAbsolutePath()}'")
        error("Missing bundled touch detection model: $resourcePath")
    }

    private fun debugLog(message: String) {
        if (Constants.PROJECTION_TOUCH_DEBUG_ENABLED) {
            println("[ProjectionTouchDetection] $message")
        }
    }

    fun startRun() {
        prepareDiagnosticsRun(Constants.PROJECTION_TOUCH_DEBUG_MAX_FRAMES)
    }

    fun startPrototypeRun() {
        prepareDiagnosticsRun(Constants.PROJECTION_TOUCH_PROTOTYPE_MAX_FRAMES)
    }

    fun detectInputPosition(cameraImage: Mat): ProjectionInputPosition? {
        val result = detect(cameraImage)
        writeDiagnostics(cameraImage, result)
        return result.inputPosition
    }

    fun detect(cameraImage: Mat): ProjectionTouchDetectionResult {
        val start = System.nanoTime()

        if (cameraImage.empty()) {
            return result(
                start = start,
                reason = "Camera image is empty."
            )
        }

        return runCatching {
            detectInternal(cameraImage, start)
        }.getOrElse { error ->
            result(
                start = start,
                reason = "Finger-touch detection failed: ${error.message ?: error::class.simpleName}"
            )
        }
    }

    private fun detectInternal(cameraImage: Mat, start: Long): ProjectionTouchDetectionResult {
        val palms = detectPalms(cameraImage)
        if (palms.isEmpty()) {
            return result(start, reason = "No palm passed confidence threshold.")
        }

        val frameWidth = cameraImage.cols()
        val frameHeight = cameraImage.rows()
        val handRects = palms.map { palm -> palm.toHandRect(frameWidth, frameHeight) }
        val crops = handRects.map { rect -> createRotatedHandCrop(cameraImage, rect) }
        val candidates = try {
            crops.mapNotNull { crop ->
                detectLandmarks(crop)
            }
        } finally {
            crops.forEach { it.image.release() }
        }
        if (candidates.isEmpty()) {
            return result(start, reason = "No hand landmarks passed confidence threshold.")
        }

        val best = candidates.maxBy { it.confidence }
        val gestureValid = isIndexFingerGesture(best.landmarks)
        val indexTip = best.landmarks.getOrNull(INDEX_TIP)
        val inputPosition = indexTip?.let { tip ->
            runCatching {
                val screenPoint = CharucoCalibrationService.transformCameraPointToScreen(tip.imageX, tip.imageY)
                if (!isWithinTouchScreenBounds(screenPoint.first, screenPoint.second)) {
                    error("Finger tip is outside the calibrated projection surface.")
                }
                ProjectionInputPosition(
                    x = screenPoint.first,
                    y = screenPoint.second,
                    confidence = best.confidence
                )
            }.getOrNull()
        }

        val reason = when {
            indexTip == null -> "Hand detected, but index-finger tip landmark is unavailable."
            inputPosition == null -> "Index-finger tip detected, but ChArUco screen transform is unavailable or outside calibration."
            gestureValid -> "Finger touch candidate detected with valid index-finger gesture."
            else -> "Finger touch candidate detected from index-finger tip; gesture validity ignored."
        }

        return ProjectionTouchDetectionResult(
            inputPosition = inputPosition,
            landmarks = best.landmarks,
            indexTip = indexTip,
            gestureValid = gestureValid,
            confidence = best.confidence,
            processingMillis = elapsedMillisSince(start),
            reason = reason
        )
    }

    private data class LandmarkCandidate(
        val landmarks: List<HandLandmark>,
        val confidence: Double
    )

    private fun detectPalms(image: Mat): List<PalmCandidate> {
        val preprocessed = preprocessImage(image, PALM_INPUT_SIZE, PALM_INPUT_SIZE)
        val inputName = palmSession.inputNames.first()
        val tensor = OnnxTensor.createTensor(
            environment,
            FloatBuffer.wrap(preprocessed.data),
            longArrayOf(1, 3, PALM_INPUT_SIZE.toLong(), PALM_INPUT_SIZE.toLong())
        )

        tensor.use { input ->
            palmSession.run(mapOf(inputName to input)).use { output ->
                val boxes = flattenFloats(output[0].value)
                return parsePalmBoxes(boxes, image.cols(), image.rows())
            }
        }
    }

    private fun parsePalmBoxes(boxes: FloatArray, imageWidth: Int, imageHeight: Int): List<PalmCandidate> {
        val squareStandardSize = max(imageWidth, imageHeight).toDouble()
        val squarePaddingHalfSize = abs(imageHeight - imageWidth) / 2.0
        val results = mutableListOf<PalmCandidate>()

        for (offset in boxes.indices step 8) {
            if (offset + 7 >= boxes.size) break

            val score = boxes[offset].toDouble()
            val boxSize = boxes[offset + 3].toDouble()
            if (score <= Constants.PROJECTION_TOUCH_MIN_CONFIDENCE || boxSize <= 0.0) continue

            val boxX = boxes[offset + 1].toDouble()
            val boxY = boxes[offset + 2].toDouble()
            val kp0X = boxes[offset + 4].toDouble()
            val kp0Y = boxes[offset + 5].toDouble()
            val kp2X = boxes[offset + 6].toDouble()
            val kp2Y = boxes[offset + 7].toDouble()

            val kp02X = kp2X - kp0X
            val kp02Y = kp2Y - kp0Y
            val size = 2.9 * boxSize
            val rotation = normalizeRadians(0.5 * PI - atan2(-kp02Y, kp02X))
            val centerX = boxX + 0.5 * boxSize * sin(rotation)
            val centerY = (boxY - 0.5 * boxSize * cos(rotation)) * squareStandardSize
            val normalizedCenterY = (centerY - squarePaddingHalfSize) / imageHeight

            results += PalmCandidate(
                score = score,
                size = size,
                rotationRadians = rotation,
                centerX = centerX,
                centerY = normalizedCenterY
            )
        }

        return results.sortedByDescending { it.score }.take(Constants.PROJECTION_TOUCH_MAX_PALM_CANDIDATES)
    }

    private fun PalmCandidate.toHandRect(frameWidth: Int, frameHeight: Int): HandRect {
        val whRatio = frameWidth.toDouble() / frameHeight.toDouble()
        val xmin = ((centerX - size / 2.0) * frameWidth).coerceIn(0.0, frameWidth.toDouble())
        val xmax = ((centerX + size / 2.0) * frameWidth).coerceIn(0.0, frameWidth.toDouble())
        val ymin = ((centerY - size * whRatio / 2.0) * frameHeight).coerceIn(0.0, frameHeight.toDouble())
        val ymax = ((centerY + size * whRatio / 2.0) * frameHeight).coerceIn(0.0, frameHeight.toDouble())

        return HandRect(
            centerX = centerX * frameWidth,
            centerY = centerY * frameHeight,
            width = xmax - xmin,
            height = ymax - ymin,
            angleDegrees = Math.toDegrees(rotationRadians),
            palmScore = score
        )
    }

    private fun createRotatedHandCrop(image: Mat, rect: HandRect): HandCrop {
        val diagonalSize = ((hypot(image.cols().toDouble(), image.rows().toDouble()).roundToInt() + 2) * 2)
        val padded = Mat(Size(diagonalSize, diagonalSize), CV_8UC3, Scalar(0.0, 0.0, 0.0, 0.0))
        val padX = (diagonalSize - image.cols()) / 2.0
        val padY = (diagonalSize - image.rows()) / 2.0
        val sourceRoi = Mat(padded, Rect(padX.roundToInt(), padY.roundToInt(), image.cols(), image.rows()))
        image.copyTo(sourceRoi)

        val paddedCenterX = rect.centerX + padX
        val paddedCenterY = rect.centerY + padY
        val rotationMatrix = getRotationMatrix2D(Point2f(paddedCenterX.toFloat(), paddedCenterY.toFloat()), rect.angleDegrees, 1.0)
        val rotated = Mat()
        try {
            warpAffine(padded, rotated, rotationMatrix, Size(diagonalSize, diagonalSize))

            val cropWidth = max(1, rect.width.roundToInt())
            val cropHeight = max(1, rect.height.roundToInt())
            val cropX = (paddedCenterX - cropWidth / 2.0).roundToInt().coerceIn(0, diagonalSize - cropWidth)
            val cropY = (paddedCenterY - cropHeight / 2.0).roundToInt().coerceIn(0, diagonalSize - cropHeight)
            val cropRoi = Mat(rotated, Rect(cropX, cropY, cropWidth, cropHeight))
            val crop = try {
                cropRoi.clone()
            } finally {
                cropRoi.release()
            }

            return HandCrop(
                image = crop,
                cropX = cropX,
                cropY = cropY,
                paddedCenterX = paddedCenterX,
                paddedCenterY = paddedCenterY,
                padX = padX,
                padY = padY,
                angleDegrees = rect.angleDegrees,
                palmScore = rect.palmScore
            )
        } finally {
            rotated.release()
            rotationMatrix.release()
            sourceRoi.release()
            padded.release()
        }
    }

    private fun detectLandmarks(crop: HandCrop): LandmarkCandidate? {
        val preprocessed = preprocessImage(crop.image, LANDMARK_INPUT_SIZE, LANDMARK_INPUT_SIZE)
        val inputName = landmarkSession.inputNames.first()
        val tensor = OnnxTensor.createTensor(
            environment,
            FloatBuffer.wrap(preprocessed.data),
            longArrayOf(1, 3, LANDMARK_INPUT_SIZE.toLong(), LANDMARK_INPUT_SIZE.toLong())
        )

        tensor.use { input ->
            landmarkSession.run(mapOf(inputName to input)).use { output ->
                val xyz = flattenFloats(output[0].value)
                val handScores = flattenFloats(output[1].value)
                val handScore = handScores.firstOrNull()?.toDouble() ?: 0.0
                if (handScore <= Constants.PROJECTION_TOUCH_MIN_CONFIDENCE) return null

                val landmarks = mapLandmarksToCameraImage(xyz, preprocessed, crop)
                return LandmarkCandidate(
                    landmarks = landmarks,
                    confidence = min(crop.palmScore, handScore)
                )
            }
        }
    }

    private fun mapLandmarksToCameraImage(
        xyz: FloatArray,
        preprocessed: PreprocessedImage,
        crop: HandCrop
    ): List<HandLandmark> {
        val points = mutableListOf<HandLandmark>()
        val angle = Math.toRadians(crop.angleDegrees)
        val cosA = cos(angle)
        val sinA = sin(angle)

        for (index in 0 until 21) {
            val base = index * 3
            if (base + 1 >= xyz.size) break

            val normalizedX = xyz[base] / LANDMARK_INPUT_SIZE
            val normalizedY = xyz[base + 1] / LANDMARK_INPUT_SIZE
            val cropX = (normalizedX * LANDMARK_INPUT_SIZE - preprocessed.padX) /
                preprocessed.resizedWidth * crop.image.cols()
            val cropY = (normalizedY * LANDMARK_INPUT_SIZE - preprocessed.padY) /
                preprocessed.resizedHeight * crop.image.rows()

            val rotatedX = crop.cropX + cropX
            val rotatedY = crop.cropY + cropY
            val dx = rotatedX - crop.paddedCenterX
            val dy = rotatedY - crop.paddedCenterY
            val paddedOriginalX = crop.paddedCenterX + cosA * dx - sinA * dy
            val paddedOriginalY = crop.paddedCenterY + sinA * dx + cosA * dy

            points += HandLandmark(
                index = index,
                imageX = paddedOriginalX - crop.padX,
                imageY = paddedOriginalY - crop.padY
            )
        }

        return points
    }

    private fun preprocessImage(image: Mat, inputWidth: Int, inputHeight: Int): PreprocessedImage {
        val imageWidth = image.cols()
        val imageHeight = image.rows()
        val scale = min(inputWidth.toDouble() / imageWidth, inputHeight.toDouble() / imageHeight)
        val resizedWidth = max(1, (imageWidth * scale).roundToInt())
        val resizedHeight = max(1, (imageHeight * scale).roundToInt())
        val resized = Mat()
        val padded = Mat(Size(inputWidth, inputHeight), CV_8UC3, Scalar(0.0, 0.0, 0.0, 0.0))
        try {
            resize(image, resized, Size(resizedWidth, resizedHeight), 0.0, 0.0, INTER_LINEAR)

            val padX = (inputWidth - resizedWidth) / 2
            val padY = (inputHeight - resizedHeight) / 2
            val roi = Mat(padded, Rect(padX, padY, resizedWidth, resizedHeight))
            try {
                resized.copyTo(roi)
            } finally {
                roi.release()
            }

            return PreprocessedImage(
                data = matToNormalizedRgbChw(padded),
                resizedWidth = resizedWidth,
                resizedHeight = resizedHeight,
                padX = padX,
                padY = padY,
                inputWidth = inputWidth,
                inputHeight = inputHeight
            )
        } finally {
            padded.release()
            resized.release()
        }
    }

    private fun matToNormalizedRgbChw(image: Mat): FloatArray {
        val width = image.cols()
        val height = image.rows()
        val data = FloatArray(3 * width * height)

        for (y in 0 until height) {
            val row = image.ptr(y)
            for (x in 0 until width) {
                val pixelOffset = (x * 3).toLong()
                val b = row.get(pixelOffset).toInt() and 0xFF
                val g = row.get(pixelOffset + 1).toInt() and 0xFF
                val r = row.get(pixelOffset + 2).toInt() and 0xFF
                val hwIndex = y * width + x
                data[hwIndex] = r / 255.0f
                data[width * height + hwIndex] = g / 255.0f
                data[2 * width * height + hwIndex] = b / 255.0f
            }
        }

        return data
    }

    private fun isIndexFingerGesture(landmarks: List<HandLandmark>): Boolean {
        if (landmarks.size < 21) return false

        val wrist = landmarks[0]
        val mcp = landmarks[5]
        val pip = landmarks[6]
        val dip = landmarks[7]
        val tip = landmarks[8]

        val indexLength = distance(mcp, pip) + distance(pip, dip) + distance(dip, tip)
        if (indexLength < 35.0) return false

        val pipAngle = angleDegrees(mcp, pip, dip)
        val dipAngle = angleDegrees(pip, dip, tip)
        val tipBeyondPip = distance(wrist, tip) > distance(wrist, pip) * 1.15

        return pipAngle > 140.0 && dipAngle > 140.0 && tipBeyondPip
    }

    @Synchronized
    private fun prepareDiagnosticsRun(maxFrames: Int) {
        savedDebugFrames = 0
        maxDebugFrames = maxFrames
        runPrepared = true

        if (!Constants.PROJECTION_TOUCH_DEBUG_ENABLED) return

        Files.createDirectories(diagnosticsDir)
        Files.walk(diagnosticsDir).use { paths ->
            paths.sorted(Comparator.reverseOrder())
                .filter { it != diagnosticsDir }
                .forEach { Files.deleteIfExists(it) }
        }
    }

    @Synchronized
    private fun writeDiagnostics(cameraImage: Mat, result: ProjectionTouchDetectionResult) {
        if (!Constants.PROJECTION_TOUCH_DEBUG_ENABLED) return
        if (!runPrepared) prepareDiagnosticsRun(Constants.PROJECTION_TOUCH_DEBUG_MAX_FRAMES)
        if (savedDebugFrames >= maxDebugFrames) return

        Files.createDirectories(diagnosticsDir)

        val frameId = savedDebugFrames + 1
        val prefix = frameId.toString().padStart(3, '0')

        imwrite(diagnosticsDir.resolve("$prefix-original.png").toString(), cameraImage)
        val debugImage = createDebugImage(cameraImage, result)
        try {
            imwrite(diagnosticsDir.resolve("$prefix-landmarks.png").toString(), debugImage)
        } finally {
            debugImage.release()
        }
        Files.writeString(diagnosticsDir.resolve("$prefix-result.txt"), createResultText(result))

        savedDebugFrames++
    }

    private fun createDebugImage(cameraImage: Mat, result: ProjectionTouchDetectionResult): Mat {
        val debugImage = cameraImage.clone()

        drawSkeleton(debugImage, result.landmarks)
        result.indexTip?.let { tip ->
            circle(
                debugImage,
                Point(tip.imageX.roundToInt(), tip.imageY.roundToInt()),
                8,
                Scalar(0.0, 0.0, 255.0, 0.0),
                -1,
                LINE_AA,
                0
            )
        }

        drawText(debugImage, 24, "model=$MODEL_NAME")
        drawText(debugImage, 48, "confidence=${format(result.confidence)} gestureValid=${result.gestureValid}")
        drawText(debugImage, 72, "reason=${result.reason}")

        val inputPosition = result.inputPosition
        if (inputPosition != null) {
            drawText(
                debugImage,
                96,
                "screen=(${format(inputPosition.x)}, ${format(inputPosition.y)}) " +
                    "real=(${format(screenToRealX(inputPosition.x))}cm, ${format(screenToRealY(inputPosition.y))}cm)"
            )
        } else {
            drawText(debugImage, 96, "screen=none real=none")
        }

        val indexTip = result.indexTip
        if (indexTip != null) {
            drawText(debugImage, 120, "indexTipImage=(${format(indexTip.imageX)}, ${format(indexTip.imageY)})")
            drawText(debugImage, 144, "processingMs=${format(result.processingMillis)}")
        } else {
            drawText(debugImage, 120, "indexTipImage=none")
            drawText(debugImage, 144, "processingMs=${format(result.processingMillis)}")
        }

        return debugImage
    }

    private fun drawSkeleton(image: Mat, landmarks: List<HandLandmark>) {
        if (landmarks.size < 21) return

        handConnections.forEach { (start, end) ->
            val a = landmarks[start]
            val b = landmarks[end]
            line(
                image,
                Point(a.imageX.roundToInt(), a.imageY.roundToInt()),
                Point(b.imageX.roundToInt(), b.imageY.roundToInt()),
                Scalar(255.0, 0.0, 0.0, 0.0),
                2,
                LINE_AA,
                0
            )
        }

        landmarks.forEach { landmark ->
            circle(
                image,
                Point(landmark.imageX.roundToInt(), landmark.imageY.roundToInt()),
                4,
                Scalar(0.0, 128.0, 255.0, 0.0),
                -1,
                LINE_AA,
                0
            )
        }
    }

    private fun createResultText(result: ProjectionTouchDetectionResult): String {
        val inputPosition = result.inputPosition
        val indexTip = result.indexTip
        return buildString {
            appendLine("model=$MODEL_NAME")
            appendLine("confidence=${format(result.confidence)}")
            appendLine("gestureValid=${result.gestureValid}")
            appendLine("reason=${result.reason}")
            appendLine("processingMillis=${format(result.processingMillis)}")
            appendLine("indexTipImageX=${indexTip?.imageX?.let(::format) ?: "null"}")
            appendLine("indexTipImageY=${indexTip?.imageY?.let(::format) ?: "null"}")
            appendLine("screenX=${inputPosition?.x?.let(::format) ?: "null"}")
            appendLine("screenY=${inputPosition?.y?.let(::format) ?: "null"}")
            appendLine("realXcm=${inputPosition?.x?.let { format(screenToRealX(it)) } ?: "null"}")
            appendLine("realYcm=${inputPosition?.y?.let { format(screenToRealY(it)) } ?: "null"}")
            appendLine("landmarks=[")
            result.landmarks.forEach { landmark ->
                appendLine("  ${landmark.index}: (${format(landmark.imageX)}, ${format(landmark.imageY)})")
            }
            appendLine("]")
        }
    }

    private fun result(
        start: Long,
        reason: String,
        landmarks: List<HandLandmark> = emptyList(),
        indexTip: HandLandmark? = null,
        confidence: Double = 0.0,
        gestureValid: Boolean = false,
        inputPosition: ProjectionInputPosition? = null
    ): ProjectionTouchDetectionResult {
        return ProjectionTouchDetectionResult(
            inputPosition = inputPosition,
            landmarks = landmarks,
            indexTip = indexTip,
            gestureValid = gestureValid,
            confidence = confidence,
            processingMillis = elapsedMillisSince(start),
            reason = reason
        )
    }

    private fun flattenFloats(value: Any): FloatArray {
        val values = mutableListOf<Float>()

        fun visit(node: Any?) {
            when (node) {
                null -> Unit
                is Float -> values += node
                is FloatArray -> node.forEach { values += it }
                is Array<*> -> node.forEach(::visit)
                else -> throw IllegalArgumentException("Unsupported ONNX output type: ${node::class.qualifiedName}")
            }
        }

        visit(value)
        return values.toFloatArray()
    }

    private fun drawText(image: Mat, baselineY: Int, text: String) {
        putText(
            image,
            text,
            Point(12, baselineY),
            FONT_HERSHEY_SIMPLEX,
            0.5,
            Scalar(0.0, 255.0, 0.0, 0.0),
            1,
            LINE_AA,
            false
        )
    }

    private fun screenToRealX(screenX: Double): Double {
        return screenX / UI.WINDOW_WIDTH * Constants.PROJECTION_TOUCH_SURFACE_WIDTH_CM
    }

    private fun screenToRealY(screenY: Double): Double {
        return screenY / UI.WINDOW_HEIGHT * Constants.PROJECTION_TOUCH_SURFACE_HEIGHT_CM
    }

    private fun isWithinTouchScreenBounds(screenX: Double, screenY: Double): Boolean {
        val margin = Constants.PROJECTION_TOUCH_SCREEN_MARGIN_PX
        return screenX >= -margin &&
            screenX <= UI.WINDOW_WIDTH + margin &&
            screenY >= -margin &&
            screenY <= UI.WINDOW_HEIGHT + margin
    }

    private fun normalizeRadians(angle: Double): Double {
        return angle - 2 * PI * floor((angle + PI) / (2 * PI))
    }

    private fun distance(a: HandLandmark, b: HandLandmark): Double {
        return hypot(a.imageX - b.imageX, a.imageY - b.imageY)
    }

    private fun angleDegrees(a: HandLandmark, b: HandLandmark, c: HandLandmark): Double {
        val abX = a.imageX - b.imageX
        val abY = a.imageY - b.imageY
        val cbX = c.imageX - b.imageX
        val cbY = c.imageY - b.imageY
        val denominator = hypot(abX, abY) * hypot(cbX, cbY)
        if (denominator == 0.0) return 0.0

        val cosine = ((abX * cbX + abY * cbY) / denominator).coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(cosine))
    }

    private fun elapsedMillisSince(startNanos: Long): Double {
        return (System.nanoTime() - startNanos) / 1_000_000.0
    }

    private fun format(value: Double): String {
        return String.format(Locale.US, "%.2f", value)
    }
}
