package service.camera

import model.Edge
import model.Graph
import model.Point
import org.bytedeco.opencv.global.opencv_core.*
import org.bytedeco.opencv.global.opencv_imgcodecs.IMREAD_COLOR
import org.bytedeco.opencv.global.opencv_imgcodecs.imwrite
import org.bytedeco.opencv.global.opencv_imgproc.*
import org.bytedeco.opencv.global.opencv_highgui.*
import org.bytedeco.opencv.global.opencv_imgcodecs.imread
import org.bytedeco.opencv.global.opencv_imgcodecs.imdecode
import org.bytedeco.opencv.opencv_core.*
import org.bytedeco.opencv.global.opencv_ximgproc.THINNING_ZHANGSUEN
import org.bytedeco.opencv.global.opencv_ximgproc.thinning
import utils.Constants
import java.nio.file.Files
import java.nio.file.Paths
import java.util.Locale
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sqrt

data class RoadPoint(val x: Double, val y: Double, val elevation: Int = 0)

// Represents one active pixel in the one-pixel-wide skeleton image.
// The coordinates are still image-space pixel coordinates, not real-world centimeters.
private data class SkeletonPixel(val x: Int, val y: Int)
private data class RoadEndpoint(
    val segmentIndex: Int,
    val isStart: Boolean,
    val point: RoadPoint,
    val directionX: Double,
    val directionY: Double
)
private data class GapCandidate(
    val first: RoadEndpoint,
    val second: RoadEndpoint,
    val score: Double
) : Comparable<GapCandidate> {
    override fun compareTo(other: GapCandidate): Int = score.compareTo(other.score)
}
private data class RoadColorRange(
    val lower: Scalar,
    val upper: Scalar
)
private data class EdgeCorrectionAnchor(
    val originalEndpoint: RoadPoint,
    val correctedEndpoint: RoadPoint,
    val edge: RoadTableEdge
)
private enum class RoadTableEdge {
    LEFT,
    RIGHT,
    TOP,
    BOTTOM
}

