package scenes

import korlibs.korge.scene.sceneContainer
import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.view.Text
import korlibs.korge.view.descendantsOfType
import service.server.ServerConnectionService
import utils.Constants
import utils.Strings
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ServerConnectScreenTest : ViewsForTesting() {

    @Test
    fun displaysOnlineAndOfflineConnectionOptions() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay
        val previousClient = ServerConnectionService.client

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null

            val container = sceneContainer()

            container.changeTo {
                ServerConnectScreen()
            }

            val texts = assertNotNull(
                container.currentScene?.sceneView
            )
                .descendantsOfType<Text>()
                .map { it.text }

            assertTrue(Strings.establishConnection in texts)
            assertTrue(Strings.connect in texts)
            assertTrue(Strings.playOffline in texts)
        } finally {
            Constants.onlinePlay = previousOnlinePlay
            ServerConnectionService.client = previousClient
        }
    }
}
