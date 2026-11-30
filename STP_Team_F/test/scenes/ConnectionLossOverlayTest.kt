package scenes

import korlibs.korge.scene.Scene
import korlibs.korge.scene.sceneContainer
import korlibs.korge.view.SContainer
import kotlinx.coroutines.launch
import service.server.ConnectionLossEvent
import service.server.ServerConnectionService
import utils.Constants
import utils.Strings
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConnectionLossOverlayTest : SceneUiTestBase() {

    /**
     * Minimal scene that only installs the connection-loss overlay.
     */
    private class OverlayHostScene : Scene() {
        override suspend fun SContainer.sceneMain() {
            installConnectionLossOverlay(
                launchAction = { action ->
                    launch {
                        action()
                    }
                },
                onNewConnectionReady = {
                }
            )
        }
    }

    private fun reportConnectionLoss() {
        Constants.onlinePlay = true
        ServerConnectionService.client = null
        ServerConnectionService.connectionLossDialogOpen = false

        ServerConnectionService.connectionLossEvent =
            ConnectionLossEvent(
                previousWorldId = "world-1",
                previousFieldId = "field-0-0"
            )
    }

    private suspend fun cleanConnectionState() {
        try {
            ServerConnectionService.client?.close()
        } catch (_: Throwable) {
        }
        ServerConnectionService.client = null
        ServerConnectionService.clearConnectionLoss()
    }

    @Test
    fun displaysConnectionLossOverlayAndActions() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay

        try {
            reportConnectionLoss()

            val container = sceneContainer()

            container.changeTo {
                OverlayHostScene()
            }

            waitForScene<OverlayHostScene>(container)

            waitForText(
                Strings.serverConnectionLostTitle
            )

            waitForText(
                Strings.serverConnectionLostMessage
            )

            waitForButton(
                Strings.serverConnectionReconnect
            )

            waitForButton(
                Strings.serverConnectionNewConnection
            )

            waitForButton(
                Strings.serverConnectionContinueOffline
            )

            assertTrue(
                ServerConnectionService.connectionLossDialogOpen
            )

            assertNotNull(
                ServerConnectionService.connectionLossEvent
            )
        } finally {
            cleanConnectionState()
            Constants.onlinePlay = previousOnlinePlay
        }
    }

    @Test
    fun reconnectWithoutClientDisplaysFailureMessage() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay

        try {
            reportConnectionLoss()

            val container = sceneContainer()

            container.changeTo {
                OverlayHostScene()
            }

            waitForScene<OverlayHostScene>(container)

            waitForButton(
                Strings.serverConnectionReconnect
            ).simulateClick()

            waitForText(
                Strings.serverConnectionReconnectFailed
            )

            assertTrue(
                ServerConnectionService.connectionLossDialogOpen
            )

            assertNotNull(
                ServerConnectionService.connectionLossEvent
            )

            assertNull(
                ServerConnectionService.client
            )
        } finally {
            cleanConnectionState()
            Constants.onlinePlay = previousOnlinePlay
        }
    }

    @Test
    fun continueOfflineDismissesOverlayAndClearsConnectionLoss() =
        viewsTest {
            val previousOnlinePlay = Constants.onlinePlay

            try {
                reportConnectionLoss()

                val container = sceneContainer()

                container.changeTo {
                    OverlayHostScene()
                }

                waitForScene<OverlayHostScene>(container)

                waitForButton(
                    Strings.serverConnectionContinueOffline
                ).simulateClick()

                waitUntil(
                    "Offline action did not clear the connection loss."
                ) {
                    !Constants.onlinePlay &&
                        ServerConnectionService.client == null &&
                        ServerConnectionService.connectionLossEvent == null &&
                        !ServerConnectionService.connectionLossDialogOpen
                }

                waitForTextToDisappear(
                    Strings.serverConnectionLostTitle
                )

                assertFalse(Constants.onlinePlay)
                assertNull(ServerConnectionService.client)
                assertNull(
                    ServerConnectionService.connectionLossEvent
                )
                assertFalse(
                    ServerConnectionService.connectionLossDialogOpen
                )
            } finally {
                cleanConnectionState()
                Constants.onlinePlay = previousOnlinePlay
            }
        }

    @Test
    fun overlayDoesNotAppearDuringOfflineMode() = viewsTest {
        val previousOnlinePlay = Constants.onlinePlay

        try {
            Constants.onlinePlay = false
            ServerConnectionService.client = null
            ServerConnectionService.connectionLossDialogOpen = false

            ServerConnectionService.connectionLossEvent =
                ConnectionLossEvent(
                    previousWorldId = "world-1",
                    previousFieldId = "field-0-0"
                )

            val container = sceneContainer()

            container.changeTo {
                OverlayHostScene()
            }

            waitForScene<OverlayHostScene>(container)

            waitUntil(
                "Scene did not receive enough update frames."
            ) {
                container.currentScene is OverlayHostScene
            }

            assertFalse(
                Strings.serverConnectionLostTitle in currentTexts()
            )

            assertFalse(
                ServerConnectionService.connectionLossDialogOpen
            )
        } finally {
            cleanConnectionState()
            Constants.onlinePlay = previousOnlinePlay
        }
    }
}
