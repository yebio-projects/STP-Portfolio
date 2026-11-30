package service.camera

import org.bytedeco.opencv.global.opencv_objdetect.CORNER_REFINE_SUBPIX
import org.bytedeco.opencv.global.opencv_objdetect.DICT_4X4_50
import org.bytedeco.opencv.global.opencv_objdetect.getPredefinedDictionary
import org.bytedeco.opencv.opencv_core.Mat
import org.bytedeco.opencv.opencv_core.MatVector
import org.bytedeco.opencv.opencv_objdetect.ArucoDetector
import org.bytedeco.opencv.opencv_objdetect.DetectorParameters
import org.bytedeco.opencv.opencv_objdetect.RefineParameters
import service.ProjectionInputPosition
import utils.Constants
import utils.UI
import java.lang.Float

data class ProjectionMarkerPosition(
    val markerId: Int,
    val x: Double,
    val y: Double
)

object ProjectionMarkerDetectionService {
    private val detector = ArucoDetector(
        getPredefinedDictionary(DICT_4X4_50),
        DetectorParameters().apply {
            cornerRefinementMethod(CORNER_REFINE_SUBPIX)
            detectInvertedMarker(true)
        },
        RefineParameters()
    )

    fun detectScreenPosition(cameraImage: Mat): ProjectionMarkerPosition? {
        val rectifiedTable = CharucoCalibrationService.rectifyTable(cameraImage)
        try {
            return detectInRectifiedTable(rectifiedTable)
        } finally {
            rectifiedTable.release()
        }
    }

    fun detectInputPosition(cameraImage: Mat): ProjectionInputPosition? {
        return detectScreenPosition(cameraImage)?.let { marker ->
            ProjectionInputPosition(
                x = marker.x,
                y = marker.y
            )
        }
    }

    private fun detectInRectifiedTable(tableImage: Mat): ProjectionMarkerPosition? {
        val corners = MatVector()
        val ids = Mat()
        try {
            detector.detectMarkers(tableImage, corners, ids)

            if (ids.empty() || corners.size() == 0L) return null

            val markerIndex = firstAcceptedMarkerIndex(ids) ?: return null
            val markerId = ids.ptr(markerIndex).getInt(0)
            val markerCorners = corners.get(markerIndex.toLong())
            val center = try {
                markerCenter(markerCorners)
            } finally {
                markerCorners.release()
            }

            return ProjectionMarkerPosition(
                markerId = markerId,
                x = center.first * UI.WINDOW_WIDTH / Constants.CHARUCO_RECTIFIED_WIDTH_PX,
                y = center.second * UI.WINDOW_HEIGHT / Constants.CHARUCO_RECTIFIED_HEIGHT_PX
            )
        } finally {
            ids.release()
            corners.close()
        }
    }

    private fun firstAcceptedMarkerIndex(ids: Mat): Int? {
        for (index in 0 until ids.rows()) {
            return index
        }
        return null
    }

    private fun markerCenter(markerCorners: Mat): Pair<Double, Double> {
        val ptr = markerCorners.ptr(0)
        var xSum = 0.0
        var ySum = 0.0

        for (cornerIndex in 0 until 4) {
            xSum += ptr.getFloat(((cornerIndex * 2) * Float.BYTES).toLong())
            ySum += ptr.getFloat(((cornerIndex * 2 + 1) * Float.BYTES).toLong())
        }

        return Pair(xSum / 4.0, ySum / 4.0)
    }
}
