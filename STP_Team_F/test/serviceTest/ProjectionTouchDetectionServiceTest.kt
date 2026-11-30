package serviceTest

import org.bytedeco.opencv.global.opencv_imgcodecs.imread
import service.ProjectionTouchDetectionService
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull

class ProjectionTouchDetectionServiceTest {
    @Test
    fun detectHandlesImageWithoutHand() {
        val image = imread("resources/roadExamples/road_with_curves.png")

        val result = ProjectionTouchDetectionService.detect(image)

        assertNull(result.inputPosition)
        assertFalse(result.gestureValid)
    }
}
