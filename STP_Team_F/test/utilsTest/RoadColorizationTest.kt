package utilsTest

import korlibs.image.color.Colors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import model.Graph
import model.Edge
import model.Point
import service.renderer.roadBorderColorForEdge
import service.renderer.roadElevationForConnection
import utils.ColorMode
import utils.Colorization
import utils.Constants

class RoadColorizationTest {
    @AfterTest
    fun resetColorization() {
        Colorization.currentColorMode = ColorMode.DARK
        Colorization.colorBlind = false
        Colorization.simulationRoadColorsActive = false
    }

    @Test
    fun simulationRoadCenterStartsWhite() {
        Colorization.simulationRoadColorsActive = true

        assertEquals(
            Colors.WHITE,
            Colorization.roadCenterColor()
        )
    }

    @Test
    fun roadDetectionCenterUsesLightGrayBeforeSimulation() {
        Colorization.simulationRoadColorsActive = false

        assertEquals(
            Colors["#d8d8d8"],
            Colorization.roadCenterColor()
        )
    }

    @Test
    fun colorblindRoadBordersUseDifferentiableGrayShades() {
        Colorization.colorBlind = true

        val levelZero = Colorization.roadBorderColorForElevation(0)
        val levelOne = Colorization.roadBorderColorForElevation(1)
        val levelTwo = Colorization.roadBorderColorForElevation(2)

        assertNotEquals(levelZero, levelOne)
        assertNotEquals(levelOne, levelTwo)
        assertNotEquals(levelZero, levelTwo)
    }

    @Test
    fun roadTotalWidthIncludesCenterAndTwoSideStrips() {
        assertEquals(
            Constants.ROAD_RENDERER_CENTER_STROKE_WIDTH +
                2 * Constants.ROAD_RENDERER_SIDE_STRIP_WIDTH,
            Constants.ROAD_RENDERER_TOTAL_STROKE_WIDTH
        )
    }

    @Test
    fun mixedElevationConnectionsUseHigherStreetLevelColor() {
        val graph = Graph()
        val groundPoint = Point(45.0, 25.0, 0, graph)
        val elevatedPoint = Point(90.0, 25.0, 1, graph)

        assertEquals(
            1,
            roadElevationForConnection(groundPoint, elevatedPoint)
        )
    }

    @Test
    fun groundLevelRoadUsesGroundLevelSideStripColor() {
        val graph = Graph()
        val junction = Point(62.0, 25.0, 0, graph)
        val endpoint = Point(90.0, 40.0, 0, graph)
        val edge = Edge(junction, endpoint, junction.distanceTo(endpoint), graph)

        assertEquals(
            Colorization.roadBorderColorForElevation(0),
            roadBorderColorForEdge(edge)
        )
    }

    @Test
    fun elevatedRoadBranchUsesStreetLevelBorderColor() {
        val graph = Graph()
        val junction = Point(68.0, 30.0, 2, graph)
        val endpoint = Point(90.0, 30.0, 2, graph)
        val edge = Edge(junction, endpoint, junction.distanceTo(endpoint), graph)

        assertEquals(
            Colorization.roadBorderColorForElevation(2),
            roadBorderColorForEdge(edge)
        )
    }
}
