package service.camera

import org.bytedeco.opencv.global.opencv_imgproc.warpPerspective
import org.bytedeco.opencv.global.opencv_imgcodecs.imwrite
import org.bytedeco.opencv.global.opencv_objdetect.DICT_4X4_50
import org.bytedeco.opencv.global.opencv_objdetect.getPredefinedDictionary
import org.bytedeco.opencv.global.opencv_calib3d.RANSAC
import org.bytedeco.opencv.global.opencv_calib3d.findHomography
import org.bytedeco.opencv.global.opencv_core.CV_32FC2
import org.bytedeco.opencv.global.opencv_core.CV_64FC1
import org.bytedeco.opencv.global.opencv_core.countNonZero
import org.bytedeco.opencv.opencv_core.Mat
import org.bytedeco.opencv.opencv_core.Point2f
import org.bytedeco.opencv.opencv_core.Size
import org.bytedeco.opencv.opencv_objdetect.CharucoBoard
import org.bytedeco.opencv.opencv_objdetect.CharucoDetector
import utils.Constants
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

data class CharucoCalibrationResult(
    val detectedCorners: Int,
    val missingCornerIds: List<Int>,
    val usedCorners: Int = detectedCorners,
    val success: Boolean = missingCornerIds.isEmpty(),
    val inlierCorners: Int = 0,
    val inlierRatio: Double = 0.0,
    val coveredQuadrants: Int = 0,
    val qualityMessage: String? = null
)

private data class CharucoImagePoint(val id: Int, val x: Float, val y: Float)

private data class CharucoHomographyEstimate(
    val transform: Mat,
    val inlierCorners: Int,
    val inlierRatio: Double,
    val coveredQuadrants: Int
)

object CharucoCalibrationService {
    private val dictionary = getPredefinedDictionary(DICT_4X4_50)
    private var calibrationTransform: Mat? = null

    fun createBoard(): CharucoBoard {
        return CharucoBoard(
            Size(Constants.CHARUCO_SQUARES_X, Constants.CHARUCO_SQUARES_Y),
            Constants.CHARUCO_SQUARE_LENGTH_CM.toFloat(),
            Constants.CHARUCO_MARKER_LENGTH_CM.toFloat(),
            dictionary
        )
    }

    fun clearCalibration() {
        calibrationTransform = null
        Files.deleteIfExists(defaultCalibrationPath())
    }

    fun writeProjectionBoard(): Path {
        return writeBoardImage()
    }


    private fun writeBoardImage(): Path {
        val fileName = "charuco-projection.png"
        val width = Constants.CHARUCO_PROJECTION_WIDTH
        val height = Constants.CHARUCO_PROJECTION_HEIGHT
        val margin = Constants.CHARUCO_PROJECTION_MARGIN
        val outputDir = Paths.get(System.getProperty("user.dir"), "resources/charuco")
        Files.createDirectories(outputDir)

        val outputPath = outputDir.resolve(fileName)
        val boardImage = Mat()
        createBoard().generateImage(
            Size(width, height),
            boardImage,
            margin,
            Constants.CHARUCO_BOARD_IMAGE_BORDER_BITS
        )
        imwrite(outputPath.toString(), boardImage)
        return outputPath.toAbsolutePath()
    }

