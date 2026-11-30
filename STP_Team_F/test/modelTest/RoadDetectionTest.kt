package modelTest

import org.bytedeco.opencv.global.opencv_core.CV_8UC1
import org.bytedeco.opencv.global.opencv_core.CV_8UC3
import org.bytedeco.opencv.global.opencv_core.countNonZero
import org.bytedeco.opencv.global.opencv_imgproc.COLOR_GRAY2BGR
import org.bytedeco.opencv.global.opencv_imgproc.LINE_8
import org.bytedeco.opencv.global.opencv_imgproc.cvtColor
import org.bytedeco.opencv.global.opencv_imgproc.line
import org.bytedeco.opencv.opencv_core.Mat
import org.bytedeco.opencv.opencv_core.Point
import org.bytedeco.opencv.opencv_core.Scalar
import org.bytedeco.opencv.opencv_core.Size
import service.camera.CharucoCalibrationService
import service.camera.RoadDetection
import service.camera.RoadPoint
import utils.Constants
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RoadDetectionTest {

    @Test
    fun bridgeSegmentGapsAddsBridgeBetweenFacingDeadEnds() {
        val detector = RoadDetection()
        val firstSegment = listOf(RoadPoint(0.0, 0.0), RoadPoint(5.0, 0.0))
        val secondSegment = listOf(RoadPoint(6.0, 0.0), RoadPoint(10.0, 0.0))

        val bridgedSegments = detector.bridgeSegmentGaps(
            segments = listOf(firstSegment, secondSegment),
            maxGapDistance = 1.5
        )

        assertEquals(3, bridgedSegments.size)
        assertEquals(listOf(RoadPoint(5.0, 0.0), RoadPoint(6.0, 0.0)), bridgedSegments.last())
    }

    @Test
    fun bridgeSegmentGapsDoesNotBridgeSidewaysDeadEnds() {
        val detector = RoadDetection()
        val firstSegment = listOf(RoadPoint(0.0, 0.0), RoadPoint(5.0, 0.0))
        val secondSegment = listOf(RoadPoint(5.0, 1.0), RoadPoint(5.0, 5.0))

        val bridgedSegments = detector.bridgeSegmentGaps(
            segments = listOf(firstSegment, secondSegment),
            maxGapDistance = 1.5
        )

        assertEquals(2, bridgedSegments.size)
    }

    @Test
    fun bridgeSegmentGapsDoesNotBridgeDeadEndsBeyondMaxDistance() {
        val detector = RoadDetection()
        val firstSegment = listOf(RoadPoint(0.0, 0.0), RoadPoint(5.0, 0.0))
        val secondSegment = listOf(RoadPoint(9.0, 0.0), RoadPoint(14.0, 0.0))

        val bridgedSegments = detector.bridgeSegmentGaps(
            segments = listOf(firstSegment, secondSegment),
            maxGapDistance = 3.0
        )

        assertEquals(2, bridgedSegments.size)
    }

    @Test
    fun bridgeSegmentGapsUsesEachEndpointOnlyOnce() {
        val detector = RoadDetection()
        val mainSegment = listOf(RoadPoint(0.0, 0.0), RoadPoint(5.0, 0.0))
        val closestSegment = listOf(RoadPoint(6.0, 0.0), RoadPoint(10.0, 0.0))
        val fartherSegment = listOf(RoadPoint(7.0, 0.0), RoadPoint(11.0, 0.0))

        val bridgedSegments = detector.bridgeSegmentGaps(
            segments = listOf(mainSegment, closestSegment, fartherSegment),
            maxGapDistance = 3.0
        )

        assertEquals(4, bridgedSegments.size)
        assertEquals(listOf(RoadPoint(5.0, 0.0), RoadPoint(6.0, 0.0)), bridgedSegments.last())
    }

    @Test
    fun bridgeSegmentGapsUsesReducedDefaultPatchDistance() {
        val detector = RoadDetection()
        val firstSegment = listOf(RoadPoint(0.0, 0.0), RoadPoint(5.0, 0.0))
        val secondSegment = listOf(RoadPoint(7.0, 0.0), RoadPoint(12.0, 0.0))

        val bridgedSegments = detector.bridgeSegmentGaps(
            segments = listOf(firstSegment, secondSegment)
        )

        assertEquals(2, bridgedSegments.size)
    }

    @Test
    fun connectSameElevationGapsAcrossOccludersConnectsRoadHiddenByBridge() {
        val detector = RoadDetection()
        val firstRedSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val secondRedSegment = listOf(RoadPoint(11.0, 0.0, 0), RoadPoint(16.0, 0.0, 0))
        val greenBridge = listOf(RoadPoint(8.0, -3.0, 1), RoadPoint(8.0, 3.0, 1))

        val connectedSegments = detector.connectSameElevationGapsAcrossOccluders(
            segments = listOf(firstRedSegment, secondRedSegment, greenBridge),
            maxGapDistance = 8.0
        )

        assertEquals(4, connectedSegments.size)
        assertEquals(listOf(RoadPoint(5.0, 0.0, 0), RoadPoint(11.0, 0.0, 0)), connectedSegments.last())
    }

    @Test
    fun connectSameElevationGapsAcrossOccludersSearchesFartherForwardForHiddenRoad() {
        val detector = RoadDetection()
        val firstRedSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val secondRedSegment = listOf(RoadPoint(24.0, 0.0, 0), RoadPoint(29.0, 0.0, 0))
        val greenBridge = listOf(RoadPoint(14.0, -5.0, 1), RoadPoint(14.0, 5.0, 1))

        val connectedSegments = detector.connectSameElevationGapsAcrossOccluders(
            segments = listOf(firstRedSegment, secondRedSegment, greenBridge)
        )

        assertEquals(4, connectedSegments.size)
        assertEquals(listOf(RoadPoint(5.0, 0.0, 0), RoadPoint(24.0, 0.0, 0)), connectedSegments.last())
    }

    @Test
    fun connectSameElevationGapsAcrossOccludersDoesNotIncreaseDistanceWithoutBridge() {
        val detector = RoadDetection()
        val firstRedSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val secondRedSegment = listOf(RoadPoint(11.0, 0.0, 0), RoadPoint(16.0, 0.0, 0))

        val connectedSegments = detector.connectSameElevationGapsAcrossOccluders(
            segments = listOf(firstRedSegment, secondRedSegment),
            maxGapDistance = 8.0
        )

        assertEquals(2, connectedSegments.size)
    }

    @Test
    fun connectSameElevationGapsAcrossOccludersDoesNotConnectNinetyDegreeRoadEnd() {
        val detector = RoadDetection()
        val horizontalRedSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val verticalRedSegment = listOf(RoadPoint(5.0, 6.0, 0), RoadPoint(5.0, 11.0, 0))
        val greenBridge = listOf(RoadPoint(3.0, 3.0, 1), RoadPoint(7.0, 3.0, 1))

        val connectedSegments = detector.connectSameElevationGapsAcrossOccluders(
            segments = listOf(horizontalRedSegment, verticalRedSegment, greenBridge),
            maxGapDistance = 8.0
        )

        assertEquals(3, connectedSegments.size)
    }

    @Test
    fun connectSameElevationGapsAcrossOccludersRejectsLargeLateralOffsetInsideAngleCone() {
        val detector = RoadDetection()
        val firstRedSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val shiftedRedSegment = listOf(RoadPoint(15.0, 4.0, 0), RoadPoint(20.0, 6.0, 0))
        val greenBridge = listOf(RoadPoint(10.0, -2.0, 1), RoadPoint(10.0, 6.0, 1))

        val connectedSegments = detector.connectSameElevationGapsAcrossOccluders(
            segments = listOf(firstRedSegment, shiftedRedSegment, greenBridge)
        )

        assertEquals(3, connectedSegments.size)
    }

    @Test
    fun connectSameElevationGapsAcrossOccludersAllowsShortGapEndpointJitter() {
        val detector = RoadDetection()
        val firstRedSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val jitteredRedSegment = listOf(RoadPoint(8.0, 1.0, 0), RoadPoint(13.0, 7.0, 0))
        val greenBridge = listOf(RoadPoint(6.5, -2.0, 1), RoadPoint(6.5, 4.0, 1))

        val connectedSegments = detector.connectSameElevationGapsAcrossOccluders(
            segments = listOf(firstRedSegment, jitteredRedSegment, greenBridge)
        )

        assertEquals(4, connectedSegments.size)
        assertEquals(listOf(RoadPoint(5.0, 0.0, 0), RoadPoint(8.0, 1.0, 0)), connectedSegments.last())
    }

    @Test
    fun connectSameElevationGapsAcrossOccludersAllowsShortGapForwardAngleJitter() {
        val detector = RoadDetection()
        val firstRedSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(4.0, 3.0, 0))
        val jitteredRedSegment = listOf(RoadPoint(7.4, 5.2, 0), RoadPoint(11.4, 5.0, 0))
        val greenBridge = listOf(RoadPoint(5.7, 2.0, 1), RoadPoint(5.7, 6.0, 1))

        val connectedSegments = detector.connectSameElevationGapsAcrossOccluders(
            segments = listOf(firstRedSegment, jitteredRedSegment, greenBridge)
        )

        assertEquals(4, connectedSegments.size)
        assertEquals(listOf(RoadPoint(4.0, 3.0, 0), RoadPoint(7.4, 5.2, 0)), connectedSegments.last())
    }

    @Test
    fun connectSameElevationGapsAcrossOccludersKeepsLongGapsStrict() {
        val detector = RoadDetection()
        val firstRedSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val shiftedRedSegment = listOf(RoadPoint(14.0, 3.5, 0), RoadPoint(19.0, 8.5, 0))
        val greenBridge = listOf(RoadPoint(9.0, -2.0, 1), RoadPoint(9.0, 6.0, 1))

        val connectedSegments = detector.connectSameElevationGapsAcrossOccluders(
            segments = listOf(firstRedSegment, shiftedRedSegment, greenBridge)
        )

        assertEquals(3, connectedSegments.size)
    }

    @Test
    fun connectSameElevationGapsAcrossOccludersPrefersStraighterRoadEndOverCloserAngledEnd() {
        val detector = RoadDetection()
        val firstRedSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val straightRedSegment = listOf(RoadPoint(11.0, 0.0, 0), RoadPoint(16.0, 0.0, 0))
        val angledRedSegment = listOf(RoadPoint(8.0, 1.0, 0), RoadPoint(13.0, 2.0, 0))
        val greenBridge = listOf(RoadPoint(8.0, -2.0, 1), RoadPoint(8.0, 2.0, 1))

        val connectedSegments = detector.connectSameElevationGapsAcrossOccluders(
            segments = listOf(firstRedSegment, straightRedSegment, angledRedSegment, greenBridge),
            maxGapDistance = 8.0
        )

        assertEquals(5, connectedSegments.size)
        assertEquals(listOf(RoadPoint(5.0, 0.0, 0), RoadPoint(11.0, 0.0, 0)), connectedSegments.last())
    }

    @Test
    fun sameElevationPatchDoesNotStealEndpointAlreadyUsedByElevationTransition() {
        val detector = RoadDetection()
        val leftRedRoad = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val redRampEnd = listOf(RoadPoint(6.0, 0.0, 0), RoadPoint(8.0, 2.0, 0))
        val greenRampEnd = listOf(RoadPoint(8.8, 2.8, 1), RoadPoint(11.0, 5.0, 1))

        val afterRamps = detector.connectElevationTransitions(
            segments = listOf(leftRedRoad, redRampEnd, greenRampEnd),
            maxGapDistance = 2.0
        )
        val afterSameLevelPatch = detector.bridgeSegmentGaps(
            segments = afterRamps,
            maxGapDistance = 2.0
        )

        assertEquals(4, afterRamps.size)
        assertEquals(4, afterSameLevelPatch.size)
        assertTrue(afterSameLevelPatch.none { segment ->
            segment == listOf(RoadPoint(5.0, 0.0, 0), RoadPoint(6.0, 0.0, 0))
        })
    }

    @Test
    fun connectElevationTransitionsAddsTransitionBetweenNeighboringLevels() {
        val detector = RoadDetection()
        val levelZeroSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val levelOneSegment = listOf(RoadPoint(6.0, 0.0, 1), RoadPoint(10.0, 0.0, 1))

        val connectedSegments = detector.connectElevationTransitions(
            segments = listOf(levelZeroSegment, levelOneSegment),
            maxGapDistance = 1.5
        )

        assertEquals(3, connectedSegments.size)
        assertEquals(listOf(RoadPoint(5.0, 0.0, 0), RoadPoint(6.0, 0.0, 1)), connectedSegments.last())
    }

    @Test
    fun connectElevationTransitionsDoesNotConnectSameLevelDeadEnds() {
        val detector = RoadDetection()
        val firstSegment = listOf(RoadPoint(0.0, 0.0, 1), RoadPoint(5.0, 0.0, 1))
        val secondSegment = listOf(RoadPoint(6.0, 0.0, 1), RoadPoint(10.0, 0.0, 1))

        val connectedSegments = detector.connectElevationTransitions(
            segments = listOf(firstSegment, secondSegment),
            maxGapDistance = 1.5
        )

        assertEquals(2, connectedSegments.size)
        assertTrue(connectedSegments.none { segment ->
            segment.map { it.elevation }.toSet().size > 1
        })
    }

    @Test
    fun connectElevationTransitionsDoesNotConnectSkippedLevels() {
        val detector = RoadDetection()
        val levelZeroSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val levelTwoSegment = listOf(RoadPoint(6.0, 0.0, 2), RoadPoint(10.0, 0.0, 2))

        val connectedSegments = detector.connectElevationTransitions(
            segments = listOf(levelZeroSegment, levelTwoSegment),
            maxGapDistance = 1.5
        )

        assertEquals(2, connectedSegments.size)
    }

    @Test
    fun connectElevationTransitionsDoesNotConnectBeyondMaxDistance() {
        val detector = RoadDetection()
        val levelZeroSegment = listOf(RoadPoint(0.0, 0.0, 0), RoadPoint(5.0, 0.0, 0))
        val levelOneSegment = listOf(RoadPoint(9.0, 0.0, 1), RoadPoint(14.0, 0.0, 1))

        val connectedSegments = detector.connectElevationTransitions(
            segments = listOf(levelZeroSegment, levelOneSegment),
            maxGapDistance = 3.0
        )

        assertEquals(2, connectedSegments.size)
    }

    @Test
    fun sortPolylineStartsAtSmallestXAndFollowsNearestNeighbor() {
        val detector = RoadDetection()
        val unsortedPoints = mutableListOf(
            RoadPoint(10.0, 0.0),
            RoadPoint(0.0, 0.0),
            RoadPoint(6.0, 0.0),
            RoadPoint(3.0, 0.0)
        )

        val sortedPoints = detector.sortPolyline(unsortedPoints)

        assertEquals(
            listOf(
                RoadPoint(0.0, 0.0),
                RoadPoint(3.0, 0.0),
                RoadPoint(6.0, 0.0),
                RoadPoint(10.0, 0.0)
            ),
            sortedPoints
        )
    }

    @Test
    fun extractRoadMaskDetectsOnlyRequestedElevationColor() {
        val detector = RoadDetection()
        val image = Mat(80, 120, CV_8UC3, Scalar(0.0, 0.0, 0.0, 0.0))
        line(image, Point(10, 20), Point(110, 20), Scalar(0.0, 0.0, 255.0, 0.0), 8, LINE_8, 0)
        line(image, Point(10, 40), Point(110, 40), Scalar(0.0, 255.0, 0.0, 0.0), 8, LINE_8, 0)
        line(image, Point(10, 60), Point(110, 60), Scalar(255.0, 0.0, 0.0, 0.0), 8, LINE_8, 0)

        val redMask = detector.extractRoadMask(image, elevation = 0)
        val greenMask = detector.extractRoadMask(image, elevation = 1)
        val blueMask = detector.extractRoadMask(image, elevation = 2)

        assertTrue(countNonZero(redMask) > 0)
        assertTrue(countNonZero(greenMask) > 0)
        assertTrue(countNonZero(blueMask) > 0)
        assertNotEquals(countNonZero(redMask), countNonZero(greenMask) + countNonZero(blueMask))
    }

    @Test
    fun extractRoadMaskRemovesSmallBlueArtifacts() {
        val detector = RoadDetection()
        val image = Mat(100, 120, CV_8UC3, Scalar(0.0, 0.0, 0.0, 0.0))
        line(image, Point(10, 50), Point(110, 50), Scalar(255.0, 0.0, 0.0, 0.0), 8, LINE_8, 0)
        line(image, Point(20, 20), Point(20, 20), Scalar(255.0, 0.0, 0.0, 0.0), 1, LINE_8, 0)

        val blueMask = detector.extractRoadMask(image, elevation = 2)

        assertTrue(countNonZero(blueMask) > 0)
        assertEquals(0, maskValueAt(blueMask))
    }

    @Test
    fun skeletonizeReducesThickLineToThinnerCenterline() {
        val detector = RoadDetection()
        val mask = Mat(80, 100, CV_8UC1, Scalar(0.0, 0.0, 0.0, 0.0))
        line(mask, Point(10, 40), Point(90, 40), Scalar(255.0, 255.0, 255.0, 0.0), 9, LINE_8, 0)

        val skeleton = detector.skeletonize(mask)

        assertTrue(countNonZero(skeleton) > 0)
        assertTrue(countNonZero(skeleton) < countNonZero(mask))
    }

    @Test
    fun detectRoadSegmentsReturnsSegmentsForMultipleElevations() {
        withPreservedDefaultCalibration {
            val detector = RoadDetection()
            val image = createCharucoRoadImage()
            val calibration = CharucoCalibrationService.calibrateFromCameraImage(image)
            assertTrue(calibration.success, calibration.qualityMessage ?: "ChArUco test calibration failed")

            line(image, Point(120, 160), Point(780, 160), Scalar(0.0, 0.0, 255.0, 0.0), 12, LINE_8, 0)
            line(image, Point(120, 250), Point(780, 250), Scalar(0.0, 255.0, 0.0, 0.0), 12, LINE_8, 0)
            line(image, Point(120, 340), Point(780, 340), Scalar(255.0, 0.0, 0.0, 0.0), 12, LINE_8, 0)

            val segments = detector.detectRoadSegments(image)
            val elevations = segments.flatten().map { it.elevation }.toSet()

            assertTrue(segments.isNotEmpty())
            assertTrue(0 in elevations)
            assertTrue(1 in elevations)
            assertTrue(2 in elevations)
        }
    }

    @Test
    fun extractTableRequiresCharucoBoard() {
        withPreservedDefaultCalibration {
            CharucoCalibrationService.clearCalibration()
            val detector = RoadDetection(debugEnabled = false)
            val result = runCatching {
                detector.createRoadDetectionLevelFromImage("roadExamples/road_with_curves.png")
            }

            assertTrue(result.isFailure)
        }
    }

    private fun createCharucoRoadImage(): Mat {
        val grayBoard = Mat()
        CharucoCalibrationService.createBoard().generateImage(
            Size(Constants.CHARUCO_RECTIFIED_WIDTH_PX, Constants.CHARUCO_RECTIFIED_HEIGHT_PX),
            grayBoard,
            Constants.CHARUCO_BOARD_IMAGE_MARGIN,
            Constants.CHARUCO_BOARD_IMAGE_BORDER_BITS
        )
        val colorBoard = Mat()
        cvtColor(grayBoard, colorBoard, COLOR_GRAY2BGR)
        return colorBoard
    }

    private fun maskValueAt(mask: Mat): Int {
        return mask.ptr(20).get(20).toInt() and 0xFF
    }

    private fun withPreservedDefaultCalibration(block: () -> Unit) {
        val path = Paths.get(System.getProperty("user.dir"), "resources/charuco/default-calibration-transform.txt")
        val originalBytes = if (Files.isRegularFile(path)) Files.readAllBytes(path) else null

        try {
            block()
        } finally {
            CharucoCalibrationService.clearCalibration()
            if (originalBytes == null) {
                Files.deleteIfExists(path)
            } else {
                Files.createDirectories(path.parent)
                Files.write(path, originalBytes)
            }
        }
    }
}