class RoadDetection(
    private val debugEnabled: Boolean = false
) {
    private var highGuiAvailable = true
    private val debugOutputDir = Paths.get(System.getProperty("user.dir"), "resources/road-detection-debug")

    private fun formatDurationSince(startNanos: Long): String {
        val millis = (System.nanoTime() - startNanos) / 1_000_000.0
        return String.format(Locale.US, "%.1f ms", millis)
    }

    private fun debugLog(message: () -> String) {
        if (Constants.DEBUG_SIMULATION) {
            println(message())
        }
    }

    /**
     * Shows or stores one intermediate image from the road-detection pipeline.
     *
     * Arguments:
     * - windowName: Human-readable name of the processing step. It is used as an OpenCV window title
     *   and also converted into the output file name.
     * - image: OpenCV matrix that should be visualized.
     *
     * Returns:
     * - Nothing.
     *
     * Behavior:
     * - Tries to display the image with OpenCV HighGUI when this is safe.
     * - Skips HighGUI on Korge/AWT/Java2D render threads because imshow can crash the app there.
     * - Falls back to saving the image as a PNG in road-detection-debug/ and logs the absolute path.
     */
    private fun showProcessingStep(windowName: String, image: Mat) {
        if (!debugEnabled) return

        val threadName = Thread.currentThread().name
        val isKorgeRenderThread = threadName.contains("Java2D") || threadName.contains("AWT")

        // HighGUI is useful during standalone debugging, but unsafe inside the Korge render loop.
        // Once it fails, the method permanently switches to file output for this detector instance.
        if (highGuiAvailable && !isKorgeRenderThread) {
            try {
                imshow(windowName, image)
                waitKey(1)
                return
            } catch (_: RuntimeException) {
                highGuiAvailable = false
            }
        }

        Files.createDirectories(debugOutputDir)
        val fileName = windowName
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-') + ".png"
        val outputPath = debugOutputDir.resolve(fileName)
        imwrite(outputPath.toString(), image)
        debugLog { "Road detection debug image saved: ${outputPath.toAbsolutePath()}" }
    }

    // Sorts the polyline points so that they form a continuous ordered path.
    // Starts with the point with the smallest X value, then repeatedly selects
    // the nearest remaining point (nearest‑neighbor heuristic).
    fun sortPolyline(points: MutableList<RoadPoint>): List<RoadPoint> {
        val sorted = mutableListOf<RoadPoint>()

        // 1. Starting point = smallest X-value
        var current = points.minBy { it.x }
        sorted.add(current)
        points.remove(current)

        // 2. Always find the next point
        while (points.isNotEmpty()) {
            val next = points.minBy { p ->
                val dx = p.x - current.x
                val dy = p.y - current.y
                dx * dx + dy * dy
            }
            sorted.add(next)
            points.remove(next)
            current = next
        }

        return sorted
    }

    // Extracts and rectifies the simulation table using the ChArUco calibration created in settings.
    fun extractTable(image: Mat): Triple<Mat, Double, Double> {
        val sourceImage: Mat = image

        if (sourceImage.empty()) {
            throw IllegalArgumentException("Image not found: $image or Input image is empty")
        }
        showProcessingStep("01 Original Image", sourceImage)

        val tableImage = CharucoCalibrationService.rectifyTable(sourceImage)
        showProcessingStep("06 Extracted Table", tableImage)

        val scaleX = Constants.ROAD_DETECTION_TABLE_WIDTH_CM / tableImage.cols()
        val scaleY = Constants.ROAD_DETECTION_TABLE_HEIGHT_CM / tableImage.rows()

        return Triple(tableImage, scaleX, scaleY)
    }

    // Draws the approximated polyline onto the image for debugging and visualization.
    fun draw_polyline_for_visualization(srcImage: Mat, polyline: Mat) {
        val polylineImage = srcImage.clone()
        val polyVec = MatVector(1)
        try {
            polyVec.put(0, polyline)

            polylines(
                polylineImage,
                polyVec,
                true,
                Scalar(0.0, 0.0, 255.0, 0.0),
                Constants.ROAD_DETECTION_DEBUG_LINE_THICKNESS,
                Constants.ROAD_DETECTION_DEBUG_LINE_TYPE,
                0
            )

            showProcessingStep("10 Polyline Result", polylineImage)
        } finally {
            polyVec.close()
            polylineImage.release()
        }
    }

    /**
     * Draws the graph-ready road segments onto the cropped table image for debugging.
     *
     * Arguments:
     * - srcImage: Cropped table image in pixel coordinates.
     * - segments: Road segments in real-world centimeters. Each inner list is one connected road piece.
     * - scaleX: Conversion factor from table pixels to centimeters on the x-axis.
     * - scaleY: Conversion factor from table pixels to centimeters on the y-axis.
     *
     * Returns:
     * - Nothing.
     *
     * Behavior:
     * - Converts each segment point back from centimeters to image pixels.
     * - Draws each consecutive segment pair as a red line.
     * - Saves or shows the result through showProcessingStep so it can be compared with the generated graph.
     */
    private fun drawSegmentsForVisualization(srcImage: Mat, segments: List<List<RoadPoint>>, scaleX: Double, scaleY: Double) {
        val segmentImage = srcImage.clone()
        try {
            // The graph is built from these exact segment-to-segment connections, so this image is the best
            // visual reference when checking whether graph edges match the detected road network.
            for (segment in segments) {
                segment.zipWithNext { startPoint, endPoint ->
                    val color = when (startPoint.elevation) {
                        1 -> Scalar(0.0, 255.0, 0.0, 0.0)
                        2 -> Scalar(255.0, 0.0, 0.0, 0.0)
                        else -> Scalar(0.0, 0.0, 255.0, 0.0)
                    }
                    line(
                        segmentImage,
                        Point((startPoint.x / scaleX).toInt(), (startPoint.y / scaleY).toInt()),
                        Point((endPoint.x / scaleX).toInt(), (endPoint.y / scaleY).toInt()),
                        color,
                        Constants.ROAD_DETECTION_DEBUG_LINE_THICKNESS,
                        Constants.ROAD_DETECTION_DEBUG_LINE_TYPE,
                        0
                    )
                }
            }

            showProcessingStep("10 Graph Segment Result", segmentImage)
        } finally {
            segmentImage.release()
        }
    }

    /**
     * Builds a binary road mask for one elevation level from a BGR image.
     *
     * Arguments:
     * - srcImage: Source image in BGR color space.
     * - elevation: Road level to extract. Level 0 is red, level 1 is green, and level 2 is blue.
     * - resolutionFactor: Image upscaling factor used before color segmentation.
     *
     * Returns:
     * - One-channel binary mask containing only the requested road level.
     *
     * Behavior:
     * - Converts the image to HSV.
     * - Delegates color thresholding and mask cleanup to [extractRoadMaskFromHsv].
     * - Kept as a public convenience method for callers that only need one road level.
     */
    fun extractRoadMask(
        srcImage: Mat,
        elevation: Int,
        resolutionFactor: Double = Constants.ROAD_DETECTION_RESOLUTION_FACTOR
    ): Mat {
        val hsvImage = convertToHsv(srcImage)
        return extractRoadMaskFromHsv(hsvImage, elevation, resolutionFactor)
    }

    /**
     * Converts one BGR image to HSV exactly once for reuse across elevation masks.
     *
     * Arguments:
     * - srcImage: Source image in BGR color space.
     *
     * Returns:
     * - HSV image with the same dimensions as the source.
     *
     * Behavior:
     * - Uses OpenCV's BGR-to-HSV conversion.
     * - Sends the HSV image to the optional debug output.
     * - Avoids repeated HSV conversion when all elevation levels are processed from the same image.
     */
    private fun convertToHsv(srcImage: Mat): Mat {
        val hsvImage = Mat()
        cvtColor(srcImage, hsvImage, COLOR_BGR2HSV)
        showProcessingStep("07 HSV Image", hsvImage)
        return hsvImage
    }

    /**
     * Builds and cleans a binary road mask for one elevation level from a precomputed HSV image.
     *
     * Arguments:
     * - hsvImage: Source image in HSV color space.
     * - elevation: Road level to extract. Level 0 is red, level 1 is green, and level 2 is blue.
     * - resolutionFactor: Image upscaling factor used before color segmentation.
     *
     * Returns:
     * - Cleaned one-channel binary mask for the requested road level.
     *
     * Behavior:
     * - Applies elevation-specific HSV ranges. Red uses two hue ranges because it wraps around the hue axis.
     * - Applies a small opening for blue roads to suppress isolated blue artifacts.
     * - Applies closing to bridge small gaps in detected road paint.
     * - Removes tiny connected components before skeletonization so noise does not become graph segments.
     */
    private fun extractRoadMaskFromHsv(
        hsvImage: Mat,
        elevation: Int,
        resolutionFactor: Double = Constants.ROAD_DETECTION_RESOLUTION_FACTOR
    ): Mat {
        val colorRanges = when (elevation) {
            0 -> listOf(
                RoadColorRange(
                    Constants.ROAD_DETECTION_RED_HSV_LOW_RANGE,
                    Constants.ROAD_DETECTION_RED_HSV_LOW_RANGE_MAX
                ),
                RoadColorRange(
                    Constants.ROAD_DETECTION_RED_HSV_HIGH_RANGE,
                    Constants.ROAD_DETECTION_RED_HSV_HIGH_RANGE_MAX
                )
            )
            1 -> listOf(
                RoadColorRange(Constants.ROAD_DETECTION_GREEN_HSV_RANGE, Constants.ROAD_DETECTION_GREEN_HSV_RANGE_MAX)
            )
            Constants.ROAD_DETECTION_BLUE_ELEVATION -> listOf(
                RoadColorRange(Constants.ROAD_DETECTION_BLUE_HSV_RANGE, Constants.ROAD_DETECTION_BLUE_HSV_RANGE_MAX)
            )
            else -> throw IllegalArgumentException("Unsupported road elevation: $elevation")
        }

        val roadMask = Mat(hsvImage.rows(), hsvImage.cols(), CV_8UC1, Scalar(0.0, 0.0, 0.0, 0.0))
        try {
            for (range in colorRanges) {
                val lowerRange = Mat(hsvImage.size(), hsvImage.type(), range.lower)
                val upperRange = Mat(hsvImage.size(), hsvImage.type(), range.upper)
                val currentMask = Mat()
                try {
                    inRange(hsvImage, lowerRange, upperRange, currentMask)
                    add(roadMask, currentMask, roadMask)
                } finally {
                    currentMask.release()
                    upperRange.release()
                    lowerRange.release()
                }
            }

            if (elevation == Constants.ROAD_DETECTION_BLUE_ELEVATION) {
                val noiseKernel = getStructuringElement(
                    MORPH_ELLIPSE,
                    Size(Constants.ROAD_DETECTION_BLUE_NOISE_KERNEL_SIZE, Constants.ROAD_DETECTION_BLUE_NOISE_KERNEL_SIZE)
                )
                try {
                    morphologyEx(roadMask, roadMask, MORPH_OPEN, noiseKernel)
                } finally {
                    noiseKernel.release()
                }
            }

            // Used to bridge gaps caused by highlights, shadows, and white chain links in real camera images.
            val scaledKernelSize = (Constants.ROAD_DETECTION_MASK_CLOSE_BASE_KERNEL_SIZE * resolutionFactor)
                .toInt()
                .coerceAtLeast(Constants.ROAD_DETECTION_TABLE_CLOSE_KERNEL_SIZE)
            val kernelSize = if (scaledKernelSize % 2 == 0) scaledKernelSize + 1 else scaledKernelSize
            val roadKernel = getStructuringElement(MORPH_RECT, Size(kernelSize, kernelSize))
            try {
                morphologyEx(roadMask, roadMask, MORPH_CLOSE, roadKernel)
            } finally {
                roadKernel.release()
            }

            val cleanedMask = removeSmallMaskComponents(
                roadMask,
                minArea = minimumRoadComponentArea(elevation, resolutionFactor)
            )
            showProcessingStep("08 Level $elevation Road Mask", cleanedMask)

            return cleanedMask
        } finally {
            roadMask.release()
        }
    }


    /**
     * Computes the minimum connected-component area that is accepted as a road mask part.
     *
     * Arguments:
     * - elevation: Road level of the currently processed mask.
     * - resolutionFactor: Image upscaling factor used before color segmentation.
     *
     * Returns:
     * - Minimum contour area in mask pixels.
     *
     * Behavior:
     * - Uses a stricter threshold for blue level-2 roads because blue detection is more prone to isolated
     *   artifacts in the current images.
     * - Scales the area threshold with the squared resolution factor so the same physical road size is kept
     *   when the image is processed at a higher resolution.
     */
    private fun minimumRoadComponentArea(elevation: Int, resolutionFactor: Double): Double {
        val baseArea = if (elevation == Constants.ROAD_DETECTION_BLUE_ELEVATION) {
            Constants.ROAD_DETECTION_MIN_COMPONENT_AREA_BLUE
        } else {
            Constants.ROAD_DETECTION_MIN_COMPONENT_AREA_DEFAULT
        }
        return baseArea * resolutionFactor * resolutionFactor
    }

    /**
     * Removes tiny disconnected blobs from a binary road mask before skeletonization.
     *
     * Arguments:
     * - mask: One-channel binary mask where road pixels are white and background pixels are black.
     * - minArea: Minimum contour area that should be preserved.
     *
     * Returns:
     * - A cleaned binary mask containing only connected components whose contour area is at least [minArea].
     *
     * Behavior:
     * - Detects external contours in the mask.
     * - Discards contours below the area threshold because they are usually color noise, reflections, or
     *   isolated pixels that would otherwise become false skeleton segments.
     * - Draws all accepted contours into a fresh mask, preserving only plausible road regions.
     */
    private fun removeSmallMaskComponents(mask: Mat, minArea: Double): Mat {
        val contours = MatVector()
        val maskForContours = mask.clone()

        val cleanedMask = Mat(mask.rows(), mask.cols(), CV_8UC1, Scalar(0.0, 0.0, 0.0, 0.0))
        try {
            findContours(maskForContours, contours, RETR_EXTERNAL, CHAIN_APPROX_SIMPLE)

            for (i in 0 until contours.size().toInt()) {
                val contour = contours[i.toLong()]
                try {
                    if (contourArea(contour) < minArea) continue

                    val acceptedContour = MatVector(1)
                    val hierarchy = Mat()
                    try {
                        acceptedContour.put(0, contour)
                        drawContours(
                            cleanedMask,
                            acceptedContour,
                            -1,
                            Scalar(255.0, 255.0, 255.0, 0.0),
                            FILLED,
                            LINE_8,
                            hierarchy,
                            Int.MAX_VALUE,
                            Point(0, 0)
                        )
                    } finally {
                        hierarchy.release()
                        acceptedContour.close()
                    }
                } finally {
                    contour.release()
                }
            }
        } finally {
            maskForContours.release()
            contours.close()
        }

        return cleanedMask
    }

    // Finds all contours in the skeleton image and filters out short fragments.
    // Only long contours (actual road centerlines) are kept and merged into a
    // single continuous contour list.
    fun mergeRoadContours(skel: Mat): Mat {
        // 8.Road contour
        // Find contours of the red line
        val contours = MatVector()
        val skelForContours = skel.clone()

        // Filter: keep meaningful contour fragments. Real camera images can split a road into several shorter
        // contours, so the threshold must not be fixed to only very long synthetic lines.
        val roadContours = MatVector()
        try {
            findContours(skelForContours, contours, RETR_EXTERNAL, CHAIN_APPROX_NONE)

            for (i in 0 until contours.size().toInt()) {
                val c = contours[i.toLong()]
                try {
                    if (c.rows() > Constants.ROAD_DETECTION_MIN_CONTOUR_ROWS) {
                        roadContours.push_back(c)
                    }
                } finally {
                    c.release()
                }
            }

            // If nothing passed the filter → stop
            if (roadContours.size() == 0L) {
                throw IllegalStateException("No road contour found")
            }

            // Merge all remaining road contours
            val merged = Mat()
            vconcat(roadContours, merged)
            return merged
        } finally {
            roadContours.close()
            skelForContours.release()
            contours.close()
        }
    }

    // Reduces the road shape to a one‑pixel‑wide centerline using the
    // Zhang‑Suen thinning algorithm (THINNING_ZHANGSUEN).
    fun skeletonize(mask: Mat): Mat {
        val skel = Mat()
        thinning(mask, skel, THINNING_ZHANGSUEN)
        showProcessingStep("09 Skeleton Image", skel)
        return skel
    }

    // Converts the polyline pixel coordinates into real‑world centimeters using
    // the previously computed scaling factors scaleX and scaleY.
    fun convertToWorld(poly: Mat, scaleX: Double, scaleY: Double): List<RoadPoint> {
        val points = mutableListOf<RoadPoint>()

        for (i in 0 until poly.rows()) {
            val ptr = poly.ptr(i)
            val xPixel = ptr.getInt(0)
            val yPixel = ptr.getInt(4)
            points.add(RoadPoint(xPixel * scaleX, yPixel * scaleY))
        }

        return sortPolyline(points.toMutableList())
    }

    /**
     * Checks whether a pixel in the skeleton image belongs to the detected road centerline.
     *
     * Arguments:
     * - skel: One-channel skeleton image produced by thinning the red road mask.
     * - x: Pixel x-coordinate to check.
     * - y: Pixel y-coordinate to check.
     *
     * Returns:
     * - true when the coordinate is inside the image and the skeleton pixel is non-zero.
     * - false for out-of-bounds coordinates or background pixels.
     *
     * Behavior:
     * - Treats any non-zero skeleton value as a road pixel.
     * - Performs bounds checks first so neighbor scanning can safely call this for surrounding pixels.
     */
    private fun isRoadPixel(skel: Mat, x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x >= skel.cols() || y >= skel.rows()) return false
        return skel.ptr(y).get(x.toLong()).toInt() and 0xFF > 0
    }

    /**
     * Finds all neighboring road pixels around one skeleton pixel.
     *
     * Arguments:
     * - skel: One-channel skeleton image where road pixels are non-zero.
     * - pixel: Center pixel whose eight surrounding neighbors should be inspected.
     *
     * Returns:
     * - A list of SkeletonPixel values for all connected road pixels in the 8-neighborhood.
     *
     * Behavior:
     * - Checks horizontal, vertical, and diagonal neighbors.
     * - Uses isRoadPixel for bounds handling and non-zero pixel detection.
     * - The returned list size is used as the graph degree of the skeleton pixel.
     */
    private fun roadNeighbors(skel: Mat, pixel: SkeletonPixel): List<SkeletonPixel> {
        val neighbors = mutableListOf<SkeletonPixel>()

        for (dy in -1..1) {
            for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nextX = pixel.x + dx
                val nextY = pixel.y + dy
                if (isRoadPixel(skel, nextX, nextY)) {
                    neighbors.add(SkeletonPixel(nextX, nextY))
                }
            }
        }

        return neighbors
    }

    /**
     * Creates a direction-independent key for one skeleton edge between two neighboring pixels.
     *
     * Arguments:
     * - first: First endpoint of the pixel-level edge.
     * - second: Second endpoint of the pixel-level edge.
     * - imageWidth: Width of the skeleton image, used to convert x/y pixels into unique linear ids.
     *
     * Returns:
     * - A Long key that is identical for (A, B) and (B, A).
     *
     * Behavior:
     * - Converts both pixels to linear ids.
     * - Stores the smaller id in the upper part and the larger id in the lower part of the key.
     * - This prevents the segment walker from traversing the same skeleton edge twice.
     */
    private fun roadEdgeKey(first: SkeletonPixel, second: SkeletonPixel, imageWidth: Int): Long {
        val firstId = first.y.toLong() * imageWidth + first.x
        val secondId = second.y.toLong() * imageWidth + second.x
        val minId = minOf(firstId, secondId)
        val maxId = maxOf(firstId, secondId)
        return (minId shl 32) or maxId
    }

    /**
     * Simplifies one detected road segment while preserving its visible shape.
     *
     * Arguments:
     * - points: Ordered points of one road segment in real-world centimeters.
     * - epsilon: Maximum allowed distance in centimeters between the original curve and the simplified line.
     *
     * Returns:
     * - A reduced point list for the same segment.
     *
     * Behavior:
     * - Uses a Douglas-Peucker-style recursive simplification.
     * - Keeps endpoints and only adds intermediate points when the segment bends more than epsilon.
     * - This avoids creating hundreds of graph points while still keeping curves recognizable.
     */
    private fun simplifyRoadSegment(
        points: List<RoadPoint>,
        epsilon: Double = Constants.ROAD_DETECTION_SEGMENT_SIMPLIFICATION_EPSILON_CM
    ): List<RoadPoint> {
        if (points.size <= 2) return points

        val start = points.first()
        val end = points.last()
        val dx = end.x - start.x
        val dy = end.y - start.y
        val lengthSquared = dx * dx + dy * dy

        var maxDistance = 0.0
        var maxIndex = 0

        for (i in 1 until points.lastIndex) {
            val point = points[i]
            val distance = if (lengthSquared == 0.0) {
                val pointDx = point.x - start.x
                val pointDy = point.y - start.y
                sqrt(pointDx * pointDx + pointDy * pointDy)
            } else {
                abs(dy * point.x - dx * point.y + end.x * start.y - end.y * start.x) /
                    sqrt(lengthSquared)
            }

            if (distance > maxDistance) {
                maxDistance = distance
                maxIndex = i
            }
        }

        if (maxDistance <= epsilon) return listOf(start, end)

        val left = simplifyRoadSegment(points.subList(0, maxIndex + 1), epsilon)
        val right = simplifyRoadSegment(points.subList(maxIndex, points.size), epsilon)
        return left.dropLast(1) + right
    }

    /**
     * Adds short bridge segments between broken road ends that point toward each other.
     *
     * Arguments:
     * - segments: Detected road segments in world/table coordinates.
     * - maxGapDistance: Maximum bridge length in centimeters.
     * - maxForwardAngleDegrees: Search cone angle at the current endpoint.
     * - maxDirectionMismatchDegrees: Maximum mismatch for the candidate endpoint facing back.
     *
     * Returns:
     * - Original segments plus extra two-point bridge segments for accepted gaps.
     *
     * Behavior:
     * - Only endpoints that occur once are considered. This avoids bridging from real crossings, where several
     *   segments share the same endpoint.
     * - A gap is accepted when both segment ends face each other within the configured angles.
     * - Each endpoint can be used in at most one bridge; the closest and best-aligned candidate wins.
     */
    fun bridgeSegmentGaps(
        segments: List<List<RoadPoint>>,
        maxGapDistance: Double = Constants.ROAD_DETECTION_MAX_GAP_DISTANCE_CM,
        maxForwardAngleDegrees: Double = Constants.ROAD_DETECTION_MAX_FORWARD_ANGLE_DEGREES,
        maxDirectionMismatchDegrees: Double = Constants.ROAD_DETECTION_MAX_DIRECTION_MISMATCH_DEGREES
    ): List<List<RoadPoint>> {
        if (maxGapDistance <= 0.0) return segments
        if (segments.isEmpty()) return segments

        val endpoints = segmentEndpoints(segments)
        val endpointCounts = endpoints
            .groupingBy { endpointKey(it.point) }
            .eachCount()
        val deadEnds = endpoints.filter { endpointCounts[endpointKey(it.point)] == 1 }
        val maxDistanceSquared = maxGapDistance * maxGapDistance
        val minForwardDot = cos(maxForwardAngleDegrees.toRadians())
        val minDirectionDot = cos(maxDirectionMismatchDegrees.toRadians())

        val candidates = mutableListOf<GapCandidate>()
        for (firstIndex in deadEnds.indices) {
            for (secondIndex in firstIndex + 1 until deadEnds.size) {
                val first = deadEnds[firstIndex]
                val second = deadEnds[secondIndex]
                if (first.segmentIndex == second.segmentIndex) continue
                if (first.point.elevation != second.point.elevation) continue

                val dx = second.point.x - first.point.x
                val dy = second.point.y - first.point.y
                val distanceSquared = dx * dx + dy * dy
                if (distanceSquared > maxDistanceSquared) continue

                val distance = sqrt(distanceSquared)
                if (distance == 0.0) continue

                val directionToSecondX = dx / distance
                val directionToSecondY = dy / distance
                val firstForwardDot = first.directionX * directionToSecondX + first.directionY * directionToSecondY
                val secondForwardDot = second.directionX * -directionToSecondX + second.directionY * -directionToSecondY

                if (firstForwardDot < minForwardDot || secondForwardDot < minDirectionDot) continue

                val firstAnglePenalty = acos(firstForwardDot.coerceIn(-1.0, 1.0))
                val secondAnglePenalty = acos(secondForwardDot.coerceIn(-1.0, 1.0))
                candidates.add(GapCandidate(first, second, distance + firstAnglePenalty + secondAnglePenalty))
            }
        }

        val usedEndpoints = mutableSetOf<Pair<Int, Boolean>>()
        val bridgeSegments = mutableListOf<List<RoadPoint>>()

        candidates
            .sortedBy { it.score }
            .forEach { candidate ->
                val firstKey = candidate.first.segmentIndex to candidate.first.isStart
                val secondKey = candidate.second.segmentIndex to candidate.second.isStart
                if (firstKey in usedEndpoints || secondKey in usedEndpoints) return@forEach

                usedEndpoints.add(firstKey)
                usedEndpoints.add(secondKey)
                bridgeSegments.add(listOf(candidate.first.point, candidate.second.point))
            }

        return segments + bridgeSegments
    }

    private fun segmentEndpoints(segments: List<List<RoadPoint>>): List<RoadEndpoint> {
        val endpoints = mutableListOf<RoadEndpoint>()

        segments.forEachIndexed { segmentIndex, segment ->
            if (segment.size < 2) return@forEachIndexed

            val start = segment.first()
            val afterStart = endpointDirectionSamplePoint(segment, fromStart = true)
            normalizedDirection(afterStart, start)?.let { direction ->
                endpoints.add(RoadEndpoint(segmentIndex, true, start, direction.first, direction.second))
            }

            val end = segment.last()
            val beforeEnd = endpointDirectionSamplePoint(segment, fromStart = false)
            normalizedDirection(beforeEnd, end)?.let { direction ->
                endpoints.add(RoadEndpoint(segmentIndex, false, end, direction.first, direction.second))
            }
        }

        return endpoints
    }

    private fun endpointDirectionSamplePoint(segment: List<RoadPoint>, fromStart: Boolean): RoadPoint {
        val targetDistance = Constants.ROAD_DETECTION_ENDPOINT_DIRECTION_SAMPLE_DISTANCE_CM
        val endpoint = if (fromStart) segment.first() else segment.last()
        val indices = if (fromStart) 1..segment.lastIndex else (segment.lastIndex - 1 downTo 0)

        var fallback = segment[if (fromStart) 1 else segment.lastIndex - 1]
        for (index in indices) {
            val candidate = segment[index]
            fallback = candidate
            if (endpoint.distanceTo(candidate) >= targetDistance) {
                return candidate
            }
        }

        return fallback
    }

    private fun normalizedDirection(from: RoadPoint, to: RoadPoint): Pair<Double, Double>? {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val length = sqrt(dx * dx + dy * dy)
        if (length == 0.0) return null
        return Pair(dx / length, dy / length)
    }

    private fun endpointKey(point: RoadPoint): Pair<Int, Int> {
        return Pair((point.x * 1000).toInt(), (point.y * 1000).toInt())
    }

    /**
     * Creates a stable grouping key for a road endpoint including its elevation.
     *
     * Arguments:
     * - point: Endpoint in world/table coordinates.
     *
     * Returns:
     * - A quantized x/y/elevation key.
     *
     * Behavior:
     * - Uses millimeter-like x/y quantization to match existing endpoint grouping behavior.
     * - Includes elevation so overlapping roads on different levels are not treated as the same endpoint.
     */
    private fun endpointElevationKey(point: RoadPoint): Triple<Int, Int, Int> {
        return Triple((point.x * 1000).toInt(), (point.y * 1000).toInt(), point.elevation)
    }

    private fun Double.toRadians(): Double {
        return this / 180.0 * PI
    }

    /**
     * Extracts graph-ready road segments for exactly one elevation level.
     *
     * Arguments:
     * - highResTable: Cropped table image in high-resolution BGR coordinates, used for debug visualization.
     * - highResHsvTable: HSV version of [highResTable], precomputed by the caller for reuse.
     * - highResScaleX: Conversion factor from high-resolution image pixels to centimeters on the x-axis.
     * - highResScaleY: Conversion factor from high-resolution image pixels to centimeters on the y-axis.
     * - resolutionFactor: Image upscaling factor used before color segmentation.
     * - elevation: Road level to extract.
     *
     * Returns:
     * - Ordered road segments for the requested elevation. Each point stores the same elevation.
     *
     * Behavior:
     * - Builds the binary mask for the requested level from the shared HSV image.
     * - Skeletonizes the mask and treats skeleton pixels with degree != 2 as graph nodes.
     * - Walks between graph nodes through degree-2 pixels to produce individual road segments.
     * - Simplifies each segment and bridges small same-level gaps before returning.
     */
    private fun detectRoadSegmentsForElevation(
        highResTable: Mat,
        highResHsvTable: Mat,
        highResScaleX: Double,
        highResScaleY: Double,
        elevation: Int
    ): List<List<RoadPoint>> {
        val resolutionFactor = 1.0
        val roadMask = extractRoadMaskFromHsv(highResHsvTable, elevation, resolutionFactor)
        try {
            if (countNonZero(roadMask) == 0) return emptyList()

            val skelImage = skeletonize(roadMask)
            try {
                val nodes = mutableSetOf<SkeletonPixel>()
                val visitedEdges = mutableSetOf<Long>()

                // A normal centerline pixel has exactly two neighbors. Anything else is structurally important:
                // a dead end, a crossing, or a branch point that must become a graph node.
                for (y in 0 until skelImage.rows()) {
                    for (x in 0 until skelImage.cols()) {
                        if (!isRoadPixel(skelImage, x, y)) continue
                        val pixel = SkeletonPixel(x, y)
                        val degree = roadNeighbors(skelImage, pixel).size
                        if (degree != 2) {
                            nodes.add(pixel)
                        }
                    }
                }

                // Closed loops have no endpoints or branches, therefore every pixel has degree 2.
                // In that rare case, the older polyline extraction is used as a fallback.
                if (nodes.isEmpty()) {
                    val mergedAllRoad = mergeRoadContours(skelImage)
                    val polyline = Mat()
                    try {
                        approxPolyDP(mergedAllRoad, polyline, Constants.ROAD_DETECTION_LOOP_APPROX_EPSILON, false)
                        draw_polyline_for_visualization(highResTable, polyline)
                        return listOf(
                            convertToWorld(polyline, highResScaleX, highResScaleY).map { it.copy(elevation = elevation) }
                        )
                    } finally {
                        polyline.release()
                        mergedAllRoad.release()
                    }
                }

                val segments = mutableListOf<List<RoadPoint>>()

                // Start at each graph node and follow every unvisited outgoing pixel edge until another graph node
                // is reached. The collected pixel path is one logical road segment.
                for (node in nodes) {
                    for (neighbor in roadNeighbors(skelImage, node)) {
                        val firstEdgeKey = roadEdgeKey(node, neighbor, skelImage.cols())
                        if (!visitedEdges.add(firstEdgeKey)) continue

                        val pixelPath = mutableListOf(node, neighbor)
                        var previous = node
                        var current = neighbor

                        while (current !in nodes) {
                            val next = roadNeighbors(skelImage, current).firstOrNull { it != previous } ?: break
                            visitedEdges.add(roadEdgeKey(current, next, skelImage.cols()))
                            pixelPath.add(next)
                            previous = current
                            current = next
                        }

                        // Convert from image pixels into centimeters before simplification, because the Graph model
                        // works in world/table coordinates rather than raw image coordinates.
                        if (pixelPath.size >= 2) {
                            val worldPath = pixelPath.map {
                                RoadPoint(it.x * highResScaleX, it.y * highResScaleY, elevation)
                            }
                            val simplified = simplifyRoadSegment(worldPath)
                            segments.add(simplified)
                        }
                    }
                }

                return segments
            } finally {
                skelImage.release()
            }
        } finally {
            roadMask.release()
        }
    }

    /**
     * Adds transition segments between matching road ends on neighboring elevation levels.
     *
     * Arguments:
     * - segments: Detected road segments from all supported elevation levels.
     * - maxGapDistance: Maximum allowed transition length in centimeters.
     * - maxForwardAngleDegrees: Search cone angle at the first endpoint.
     * - maxDirectionMismatchDegrees: Maximum mismatch for the second endpoint facing back.
     *
     * Returns:
     * - Original segments plus two-point transition segments between neighboring levels.
     *
     * Behavior:
     * - Considers only endpoints that occur once, so normal crossings and branches are ignored.
     * - Connects only neighboring elevation levels, for example 0 to 1 or 1 to 2.
     * - Scores candidates by distance and angle, then assigns each endpoint to at most one transition.
     */
    fun connectElevationTransitions(
        segments: List<List<RoadPoint>>,
        maxGapDistance: Double = Constants.ROAD_DETECTION_MAX_ELEVATION_TRANSITION_DISTANCE_CM,
        maxForwardAngleDegrees: Double = Constants.ROAD_DETECTION_MAX_ELEVATION_TRANSITION_FORWARD_ANGLE_DEGREES,
        maxDirectionMismatchDegrees: Double = Constants.ROAD_DETECTION_MAX_ELEVATION_TRANSITION_DIRECTION_MISMATCH_DEGREES
    ): List<List<RoadPoint>> {
        if (maxGapDistance <= 0.0 || segments.isEmpty()) return segments

        val endpoints = segmentEndpoints(segments)
        val endpointCounts = endpoints
            .groupingBy { endpointElevationKey(it.point) }
            .eachCount()
        val deadEnds = endpoints.filter { endpointCounts[endpointElevationKey(it.point)] == 1 }
        val maxDistanceSquared = maxGapDistance * maxGapDistance
        val minForwardDot = cos(maxForwardAngleDegrees.toRadians())
        val minDirectionDot = cos(maxDirectionMismatchDegrees.toRadians())

        val candidates = mutableListOf<GapCandidate>()
        for (firstIndex in deadEnds.indices) {
            for (secondIndex in firstIndex + 1 until deadEnds.size) {
                val first = deadEnds[firstIndex]
                val second = deadEnds[secondIndex]
                if (first.segmentIndex == second.segmentIndex) continue
                if (first.point.elevation == second.point.elevation) continue
                if (abs(first.point.elevation - second.point.elevation) != 1) continue

                val dx = second.point.x - first.point.x
                val dy = second.point.y - first.point.y
                val distanceSquared = dx * dx + dy * dy
                if (distanceSquared > maxDistanceSquared) continue

                val distance = sqrt(distanceSquared)
                if (distance == 0.0) {
                    candidates.add(GapCandidate(first, second, 0.0))
                    continue
                }

                val directionToSecondX = dx / distance
                val directionToSecondY = dy / distance
                val firstForwardDot = first.directionX * directionToSecondX + first.directionY * directionToSecondY
                val secondForwardDot = second.directionX * -directionToSecondX + second.directionY * -directionToSecondY

                if (firstForwardDot < minForwardDot || secondForwardDot < minDirectionDot) continue

                val firstAnglePenalty = acos(firstForwardDot.coerceIn(-1.0, 1.0))
                val secondAnglePenalty = acos(secondForwardDot.coerceIn(-1.0, 1.0))
                candidates.add(GapCandidate(first, second, distance + firstAnglePenalty + secondAnglePenalty))
            }
        }

        val usedEndpoints = mutableSetOf<Pair<Int, Boolean>>()
        val transitionSegments = mutableListOf<List<RoadPoint>>()

        candidates.sort()
        for (candidate in candidates) {
            val firstKey = candidate.first.segmentIndex to candidate.first.isStart
            val secondKey = candidate.second.segmentIndex to candidate.second.isStart
            if (firstKey in usedEndpoints || secondKey in usedEndpoints) continue

            usedEndpoints.add(firstKey)
            usedEndpoints.add(secondKey)
            transitionSegments.add(listOf(candidate.first.point, candidate.second.point))
        }

        return segments + transitionSegments
    }

    /**
     * Reconnects same-level road ends only when another elevation visibly passes through the gap.
     *
     * This handles lower roads that disappear below a bridge without increasing the general same-level gap
     * distance. The longer bridge is accepted only when the candidate gap is aligned and a segment on a
     * different elevation crosses or nearly touches the gap line.
     */
    fun connectSameElevationGapsAcrossOccluders(
        segments: List<List<RoadPoint>>,
        maxGapDistance: Double = Constants.ROAD_DETECTION_MAX_OCCLUDED_GAP_DISTANCE_CM,
        maxForwardAngleDegrees: Double = Constants.ROAD_DETECTION_MAX_OCCLUDED_GAP_FORWARD_ANGLE_DEGREES,
        maxDirectionMismatchDegrees: Double = Constants.ROAD_DETECTION_MAX_OCCLUDED_GAP_DIRECTION_MISMATCH_DEGREES,
        maxLateralOffset: Double = Constants.ROAD_DETECTION_MAX_OCCLUDED_GAP_LATERAL_OFFSET_CM,
        shortGapDistance: Double = Constants.ROAD_DETECTION_SHORT_OCCLUDED_GAP_DISTANCE_CM,
        shortGapForwardAngleDegrees: Double = Constants.ROAD_DETECTION_SHORT_OCCLUDED_GAP_FORWARD_ANGLE_DEGREES,
        shortGapDirectionMismatchDegrees: Double = Constants.ROAD_DETECTION_SHORT_OCCLUDED_GAP_DIRECTION_MISMATCH_DEGREES,
        shortGapLateralOffset: Double = Constants.ROAD_DETECTION_SHORT_OCCLUDED_GAP_LATERAL_OFFSET_CM,
        occludingSegmentDistance: Double = Constants.ROAD_DETECTION_OCCLUDING_SEGMENT_DISTANCE_CM
    ): List<List<RoadPoint>> {
        if (maxGapDistance <= 0.0 || segments.isEmpty()) return segments

        val endpoints = segmentEndpoints(segments)
        val endpointCounts = endpoints
            .groupingBy { endpointElevationKey(it.point) }
            .eachCount()
        val deadEnds = endpoints.filter { endpointCounts[endpointElevationKey(it.point)] == 1 }
        val maxDistanceSquared = maxGapDistance * maxGapDistance

        occludedBridgeDebug {
            "[BridgeDebug] start segments=${segments.size} endpoints=${endpoints.size} deadEnds=${deadEnds.size} " +
                "maxDistance=${maxGapDistance.formatCm()} forwardAngle<=${maxForwardAngleDegrees.formatDeg()} " +
                "directionMismatch<=${maxDirectionMismatchDegrees.formatDeg()} lateralOffset<=${maxLateralOffset.formatCm()} " +
                "shortGap<=${shortGapDistance.formatCm()} shortForwardAngle<=${shortGapForwardAngleDegrees.formatDeg()} " +
                "shortDirectionMismatch<=${shortGapDirectionMismatchDegrees.formatDeg()} " +
                "shortLateralOffset<=${shortGapLateralOffset.formatCm()} " +
                "occluderDistance<=${occludingSegmentDistance.formatCm()}"
        }

        val candidates = mutableListOf<GapCandidate>()
        for (firstIndex in deadEnds.indices) {
            for (secondIndex in firstIndex + 1 until deadEnds.size) {
                val first = deadEnds[firstIndex]
                val second = deadEnds[secondIndex]
                if (first.segmentIndex == second.segmentIndex) continue
                if (first.point.elevation != second.point.elevation) continue

                val dx = second.point.x - first.point.x
                val dy = second.point.y - first.point.y
                val distanceSquared = dx * dx + dy * dy
                val distance = sqrt(distanceSquared)
                if (distanceSquared > maxDistanceSquared) {
                    occludedBridgeCandidateDebug(
                        first = first,
                        second = second,
                        distance = distance,
                        reason = "distance ${distance.formatCm()} > max ${maxGapDistance.formatCm()}"
                    )
                    continue
                }

                if (distance == 0.0) {
                    occludedBridgeCandidateDebug(
                        first = first,
                        second = second,
                        distance = distance,
                        reason = "same point / zero distance"
                    )
                    continue
                }

                val directionToSecondX = dx / distance
                val directionToSecondY = dy / distance
                val firstForwardDot = first.directionX * directionToSecondX + first.directionY * directionToSecondY
                val secondForwardDot = second.directionX * -directionToSecondX + second.directionY * -directionToSecondY
                val firstForwardAngle = dotToDegrees(firstForwardDot)
                val secondForwardAngle = dotToDegrees(secondForwardDot)
                val firstLateralOffset = distance * sqrt(1.0 - firstForwardDot.coerceIn(-1.0, 1.0).let { it * it })
                val secondLateralOffset = distance * sqrt(1.0 - secondForwardDot.coerceIn(-1.0, 1.0).let { it * it })
                val candidateLateralOffset = maxOf(firstLateralOffset, secondLateralOffset)
                val isShortGap = distance <= shortGapDistance
                val allowedForwardAngleDegrees =
                    if (isShortGap) shortGapForwardAngleDegrees else maxForwardAngleDegrees
                val allowedForwardDot = cos(allowedForwardAngleDegrees.toRadians())
                val allowedDirectionMismatchDegrees =
                    if (isShortGap) shortGapDirectionMismatchDegrees else maxDirectionMismatchDegrees
                val allowedDirectionMismatchDot = cos(allowedDirectionMismatchDegrees.toRadians())
                val allowedLateralOffset = if (isShortGap) shortGapLateralOffset else maxLateralOffset
                if (firstForwardDot < allowedForwardDot) {
                    occludedBridgeCandidateDebug(
                        first = first,
                        second = second,
                        distance = distance,
                        firstAngle = firstForwardAngle,
                        secondAngle = secondForwardAngle,
                        lateralOffset = candidateLateralOffset,
                        reason = "first end not forward enough: " +
                            "${firstForwardAngle.formatDeg()} > ${allowedForwardAngleDegrees.formatDeg()}" +
                            if (isShortGap) " (short gap)" else ""
                    )
                    continue
                }
                if (secondForwardDot < allowedDirectionMismatchDot) {
                    occludedBridgeCandidateDebug(
                        first = first,
                        second = second,
                        distance = distance,
                        firstAngle = firstForwardAngle,
                        secondAngle = secondForwardAngle,
                        lateralOffset = candidateLateralOffset,
                        reason = "second end does not face back enough: " +
                            "${secondForwardAngle.formatDeg()} > ${allowedDirectionMismatchDegrees.formatDeg()}" +
                            if (isShortGap) " (short gap)" else ""
                    )
                    continue
                }
                if (candidateLateralOffset > allowedLateralOffset) {
                    occludedBridgeCandidateDebug(
                        first = first,
                        second = second,
                        distance = distance,
                        firstAngle = firstForwardAngle,
                        secondAngle = secondForwardAngle,
                        lateralOffset = candidateLateralOffset,
                        reason = "too much lateral offset: " +
                            "${candidateLateralOffset.formatCm()} > ${allowedLateralOffset.formatCm()}" +
                            if (isShortGap) " (short gap)" else ""
                    )
                    continue
                }

                val nearestOccluderDistance = nearestDifferentElevationOccluderDistance(first.point, second.point, segments)
                if (nearestOccluderDistance == null) {
                    occludedBridgeCandidateDebug(
                        first = first,
                        second = second,
                        distance = distance,
                        firstAngle = firstForwardAngle,
                        secondAngle = secondForwardAngle,
                        lateralOffset = candidateLateralOffset,
                        reason = "no different-elevation segment between/near candidate line"
                    )
                    continue
                }
                if (nearestOccluderDistance > occludingSegmentDistance) {
                    occludedBridgeCandidateDebug(
                        first = first,
                        second = second,
                        distance = distance,
                        firstAngle = firstForwardAngle,
                        secondAngle = secondForwardAngle,
                        lateralOffset = candidateLateralOffset,
                        occluderDistance = nearestOccluderDistance,
                        reason = "nearest different-elevation segment too far from candidate line: " +
                            "${nearestOccluderDistance.formatCm()} > ${occludingSegmentDistance.formatCm()}"
                    )
                    continue
                }

                val firstAnglePenalty = acos(firstForwardDot.coerceIn(-1.0, 1.0))
                val secondAnglePenalty = acos(secondForwardDot.coerceIn(-1.0, 1.0))
                val maxAnglePenalty = maxOf(firstAnglePenalty, secondAnglePenalty)
                val straightnessFirstScore =
                    candidateLateralOffset * 10_000.0 +
                        maxAnglePenalty * 1_000.0 +
                        (firstAnglePenalty + secondAnglePenalty) * 100.0
                val score = straightnessFirstScore + distance
                occludedBridgeCandidateDebug(
                    first = first,
                    second = second,
                    distance = distance,
                    firstAngle = firstForwardAngle,
                    secondAngle = secondForwardAngle,
                    lateralOffset = candidateLateralOffset,
                    occluderDistance = nearestOccluderDistance,
                    score = score,
                    reason = "accepted candidate"
                )
                candidates.add(GapCandidate(first, second, score))
            }
        }

        val usedEndpoints = mutableSetOf<Pair<Int, Boolean>>()
        val bridgeSegments = mutableListOf<List<RoadPoint>>()

        candidates.sort()
        for (candidate in candidates) {
            val firstKey = candidate.first.segmentIndex to candidate.first.isStart
            val secondKey = candidate.second.segmentIndex to candidate.second.isStart
            if (firstKey in usedEndpoints || secondKey in usedEndpoints) {
                occludedBridgeCandidateDebug(
                    first = candidate.first,
                    second = candidate.second,
                    distance = candidate.first.point.distanceTo(candidate.second.point),
                    score = candidate.score,
                    reason = "skipped because one endpoint was already used by better candidate"
                )
                continue
            }

            usedEndpoints.add(firstKey)
            usedEndpoints.add(secondKey)
            bridgeSegments.add(listOf(candidate.first.point, candidate.second.point))
            occludedBridgeCandidateDebug(
                first = candidate.first,
                second = candidate.second,
                distance = candidate.first.point.distanceTo(candidate.second.point),
                score = candidate.score,
                reason = "selected bridge connection"
            )
        }

        occludedBridgeDebug {
            "[BridgeDebug] result candidates=${candidates.size} selected=${bridgeSegments.size} " +
                "segmentsAfter=${segments.size + bridgeSegments.size}"
        }

        return segments + bridgeSegments
    }

    private fun nearestDifferentElevationOccluderDistance(
        first: RoadPoint,
        second: RoadPoint,
        segments: List<List<RoadPoint>>
    ): Double? {
        var nearestDistance: Double? = null

        segments.forEach { segment ->
            segment.zipWithNext().forEach { (occluderStart, occluderEnd) ->
                if (occluderStart.elevation == first.elevation || occluderEnd.elevation == first.elevation) {
                    return@forEach
                }

                val distance = segmentDistance(first, second, occluderStart, occluderEnd)
                if (nearestDistance == null || distance < nearestDistance!!) {
                    nearestDistance = distance
                }
            }
        }

        return nearestDistance
    }

    private fun occludedBridgeDebug(message: () -> String) {
        if (Constants.DEBUG_SIMULATION && Constants.ROAD_DETECTION_DEBUG_OCCLUDED_BRIDGES) {
            println(message())
        }
    }

    private fun occludedBridgeCandidateDebug(
        first: RoadEndpoint,
        second: RoadEndpoint,
        distance: Double,
        firstAngle: Double? = null,
        secondAngle: Double? = null,
        lateralOffset: Double? = null,
        occluderDistance: Double? = null,
        score: Double? = null,
        reason: String
    ) {
        occludedBridgeDebug {
            buildString {
                append("[BridgeDebug] ")
                append(reason)
                append(" | first=")
                append(first.debugLabel())
                append(" second=")
                append(second.debugLabel())
                append(" distance=")
                append(distance.formatCm())
                if (firstAngle != null) {
                    append(" firstAngle=")
                    append(firstAngle.formatDeg())
                }
                if (secondAngle != null) {
                    append(" secondAngle=")
                    append(secondAngle.formatDeg())
                }
                if (lateralOffset != null) {
                    append(" lateralOffset=")
                    append(lateralOffset.formatCm())
                }
                if (occluderDistance != null) {
                    append(" occluderDistance=")
                    append(occluderDistance.formatCm())
                }
                if (score != null) {
                    append(" score=")
                    append(String.format(Locale.US, "%.2f", score))
                }
            }
        }
    }

    private fun RoadEndpoint.debugLabel(): String {
        val endpointSide = if (isStart) "start" else "end"
        return "seg=$segmentIndex/$endpointSide/e=${point.elevation}@(${point.x.formatNumber()},${point.y.formatNumber()})"
    }

    private fun RoadPoint.distanceTo(other: RoadPoint): Double {
        val dx = other.x - x
        val dy = other.y - y
        return sqrt(dx * dx + dy * dy)
    }

    private fun dotToDegrees(dot: Double): Double {
        return acos(dot.coerceIn(-1.0, 1.0)) / PI * 180.0
    }

    private fun Double.formatCm(): String = "${formatNumber()}cm"

    private fun Double.formatDeg(): String = "${formatNumber()}deg"

    private fun Double.formatNumber(): String = String.format(Locale.US, "%.2f", this)

    private fun segmentDistance(
        firstStart: RoadPoint,
        firstEnd: RoadPoint,
        secondStart: RoadPoint,
        secondEnd: RoadPoint
    ): Double {
        if (segmentsIntersect(firstStart, firstEnd, secondStart, secondEnd)) return 0.0
        return minOf(
            pointToSegmentDistance(firstStart, secondStart, secondEnd),
            pointToSegmentDistance(firstEnd, secondStart, secondEnd),
            pointToSegmentDistance(secondStart, firstStart, firstEnd),
            pointToSegmentDistance(secondEnd, firstStart, firstEnd)
        )
    }

    private fun segmentsIntersect(
        firstStart: RoadPoint,
        firstEnd: RoadPoint,
        secondStart: RoadPoint,
        secondEnd: RoadPoint
    ): Boolean {
        fun orientation(a: RoadPoint, b: RoadPoint, c: RoadPoint): Double {
            return (b.y - a.y) * (c.x - b.x) - (b.x - a.x) * (c.y - b.y)
        }

        val firstOrientation = orientation(firstStart, firstEnd, secondStart)
        val secondOrientation = orientation(firstStart, firstEnd, secondEnd)
        val thirdOrientation = orientation(secondStart, secondEnd, firstStart)
        val fourthOrientation = orientation(secondStart, secondEnd, firstEnd)

        return firstOrientation * secondOrientation < 0.0 && thirdOrientation * fourthOrientation < 0.0
    }

    private fun pointToSegmentDistance(point: RoadPoint, segmentStart: RoadPoint, segmentEnd: RoadPoint): Double {
        val segmentDx = segmentEnd.x - segmentStart.x
        val segmentDy = segmentEnd.y - segmentStart.y
        val lengthSquared = segmentDx * segmentDx + segmentDy * segmentDy
        if (lengthSquared == 0.0) {
            val dx = point.x - segmentStart.x
            val dy = point.y - segmentStart.y
            return sqrt(dx * dx + dy * dy)
        }

        val projection = (
            (point.x - segmentStart.x) * segmentDx +
                (point.y - segmentStart.y) * segmentDy
            ) / lengthSquared
        val clampedProjection = projection.coerceIn(0.0, 1.0)
        val closestX = segmentStart.x + clampedProjection * segmentDx
        val closestY = segmentStart.y + clampedProjection * segmentDy
        val dx = point.x - closestX
        val dy = point.y - closestY
        return sqrt(dx * dx + dy * dy)
    }

    private fun stabilizeLevelZeroSegmentsAtTableEdges(
        segments: List<List<RoadPoint>>
    ): List<List<RoadPoint>> {
        if (Constants.ROAD_DETECTION_EDGE_CORRECTION_PADDING_CM <= 0.0) return segments

        val correctionAnchors = mutableListOf<EdgeCorrectionAnchor>()
        val stabilizedSegments = segments.mapIndexed { segmentIndex, segment ->
            if (segment.size < 2 || segment.any { it.elevation != 0 }) {
                segment
            } else {
                stabilizeLevelZeroSegmentAtTableEdges(segmentIndex, segment, correctionAnchors)
            }
        }

        return removeAttachedParallelEdgeArtifacts(stabilizedSegments, correctionAnchors)
    }

    private fun stabilizeLevelZeroSegmentAtTableEdges(
        segmentIndex: Int,
        segment: List<RoadPoint>,
        correctionAnchors: MutableList<EdgeCorrectionAnchor>
    ): List<RoadPoint> {
        val startCorrected = stabilizeLevelZeroSegmentEndpointAtTableEdge(
            segmentIndex = segmentIndex,
            segment = segment,
            fromStart = true,
            correctionAnchors = correctionAnchors
        )
        return stabilizeLevelZeroSegmentEndpointAtTableEdge(
            segmentIndex = segmentIndex,
            segment = startCorrected,
            fromStart = false,
            correctionAnchors = correctionAnchors
        )
    }

    private fun stabilizeLevelZeroSegmentEndpointAtTableEdge(
        segmentIndex: Int,
        segment: List<RoadPoint>,
        fromStart: Boolean,
        correctionAnchors: MutableList<EdgeCorrectionAnchor>
    ): List<RoadPoint> {
        val endpointIndex = if (fromStart) 0 else segment.lastIndex
        val endpoint = segment[endpointIndex]
        val edge = nearestTableEdge(endpoint)
        if (!isInEdgeCorrectionBand(endpoint, edge)) return segment

        val sampleIndex = edgeDirectionSampleIndex(segment, fromStart, edge)
        if (sampleIndex == endpointIndex) return segment

        val samplePoint = segment[sampleIndex]
        val direction = normalizedDirection(samplePoint, endpoint)
        if (direction == null) {
            edgeCorrectionDebug(segmentIndex, fromStart, edge) {
                "skipped zero local direction at (${endpoint.x.formatNumber()},${endpoint.y.formatNumber()})"
            }
            return segment
        }

        if (!isDirectionOrthogonalToEdge(direction, edge)) {
            edgeCorrectionDebug(segmentIndex, fromStart, edge) {
                "skipped angle outside cone at (${endpoint.x.formatNumber()},${endpoint.y.formatNumber()})"
            }
            return segment
        }

        val correctionIndices = edgeCorrectionIndices(segment, fromStart, edge)
        if (correctionIndices.isEmpty()) return segment

        val stableX = samplePoint.x.coerceIn(0.0, Constants.ROAD_DETECTION_TABLE_WIDTH_CM)
        val stableY = samplePoint.y.coerceIn(0.0, Constants.ROAD_DETECTION_TABLE_HEIGHT_CM)
        val corrected = segment.toMutableList()
        for (index in correctionIndices) {
            val point = corrected[index]
            corrected[index] = when (edge) {
                RoadTableEdge.LEFT -> point.copy(
                    x = if (index == endpointIndex) 0.0 else point.x.coerceIn(0.0, Constants.ROAD_DETECTION_TABLE_WIDTH_CM),
                    y = stableY
                )

                RoadTableEdge.RIGHT -> point.copy(
                    x = if (index == endpointIndex) {
                        Constants.ROAD_DETECTION_TABLE_WIDTH_CM
                    } else {
                        point.x.coerceIn(0.0, Constants.ROAD_DETECTION_TABLE_WIDTH_CM)
                    },
                    y = stableY
                )

                RoadTableEdge.TOP -> point.copy(
                    x = stableX,
                    y = if (index == endpointIndex) 0.0 else point.y.coerceIn(0.0, Constants.ROAD_DETECTION_TABLE_HEIGHT_CM)
                )

                RoadTableEdge.BOTTOM -> point.copy(
                    x = stableX,
                    y = if (index == endpointIndex) {
                        Constants.ROAD_DETECTION_TABLE_HEIGHT_CM
                    } else {
                        point.y.coerceIn(0.0, Constants.ROAD_DETECTION_TABLE_HEIGHT_CM)
                    }
                )
            }
        }

        correctionAnchors.add(
            EdgeCorrectionAnchor(
                originalEndpoint = endpoint,
                correctedEndpoint = corrected[endpointIndex],
                edge = edge
            )
        )
        edgeCorrectionDebug(segmentIndex, fromStart, edge) {
            "corrected ${correctionIndices.size} point(s) at " +
                "(${endpoint.x.formatNumber()},${endpoint.y.formatNumber()})"
        }
        return corrected
    }

    private fun removeAttachedParallelEdgeArtifacts(
        segments: List<List<RoadPoint>>,
        correctionAnchors: List<EdgeCorrectionAnchor>
    ): List<List<RoadPoint>> {
        if (correctionAnchors.isEmpty()) return segments

        val maxArtifactLength = Constants.ROAD_DETECTION_EDGE_CORRECTION_PADDING_CM * 2.0
        return segments.filterIndexed { segmentIndex, segment ->
            val artifactAnchor = attachedParallelEdgeArtifactAnchor(
                segment = segment,
                correctionAnchors = correctionAnchors,
                maxArtifactLength = maxArtifactLength
            )
            if (artifactAnchor != null) {
                debugLog {
                    "[RoadDetection] edgeCorrection removed parallel edge artifact " +
                        "segment=$segmentIndex edge=${artifactAnchor.edge.name.lowercase(Locale.US)} " +
                        "length=${segmentLength(segment).formatCm()}"
                }
                false
            } else {
                true
            }
        }
    }

    private fun attachedParallelEdgeArtifactAnchor(
        segment: List<RoadPoint>,
        correctionAnchors: List<EdgeCorrectionAnchor>,
        maxArtifactLength: Double
    ): EdgeCorrectionAnchor? {
        if (segment.size < 2 || segment.any { it.elevation != 0 }) return null
        if (segmentLength(segment) > maxArtifactLength) return null

        val direction = normalizedDirection(segment.first(), segment.last()) ?: return null
        return correctionAnchors.firstOrNull { anchor ->
            segment.any { point -> point.isNearCorrectionAnchor(anchor) } &&
                segment.all { point -> isInEdgeCorrectionBand(point, anchor.edge) } &&
                isDirectionParallelToEdge(direction, anchor.edge)
        }
    }

    private fun RoadPoint.isNearCorrectionAnchor(anchor: EdgeCorrectionAnchor): Boolean {
        val tolerance = Constants.ROAD_DETECTION_GRAPH_POINT_MERGE_TOLERANCE_CM
        return distanceTo(anchor.originalEndpoint) <= tolerance ||
            distanceTo(anchor.correctedEndpoint) <= tolerance
    }

    private fun segmentLength(segment: List<RoadPoint>): Double {
        return segment.zipWithNext().sumOf { (start, end) -> start.distanceTo(end) }
    }

    private fun nearestTableEdge(point: RoadPoint): RoadTableEdge {
        val distances = listOf(
            RoadTableEdge.LEFT to abs(point.x),
            RoadTableEdge.RIGHT to abs(Constants.ROAD_DETECTION_TABLE_WIDTH_CM - point.x),
            RoadTableEdge.TOP to abs(point.y),
            RoadTableEdge.BOTTOM to abs(Constants.ROAD_DETECTION_TABLE_HEIGHT_CM - point.y)
        )
        return distances.minBy { it.second }.first
    }

    private fun isInEdgeCorrectionBand(point: RoadPoint, edge: RoadTableEdge): Boolean {
        val padding = Constants.ROAD_DETECTION_EDGE_CORRECTION_PADDING_CM
        return when (edge) {
            RoadTableEdge.LEFT -> point.x <= padding
            RoadTableEdge.RIGHT -> point.x >= Constants.ROAD_DETECTION_TABLE_WIDTH_CM - padding
            RoadTableEdge.TOP -> point.y <= padding
            RoadTableEdge.BOTTOM -> point.y >= Constants.ROAD_DETECTION_TABLE_HEIGHT_CM - padding
        }
    }

    private fun edgeDirectionSampleIndex(
        segment: List<RoadPoint>,
        fromStart: Boolean,
        edge: RoadTableEdge
    ): Int {
        val indices = if (fromStart) {
            1..segment.lastIndex
        } else {
            segment.lastIndex - 1 downTo 0
        }
        var fallbackIndex = if (fromStart) 1 else segment.lastIndex - 1
        var fallbackDepth = signedDistanceInsideTable(segment[fallbackIndex], edge)

        for (index in indices) {
            val point = segment[index]
            if (!isInEdgeCorrectionBand(point, edge)) return index

            val depth = signedDistanceInsideTable(point, edge)
            if (depth > fallbackDepth) {
                fallbackIndex = index
                fallbackDepth = depth
            }
        }

        return fallbackIndex
    }

    private fun edgeCorrectionIndices(
        segment: List<RoadPoint>,
        fromStart: Boolean,
        edge: RoadTableEdge
    ): List<Int> {
        val indices = if (fromStart) {
            0..segment.lastIndex
        } else {
            segment.lastIndex downTo 0
        }
        val correctionIndices = mutableListOf<Int>()

        for (index in indices) {
            if (!isInEdgeCorrectionBand(segment[index], edge)) break
            correctionIndices.add(index)
        }

        return correctionIndices
    }

    private fun signedDistanceInsideTable(point: RoadPoint, edge: RoadTableEdge): Double {
        return when (edge) {
            RoadTableEdge.LEFT -> point.x
            RoadTableEdge.RIGHT -> Constants.ROAD_DETECTION_TABLE_WIDTH_CM - point.x
            RoadTableEdge.TOP -> point.y
            RoadTableEdge.BOTTOM -> Constants.ROAD_DETECTION_TABLE_HEIGHT_CM - point.y
        }
    }

    private fun isDirectionOrthogonalToEdge(direction: Pair<Double, Double>, edge: RoadTableEdge): Boolean {
        val halfConeRadians = (Constants.ROAD_DETECTION_EDGE_ORTHOGONAL_CONE_DEGREES / 2.0).toRadians()
        val minAxisDot = cos(halfConeRadians)
        val axisDot = when (edge) {
            RoadTableEdge.LEFT,
            RoadTableEdge.RIGHT -> abs(direction.first)

            RoadTableEdge.TOP,
            RoadTableEdge.BOTTOM -> abs(direction.second)
        }
        return axisDot >= minAxisDot
    }

    private fun isDirectionParallelToEdge(direction: Pair<Double, Double>, edge: RoadTableEdge): Boolean {
        val halfConeRadians = (Constants.ROAD_DETECTION_EDGE_ORTHOGONAL_CONE_DEGREES / 2.0).toRadians()
        val minAxisDot = cos(halfConeRadians)
        val axisDot = when (edge) {
            RoadTableEdge.LEFT,
            RoadTableEdge.RIGHT -> abs(direction.second)

            RoadTableEdge.TOP,
            RoadTableEdge.BOTTOM -> abs(direction.first)
        }
        return axisDot >= minAxisDot
    }

    private fun edgeCorrectionDebug(
        segmentIndex: Int,
        fromStart: Boolean,
        edge: RoadTableEdge,
        details: () -> String
    ) {
        debugLog {
            val side = if (fromStart) "start" else "end"
            "[RoadDetection] edgeCorrection segment=$segmentIndex side=$side edge=${edge.name.lowercase(Locale.US)} " +
                details()
        }
    }

    /**
     * Detects a multi-level road network and returns graph-ready road segments.
     *
     * Arguments:
     * - image: Source BGR image loaded with OpenCV.
     *
     * Returns:
     * - A list of road segments. Each segment is an ordered list of RoadPoint values in centimeters.
     *
     * Behavior:
     * - Extracts the table and computes pixel-to-centimeter scaling.
     * - Builds one mask per supported road color and skeletonizes it to a one-pixel-wide centerline.
     * - Treats skeleton pixels with degree != 2 as graph nodes. These are endpoints, crossings, and branches.
     * - Walks from node to node through degree-2 pixels to extract individual road segments.
     * - Simplifies each segment before returning it so RoadViewScene can create clean graph edges.
     * - Adds short transition edges between matching dead ends of neighboring elevation levels.
     */
    fun detectRoadSegments(image: Mat): List<List<RoadPoint>> {
        val totalStart = System.nanoTime()
        debugLog {
            "[RoadDetection] detectRoadSegments start image=${image.cols()}x${image.rows()} " +
                "channels=${image.channels()}"
        }

        val extractStart = System.nanoTime()
        val (table, scaleX, scaleY) = extractTable(image)
        val highResTable = Mat()
        var highResHsvTable: Mat? = null
        try {
            debugLog {
                "[RoadDetection] extractTable took ${formatDurationSince(extractStart)} " +
                    "table=${table.cols()}x${table.rows()} scaleX=$scaleX scaleY=$scaleY"
            }

            val resolutionFactor = Constants.ROAD_DETECTION_RESOLUTION_FACTOR
            val resizeStart = System.nanoTime()
            resize(
                table,
                highResTable,
                Size(0, 0),
                resolutionFactor,
                resolutionFactor,
                INTER_CUBIC
            )
            debugLog {
                "[RoadDetection] resize took ${formatDurationSince(resizeStart)} " +
                    "highResTable=${highResTable.cols()}x${highResTable.rows()} factor=$resolutionFactor"
            }

            val highResScaleX = scaleX / resolutionFactor
            val highResScaleY = scaleY / resolutionFactor
            val hsvStart = System.nanoTime()
            highResHsvTable = convertToHsv(highResTable)
            debugLog { "[RoadDetection] convertToHsv took ${formatDurationSince(hsvStart)}" }

            val segments = (0..2).flatMap { elevation ->
                val elevationStart = System.nanoTime()
                val elevationSegments = detectRoadSegmentsForElevation(
                    highResTable = highResTable,
                    highResHsvTable = highResHsvTable!!,
                    highResScaleX = highResScaleX,
                    highResScaleY = highResScaleY,
                    elevation = elevation
                )
                debugLog {
                    "[RoadDetection] elevation=$elevation segments=${elevationSegments.size} " +
                        "points=${elevationSegments.sumOf { it.size }} took ${formatDurationSince(elevationStart)}"
                }
                elevationSegments
            }

            val edgeCorrectionStart = System.nanoTime()
            val edgeStableSegments = stabilizeLevelZeroSegmentsAtTableEdges(segments)
            debugLog {
                "[RoadDetection] stabilizeLevelZeroSegmentsAtTableEdges took ${formatDurationSince(edgeCorrectionStart)} " +
                    "segments=${edgeStableSegments.size} points=${edgeStableSegments.sumOf { it.size }}"
            }

            val occlusionStart = System.nanoTime()
            val segmentsWithOcclusionBridges = connectSameElevationGapsAcrossOccluders(edgeStableSegments)
            debugLog {
                "[RoadDetection] connectSameElevationGapsAcrossOccluders took ${formatDurationSince(occlusionStart)} " +
                    "segmentsBefore=${edgeStableSegments.size} segmentsAfter=${segmentsWithOcclusionBridges.size}"
            }

            val transitionStart = System.nanoTime()
            val segmentsWithTransitions = connectElevationTransitions(segmentsWithOcclusionBridges)
            debugLog {
                "[RoadDetection] connectElevationTransitions took ${formatDurationSince(transitionStart)} " +
                    "segmentsBefore=${segmentsWithOcclusionBridges.size} segmentsAfter=${segmentsWithTransitions.size}"
            }

            val sameElevationGapStart = System.nanoTime()
            val patchedSegments = bridgeSegmentGaps(segmentsWithTransitions)
            debugLog {
                "[RoadDetection] bridgeSegmentGaps took ${formatDurationSince(sameElevationGapStart)} " +
                    "segmentsBefore=${segmentsWithTransitions.size} segmentsAfter=${patchedSegments.size}"
            }

            val visualizationStart = System.nanoTime()
            drawSegmentsForVisualization(highResTable, patchedSegments, highResScaleX, highResScaleY)
            debugLog { "[RoadDetection] drawSegmentsForVisualization took ${formatDurationSince(visualizationStart)}" }
            debugLog {
                "[RoadDetection] detectRoadSegments total took ${formatDurationSince(totalStart)} " +
                    "segments=${patchedSegments.size} points=${patchedSegments.sumOf { it.size }}"
            }
            return patchedSegments
        } finally {
            highResHsvTable?.release()
            highResTable.release()
            table.release()
        }
    }


    /**
     * Converts detected road segments into the domain Graph structure used by the game view.
     *
     * Arguments:
     * - roadSegments: Segment lists returned by RoadDetection. Each segment is an ordered road piece.
     * - graph: Graph instance that should receive the generated points and edges.
     *
     * Returns:
     * - Nothing. The provided graph is modified in place.
     *
     * Behavior:
     * - Reuses existing graph points when a new segment endpoint is very close to an already-created point.
     * - This merges branch and crossing coordinates that may differ by a fraction because they came from pixels.
     * - Creates one Edge for every consecutive pair of points inside each segment.
     * - Avoids connecting the end of one independent segment to the start of another unrelated segment.
     */
    private fun addRoadSegmentsToGraph(roadSegments: List<List<RoadPoint>>, graph: Graph) {
        val graphPoints = mutableListOf<Point>()
        val addedEdges = mutableSetOf<Set<Point>>()

        /**
         * Finds an existing graph point near the detected road point or creates a new one.
         *
         * Arguments:
         * - roadPoint: Detected road coordinate in centimeters.
         *
         * Returns:
         * - A model.Point that belongs to the target graph.
         *
         * Behavior:
         * - Uses a small distance tolerance to merge nearly identical points at crossings and branches.
         * - Creates and remembers a new Point only when no existing point is close enough.
         */
        fun getOrCreateGraphPoint(roadPoint: RoadPoint): Point {
            val existingPoint = graphPoints.firstOrNull { point ->
                val dx = point.getX() - roadPoint.x
                val dy = point.getY() - roadPoint.y
                point.getElevation() == roadPoint.elevation &&
                    sqrt(dx * dx + dy * dy) <= Constants.ROAD_DETECTION_GRAPH_POINT_MERGE_TOLERANCE_CM
            }

            if (existingPoint != null) return existingPoint

            val graphPoint = Point(roadPoint.x, roadPoint.y, roadPoint.elevation, graph)
            graphPoints.add(graphPoint)
            return graphPoint
        }

        fun distanceBetween(startPoint: Point, endPoint: Point): Double {
            val dx = endPoint.getX() - startPoint.getX()
            val dy = endPoint.getY() - startPoint.getY()
            return sqrt(dx * dx + dy * dy)
        }

        fun undirectedEdgeKey(first: Point, second: Point): Set<Point> {
            return setOf(first, second)
        }

        // Each segment is already ordered from one graph node to another, so zipWithNext can safely create
        // edges within that segment without accidentally connecting independent roads.
        for (segment in roadSegments) {
            segment.zipWithNext { startRoadPoint, endRoadPoint ->
                val startPoint = getOrCreateGraphPoint(startRoadPoint)
                val endPoint = getOrCreateGraphPoint(endRoadPoint)
                if (startPoint !== endPoint) {
                    val edgeKey = undirectedEdgeKey(startPoint, endPoint)
                    if (!addedEdges.add(edgeKey)) return@zipWithNext

                    val weight = distanceBetween(startPoint, endPoint)
                    graph.addEdge(Edge(startPoint, endPoint, weight, graph))
                }
            }
        }
    }

    /**
     * Creates a Graph from one already-loaded OpenCV image matrix.
     */
    fun createRoadDetectionLevelFromMat(image: Mat): Graph {
        if (image.empty()) {
            throw IllegalArgumentException("Camera image is empty")
        }

        val totalStart = System.nanoTime()
        debugLog {
            "[RoadDetection] createRoadDetectionLevelFromMat start image=${image.cols()}x${image.rows()} " +
                "channels=${image.channels()}"
        }

        val graph = Graph()
        val segmentStart = System.nanoTime()
        val roadSegments = detectRoadSegments(image)
        debugLog {
            "[RoadDetection] segment detection took ${formatDurationSince(segmentStart)} " +
                "segments=${roadSegments.size} segmentPoints=${roadSegments.sumOf { it.size }}"
        }

        val graphBuildStart = System.nanoTime()
        addRoadSegmentsToGraph(roadSegments, graph)
        debugLog {
            "[RoadDetection] addRoadSegmentsToGraph took ${formatDurationSince(graphBuildStart)} " +
                "points=${graph.getPoints().size} edges=${graph.getEdges().size}"
        }

        val normalizeStart = System.nanoTime()
        graph.normalizeIntersections()
        debugLog {
            "[RoadDetection] normalizeIntersections took ${formatDurationSince(normalizeStart)} " +
                "points=${graph.getPoints().size} edges=${graph.getEdges().size}"
        }
        debugLog {
            "[RoadDetection] createRoadDetectionLevelFromMat total took ${formatDurationSince(totalStart)} " +
                "points=${graph.getPoints().size} edges=${graph.getEdges().size}"
        }
        return graph
    }

    /**
     * Creates a Graph from one road-detection input image.
     *
     * Arguments:
     * - imagePath: File path or bundled resource path for the image that should be analyzed by RoadDetection.
     *
     * Returns:
     * - A Graph whose points and edges represent the detected road network.
     *
     * Behavior:
     * - Reads the image with OpenCV imread and falls back to bundled resources when needed.
     * - Delegates to [createRoadDetectionLevelFromMat] so static and camera detection share graph construction.
     */

    fun createRoadDetectionLevelFromImage(imagePath: String = Constants.ROAD_DETECTION_DEFAULT_IMAGE_PATH): Graph {
        val readStart = System.nanoTime()
        val image = loadRoadImage(imagePath)
        try {
            debugLog {
                "[RoadDetection] image path=$imagePath empty=${image.empty()} " +
                    "size=${image.cols()}x${image.rows()} took ${formatDurationSince(readStart)}"
            }
            return createRoadDetectionLevelFromMat(image)
        } finally {
            image.release()
        }
    }

    private fun loadRoadImage(imagePath: String): Mat {
        val fileImage = imread(imagePath)
        if (!fileImage.empty()) {
            return fileImage
        }

        val bundledImage = loadBundledRoadImage(imagePath)
        if (bundledImage != null) {
            return bundledImage
        }

        throw IllegalArgumentException("Image not found or could not be read: $imagePath")
    }

    private fun loadBundledRoadImage(imagePath: String): Mat? {
        val normalizedPath = imagePath.replace('\\', '/').trimStart('/')
        val resourceCandidates = linkedSetOf(
            normalizedPath,
            normalizedPath.removePrefix("resources/")
        ).filter { it.isNotBlank() }

        // Packaged desktop builds ship roadExamples/ as classpath resources, not filesystem files.
        for (resourcePath in resourceCandidates) {
            val bytes = RoadDetection::class.java.classLoader
                .getResourceAsStream(resourcePath)
                ?.use { it.readBytes() }
                ?: continue

            if (bytes.isEmpty()) continue

            val encodedImage = Mat(bytes, false)
            try {
                val decodedImage = imdecode(encodedImage, IMREAD_COLOR)
                if (!decodedImage.empty()) {
                    debugLog { "[RoadDetection] loaded bundled resource $resourcePath for $imagePath" }
                    return decodedImage
                }
                decodedImage.release()
            } finally {
                encodedImage.release()
            }
        }

        return null
    }

}