    fun calibrateFromCameraImage(image: Mat): CharucoCalibrationResult {
        if (image.empty()) {
            throw IllegalArgumentException("Camera calibration image is empty")
        }

        val charucoCorners = Mat()
        val charucoIds = Mat()
        CharucoDetector(createBoard()).detectBoard(image, charucoCorners, charucoIds)

        val pointsById = readCharucoImagePoints(charucoCorners, charucoIds).associateBy { it.id }
        val requiredIds = requiredOuterCornerIds()
        val missingIds = requiredIds.filter { it !in pointsById }
        if (pointsById.size < Constants.CHARUCO_CALIBRATION_MIN_CORNERS) {
            return CharucoCalibrationResult(
                detectedCorners = pointsById.size,
                missingCornerIds = missingIds,
                usedCorners = 0,
                success = false,
                qualityMessage = "Need at least ${Constants.CHARUCO_CALIBRATION_MIN_CORNERS} ChArUco corners."
            )
        }

        val estimate = runCatching {
            createRobustPerspectiveTransform(pointsById)
        }.getOrElse { error ->
            return CharucoCalibrationResult(
                detectedCorners = pointsById.size,
                missingCornerIds = missingIds,
                usedCorners = 0,
                success = false,
                qualityMessage = error.message ?: "Homography could not be estimated."
            )
        }

        val qualityFailure = calibrationQualityFailure(estimate)
        if (qualityFailure != null) {
            return CharucoCalibrationResult(
                detectedCorners = pointsById.size,
                missingCornerIds = missingIds,
                usedCorners = estimate.inlierCorners,
                success = false,
                inlierCorners = estimate.inlierCorners,
                inlierRatio = estimate.inlierRatio,
                coveredQuadrants = estimate.coveredQuadrants,
                qualityMessage = qualityFailure
            )
        }

        calibrationTransform = estimate.transform
        saveDefaultCalibration(estimate.transform)
        return CharucoCalibrationResult(
            detectedCorners = pointsById.size,
            missingCornerIds = missingIds,
            usedCorners = estimate.inlierCorners,
            success = true,
            inlierCorners = estimate.inlierCorners,
            inlierRatio = estimate.inlierRatio,
            coveredQuadrants = estimate.coveredQuadrants
        )
    }

    fun rectifyTable(image: Mat): Mat {
        val transform = calibrationTransform
            ?: loadDefaultCalibration()
            ?: throw IllegalStateException("ChArUco calibration missing. Run calibration from settings first.")
        val tableImage = Mat()
        warpPerspective(
            image,
            tableImage,
            transform,
            Size(Constants.CHARUCO_RECTIFIED_WIDTH_PX, Constants.CHARUCO_RECTIFIED_HEIGHT_PX)
        )
        return tableImage
    }

    fun transformCameraPointToRectifiedTable(x: Double, y: Double): Pair<Double, Double> {
        val transform = calibrationTransform
            ?: loadDefaultCalibration()
            ?: throw IllegalStateException("ChArUco calibration missing. Run calibration from settings first.")

        return applyPerspectiveTransform(transform, x, y)
    }

    fun transformCameraPointToScreen(x: Double, y: Double): Pair<Double, Double> {
        val rectifiedPoint = transformCameraPointToRectifiedTable(x, y)
        return Pair(
            rectifiedPoint.first * Constants.CHARUCO_PROJECTION_WIDTH / Constants.CHARUCO_RECTIFIED_WIDTH_PX,
            rectifiedPoint.second * Constants.CHARUCO_PROJECTION_HEIGHT / Constants.CHARUCO_RECTIFIED_HEIGHT_PX
        )
    }

    private fun createRobustPerspectiveTransform(pointsById: Map<Int, CharucoImagePoint>): CharucoHomographyEstimate {
        val sourcePoints = Mat(pointsById.size, 1, CV_32FC2)
        val destinationPoints = Mat(pointsById.size, 1, CV_32FC2)
        val projectionBounds = projectionBoundsInBoardUnits()

        pointsById.values.sortedBy { it.id }.forEachIndexed { index, imagePoint ->
            putPoint(sourcePoints, index, imagePoint.x, imagePoint.y)

            val boardPoint = boardPointForCornerId(imagePoint.id)
            putPoint(
                destinationPoints,
                index,
                rectifiedXForBoardX(boardPoint.first, projectionBounds).toFloat(),
                rectifiedYForBoardY(boardPoint.second, projectionBounds).toFloat()
            )
        }

        val inlierMask = Mat()
        val transform = findHomography(
            sourcePoints,
            destinationPoints,
            RANSAC,
            Constants.CHARUCO_CALIBRATION_RANSAC_REPROJECTION_THRESHOLD,
            inlierMask,
            2000,
            0.995
        )
        if (transform.empty()) {
            throw IllegalStateException("ChArUco calibration failed: homography could not be estimated")
        }

        val inlierCorners = countNonZero(inlierMask)
        return CharucoHomographyEstimate(
            transform = transform,
            inlierCorners = inlierCorners,
            inlierRatio = inlierCorners.toDouble() / pointsById.size,
            coveredQuadrants = countCoveredBoardQuadrants(pointsById)
        )
    }

