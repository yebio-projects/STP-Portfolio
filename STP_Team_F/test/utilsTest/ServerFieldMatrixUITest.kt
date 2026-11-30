package utilsTest

import korlibs.image.color.Colors
import kotlinx.serialization.json.JsonElement
import service.server.FieldCoordinate
import service.server.ServerField
import utils.ColorMode
import utils.Colorization
import utils.serverFieldMatrixCellColor
import utils.serverFieldMatrixCellIsOccupied
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerFieldMatrixUITest {
    private fun field(
        id: String,
        active: Boolean = false
    ) = ServerField(
        fieldId = id,
        active = active,
        coordinate = FieldCoordinate(0, 0),
        parentWorldId = "world-1",
        fieldQuellen = emptyList<JsonElement>(),
        fieldTransitions = emptyList()
    )

    @AfterTest
    fun resetColorization() {
        Colorization.colorBlind = false
        Colorization.currentColorMode = ColorMode.DARK
    }

    @Test
    fun connectedFieldIsYellowEvenWhenServerMarksItActive() {
        assertEquals(
            Colorization.serverFieldConnected,
            serverFieldMatrixCellColor(
                field = field("field-0-0", active = true),
                selectedFieldId = null,
                connectedFieldId = "field-0-0"
            )
        )
    }

    @Test
    fun localSelectionIsGreenAndForeignActiveFieldIsRed() {
        assertEquals(
            Colorization.serverFieldSelected,
            serverFieldMatrixCellColor(
                field = field("field-0-1"),
                selectedFieldId = "field-0-1",
                connectedFieldId = "field-0-0"
            )
        )
        assertEquals(
            Colorization.serverFieldOccupied,
            serverFieldMatrixCellColor(
                field = field("field-1-0", active = true),
                selectedFieldId = "field-0-1",
                connectedFieldId = "field-0-0"
            )
        )
    }

    @Test
    fun colorblindModeUsesAccessibleMatrixColors() {
        Colorization.colorBlind = true

        assertEquals(
            Colors["#7a7a7a"],
            serverFieldMatrixCellColor(
                field = field("field-0-0", active = true),
                selectedFieldId = null,
                connectedFieldId = "field-0-0"
            )
        )
        assertEquals(
            Colors["#c8c8c8"],
            serverFieldMatrixCellColor(
                field = field("field-0-1"),
                selectedFieldId = "field-0-1",
                connectedFieldId = "field-0-0"
            )
        )
        assertEquals(
            Colorization.menuButton,
            serverFieldMatrixCellColor(
                field = field("field-1-0", active = true),
                selectedFieldId = "field-0-1",
                connectedFieldId = "field-0-0"
            )
        )
    }

    @Test
    fun onlyForeignActiveFieldsAreRenderedAsOccupied() {
        assertFalse(
            serverFieldMatrixCellIsOccupied(
                field = field("field-0-0", active = true),
                selectedFieldId = null,
                connectedFieldId = "field-0-0"
            )
        )
        assertFalse(
            serverFieldMatrixCellIsOccupied(
                field = field("field-0-1"),
                selectedFieldId = "field-0-1",
                connectedFieldId = "field-0-0"
            )
        )
        assertTrue(
            serverFieldMatrixCellIsOccupied(
                field = field("field-1-0", active = true),
                selectedFieldId = "field-0-1",
                connectedFieldId = "field-0-0"
            )
        )
    }
}