    private fun calibrationQualityFailure(estimate: CharucoHomographyEstimate): String? {
        return when {
            estimate.inlierCorners < Constants.CHARUCO_CALIBRATION_MIN_INLIERS ->
                "Need at least ${Constants.CHARUCO_CALIBRATION_MIN_INLIERS} RANSAC inlier corners."

            estimate.inlierRatio < Constants.CHARUCO_CALIBRATION_MIN_INLIER_RATIO ->
                "RANSAC inlier ratio is too low: ${formatRatio(estimate.inlierRatio)}."

            estimate.coveredQuadrants < Constants.CHARUCO_CALIBRATION_MIN_COVERED_QUADRANTS ->
                "Detected corners cover only ${estimate.coveredQuadrants} board quadrants."

            else -> null
        }
    }

    private fun countCoveredBoardQuadrants(pointsById: Map<Int, CharucoImagePoint>): Int {
        val centerX = Constants.CHARUCO_SQUARES_X / 2.0
        val centerY = Constants.CHARUCO_SQUARES_Y / 2.0
        return pointsById.keys
            .map { id ->
                val boardPoint = boardPointForCornerId(id)
                val quadrantX = if (boardPoint.first < centerX) 0 else 1
                val quadrantY = if (boardPoint.second < centerY) 0 else 1
                quadrantY * 2 + quadrantX
            }
            .toSet()
            .size
    }

    private fun formatRatio(value: Double): String {
        return String.format(java.util.Locale.US, "%.2f", value)
    }

    private fun defaultCalibrationPath(): Path {
        return Paths.get(System.getProperty("user.dir"), "resources/charuco/default-calibration-transform.txt")
    }

    private fun saveDefaultCalibration(transform: Mat) {
        val path = defaultCalibrationPath()
        Files.createDirectories(path.parent)
        Files.writeString(path, readTransformValues(transform).joinToString(System.lineSeparator()))
    }

    private fun loadDefaultCalibration(): Mat? {
        val path = defaultCalibrationPath()
        if (!Files.isRegularFile(path)) return null

        val values = Files.readString(path)
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.toDouble() }
            .toList()
        if (values.size != 9) return null

        val transform = Mat(3, 3, CV_64FC1)
        for (row in 0 until 3) {
            val rowPtr = transform.ptr(row)
            for (col in 0 until 3) {
                rowPtr.putDouble((col * java.lang.Double.BYTES).toLong(), values[row * 3 + col])
            }
        }

        calibrationTransform = transform
        return transform
    }

    private fun readTransformValues(transform: Mat): List<Double> {
        val values = mutableListOf<Double>()
        for (row in 0 until 3) {
            val rowPtr = transform.ptr(row)
            for (col in 0 until 3) {
                values.add(rowPtr.getDouble((col * java.lang.Double.BYTES).toLong()))
            }
        }
        return values
    }

    private data class BoardBounds(val left: Double, val top: Double, val right: Double, val bottom: Double)

    private fun projectionBoundsInBoardUnits(): BoardBounds {
        val availableWidth = Constants.CHARUCO_PROJECTION_WIDTH - 2.0 * Constants.CHARUCO_PROJECTION_MARGIN
        val availableHeight = Constants.CHARUCO_PROJECTION_HEIGHT - 2.0 * Constants.CHARUCO_PROJECTION_MARGIN
        val squarePixels = minOf(
            availableWidth / Constants.CHARUCO_SQUARES_X,
            availableHeight / Constants.CHARUCO_SQUARES_Y
        )

        val boardWidth = squarePixels * Constants.CHARUCO_SQUARES_X
        val boardHeight = squarePixels * Constants.CHARUCO_SQUARES_Y
        val marginX = (Constants.CHARUCO_PROJECTION_WIDTH - boardWidth) / 2.0
        val marginY = (Constants.CHARUCO_PROJECTION_HEIGHT - boardHeight) / 2.0

        return BoardBounds(
            left = -marginX / squarePixels,
            top = -marginY / squarePixels,
            right = Constants.CHARUCO_SQUARES_X + marginX / squarePixels,
            bottom = Constants.CHARUCO_SQUARES_Y + marginY / squarePixels
        )
    }

    private fun boardPointForCornerId(id: Int): Pair<Double, Double> {
        val innerCornersX = Constants.CHARUCO_SQUARES_X - 1
        val x = id % innerCornersX + 1.0
        val y = id / innerCornersX + 1.0
        return Pair(x, y)
    }

    private fun rectifiedXForBoardX(boardX: Double, bounds: BoardBounds): Double {
        return (boardX - bounds.left) / (bounds.right - bounds.left) * Constants.CHARUCO_RECTIFIED_WIDTH_PX
    }

    private fun rectifiedYForBoardY(boardY: Double, bounds: BoardBounds): Double {
        return (boardY - bounds.top) / (bounds.bottom - bounds.top) * Constants.CHARUCO_RECTIFIED_HEIGHT_PX
    }

    private fun applyPerspectiveTransform(transform: Mat, x: Double, y: Double): Pair<Double, Double> {
        val h00 = transform.ptr(0).getDouble(0)
        val h01 = transform.ptr(0).getDouble(8)
        val h02 = transform.ptr(0).getDouble(16)
        val h10 = transform.ptr(1).getDouble(0)
        val h11 = transform.ptr(1).getDouble(8)
        val h12 = transform.ptr(1).getDouble(16)
        val h20 = transform.ptr(2).getDouble(0)
        val h21 = transform.ptr(2).getDouble(8)
        val h22 = transform.ptr(2).getDouble(16)

        val denominator = h20 * x + h21 * y + h22
        val projectedX = (h00 * x + h01 * y + h02) / denominator
        val projectedY = (h10 * x + h11 * y + h12) / denominator
        return Pair(projectedX, projectedY)
    }

    private fun requiredOuterCornerIds(): List<Int> {
        val innerCornersX = Constants.CHARUCO_SQUARES_X - 1
        val innerCornersY = Constants.CHARUCO_SQUARES_Y - 1
        val topLeftId = 0
        val topRightId = innerCornersX - 1
        val bottomLeftId = (innerCornersY - 1) * innerCornersX
        val bottomRightId = bottomLeftId + innerCornersX - 1
        return listOf(topLeftId, topRightId, bottomLeftId, bottomRightId)
    }

    private fun readCharucoImagePoints(charucoCorners: Mat, charucoIds: Mat): List<CharucoImagePoint> {
        if (charucoCorners.empty() || charucoIds.empty()) return emptyList()

        val points = mutableListOf<CharucoImagePoint>()
        for (row in 0 until minOf(charucoCorners.rows(), charucoIds.rows())) {
            val cornerPtr = charucoCorners.ptr(row)
            val idPtr = charucoIds.ptr(row)
            points.add(CharucoImagePoint(idPtr.getInt(0), cornerPtr.getFloat(0), cornerPtr.getFloat(4)))
        }
        return points
    }

    private fun putPoint(points: Mat, row: Int, x: Float, y: Float) {
        val ptr = points.ptr(row)
        ptr.putFloat(0, x)
        ptr.putFloat(java.lang.Float.BYTES.toLong(), y)
    }
}
