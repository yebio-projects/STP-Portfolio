package scenesTest

import io.ktor.http.HttpStatusCode
import korlibs.korge.scene.SceneContainer
import korlibs.korge.scene.sceneContainer
import korlibs.korge.tests.ViewsForTesting
import korlibs.korge.time.delay
import korlibs.korge.ui.UIButton
import korlibs.korge.view.Container
import korlibs.korge.view.Text
import korlibs.korge.view.descendantsOfType
import korlibs.time.milliseconds
import kotlinx.serialization.json.jsonPrimitive
import model.Graph
import model.Level
import model.Source
import scenes.CalibrationExitTarget
import scenes.CharucoCalibrationScene
import scenes.CreateWorldFieldSelectionScene
import scenes.JoinWorldFieldSelectionScene
import scenes.LevelOverviewScene
import scenes.OnlineConnectionModeScene
import scenes.ServerConnectScreen
import scenes.SettingsScene
import service.server.ConnectionLossEvent
import service.server.ServerConnectionClient
import service.server.ServerConnectionService
import testsupport.TrafficServerFixture
import utils.Constants
import utils.Constants.onlinePlay
import utils.Strings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class UiUseCaseTest : ViewsForTesting() {

    private fun Container.findButtonWithText(
        expectedText: String
    ): UIButton? {
        for (label in descendantsOfType<Text>()) {
            if (label.text != expectedText) {
                continue
            }

            val button =
                label.parent
                    ?.descendantsOfType<UIButton>()
                    ?.firstOrNull()
                    ?: label.parent
                        ?.parent
                        ?.descendantsOfType<UIButton>()
                        ?.firstOrNull()

            if (button != null) {
                return button
            }
        }

        return null
    }

    private suspend fun waitForButton(
        text: String,
        frames: Int = 600
    ): UIButton {
        repeat(frames) {
            views.stage
                .findButtonWithText(text)
                ?.let { return it }

            views.stage.delay(
                16.milliseconds
            )
        }

        val visibleTexts =
            views.stage
                .descendantsOfType<Text>()
                .map { it.text }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")

        fail(
            "Button '$text' was not found. " +
                "Visible texts: $visibleTexts"
        )
    }

    private suspend fun waitForText(
        text: String,
        frames: Int = 600
    ) {
        repeat(frames) {
            if (
                views.stage
                    .descendantsOfType<Text>()
                    .any { it.text == text }
            ) {
                return
            }

            views.stage.delay(
                16.milliseconds
            )
        }

        val visibleTexts =
            views.stage
                .descendantsOfType<Text>()
                .map { it.text }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")

        fail(
            "Text '$text' was not found. " +
                "Visible texts: $visibleTexts"
        )
    }

    private suspend fun waitForNoText(
        text: String,
        frames: Int = 600
    ) {
        repeat(frames) {
            val textIsVisible =
                views.stage
                    .descendantsOfType<Text>()
                    .any { it.text == text }

            if (!textIsVisible) {
                return
            }

            views.stage.delay(
                16.milliseconds
            )
        }

        fail(
            "Text '$text' was still visible."
        )
    }

    private suspend fun waitUntil(
        message: String,
        frames: Int = 600,
        predicate: () -> Boolean
    ) {
        repeat(frames) {
            if (predicate()) {
                return
            }

            views.stage.delay(
                16.milliseconds
            )
        }

        fail(message)
    }

    private suspend inline fun <reified T> waitForScene(
        container: SceneContainer,
        frames: Int = 600,
        noinline predicate: (T) -> Boolean = { true }
    ): T {
        repeat(frames) {
            val scene =
                container.currentScene as? T

            if (
                scene != null &&
                predicate(scene)
            ) {
                return scene
            }

            views.stage.delay(
                16.milliseconds
            )
        }

        fail(
            "Scene ${T::class.simpleName} was not reached. " +
                "Current scene: ${container.currentScene}"
        )
    }

    private suspend fun cleanConnectionState() {
        val client =
            ServerConnectionService.client

        ServerConnectionService.client =
            null

        ServerConnectionService
            .clearConnectionLoss()

        try {
            client?.close()
        } catch (_: Throwable) {
        }
    }

    private fun createSettingsData():
        Pair<Graph, Level> {
        val graph =
            Graph()

        val level =
            Level(
                1,
                "Settings Test",
                emptyList(),
                Source(
                    0.0,
                    0.0,
                    0,
                    graph,
                    0.0,
                    0,
                    mutableListOf()
                )
            )

        return graph to level
    }

    @Test
    fun initialCalibrationContinueOpensConnectionScreenWithoutRunningCalibration() =
        viewsTest {
            val container =
                sceneContainer()

            container.changeTo {
                CharucoCalibrationScene(
                    exitTarget =
                        CalibrationExitTarget
                            .SERVER_CONNECT
                )
            }

            waitForScene<CharucoCalibrationScene>(
                container
            )

            waitForButton(
                Strings.runCharucoCalibration
            )

            waitForButton(
                Strings.charucoCalibrationContinue
            ).simulateClick()

            waitForScene<ServerConnectScreen>(
                container
            )

            waitForButton(
                Strings.connect
            )

            waitForButton(
                Strings.playOffline
            )
        }

    @Test
    fun settingsCalibrationBackReturnsToSettingsPage() =
        viewsTest {
            cleanConnectionState()

            try {
                val (graph, level) =
                    createSettingsData()

                val container =
                    sceneContainer()

                container.changeTo {
                    SettingsScene(
                        roadGraph = graph,
                        roadLevel = level,
                        currentPage = 2
                    )
                }

                waitForScene<SettingsScene>(
                    container
                ) {
                    it.currentPage == 2
                }

                waitForButton(
                    Strings.openCharucoCalibration
                ).simulateClick()

                waitForScene<CharucoCalibrationScene>(
                    container
                )

                waitForButton(
                    Strings.charucoCalibrationBack
                ).simulateClick()

                val settingsScene =
                    waitForScene<SettingsScene>(
                        container
                    ) {
                        it.currentPage == 2
                    }

                assertEquals(
                    2,
                    settingsScene.currentPage
                )
            } finally {
                cleanConnectionState()
            }
        }

    @Test
    fun simulationCameraIntervalButtonsAdjustWithinLimits() =
        viewsTest {
            val previousDetectionInterval =
                Constants.detectionInterval

            cleanConnectionState()

            try {
                Constants.detectionInterval =
                    5

                val (graph, level) =
                    createSettingsData()

                val container =
                    sceneContainer()

                container.changeTo {
                    SettingsScene(
                        roadGraph = graph,
                        roadLevel = level,
                        currentPage = 1
                    )
                }

                waitForScene<SettingsScene>(
                    container
                ) {
                    it.currentPage == 1
                }

                waitForButton("-")
                    .simulateClick()

                assertEquals(
                    4,
                    Constants.detectionInterval
                )

                waitForButton("+")
                    .simulateClick()

                assertEquals(
                    5,
                    Constants.detectionInterval
                )
            } finally {
                Constants.detectionInterval =
                    previousDetectionInterval

                cleanConnectionState()
            }
        }

    @Test
    fun connectionLossPopupAppearsOnOnlineScreen() =
        viewsTest {
            val previousOnlinePlay =
                onlinePlay

            cleanConnectionState()

            try {
                onlinePlay =
                    true

                ServerConnectionService
                    .connectionLossDialogOpen =
                    false

                ServerConnectionService
                    .connectionLossEvent =
                    ConnectionLossEvent(
                        previousWorldId =
                            "world-1",
                        previousFieldId =
                            "field-0-0"
                    )

                val container =
                    sceneContainer()

                container.changeTo {
                    LevelOverviewScene(
                        emptyList(),
                        true
                    )
                }

                waitForScene<LevelOverviewScene>(
                    container
                )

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
            } finally {
                onlinePlay =
                    previousOnlinePlay

                cleanConnectionState()
            }
        }

    @Test
    fun offlineButtonStartsApplicationWithoutServer() =
        viewsTest {
            val previousOnlinePlay =
                onlinePlay

            cleanConnectionState()

            try {
                onlinePlay =
                    true

                val container =
                    sceneContainer()

                container.changeTo {
                    ServerConnectScreen()
                }

                waitForScene<ServerConnectScreen>(
                    container
                )

                waitForButton(
                    Strings.playOffline
                ).simulateClick()

                waitForScene<LevelOverviewScene>(
                    container
                )

                assertTrue(
                    !onlinePlay
                )

                assertNull(
                    ServerConnectionService.client
                )
            } finally {
                onlinePlay =
                    previousOnlinePlay

                cleanConnectionState()
            }
        }

    @Test
    fun connectButtonChecksHttpAndOpensOnlineModeSelection() =
        viewsTest {
            val server =
                TrafficServerFixture()

            server.start()
            cleanConnectionState()

            try {
                val container =
                    sceneContainer()

                container.changeTo {
                    ServerConnectScreen {
                        ServerConnectionClient(
                            httpBaseUrl =
                                server.baseUrl
                        )
                    }
                }

                waitForScene<ServerConnectScreen>(
                    container
                )

                waitForButton(
                    Strings.connect
                ).simulateClick()

                waitForScene<OnlineConnectionModeScene>(
                    container
                )

                waitForButton(
                    Strings.onlineJoin
                )

                waitForButton(
                    Strings.onlineCreate
                )

                assertEquals(
                    false,
                    ServerConnectionService.client
                        ?.checkConnectionStatus()
                )

                assertNull(
                    server.lastWorldCreationRequest
                )
            } finally {
                cleanConnectionState()
                server.stop()
            }
        }

    @Test
    fun settingsOnlineButtonTextFollowsOnlineMode() =
        viewsTest {
            val previousOnlinePlay =
                onlinePlay

            cleanConnectionState()

            val (graph, level) =
                createSettingsData()

            try {
                val container =
                    sceneContainer()

                onlinePlay =
                    false

                container.changeTo {
                    SettingsScene(
                        roadGraph = graph,
                        roadLevel = level,
                        currentPage = 2
                    )
                }

                waitForScene<SettingsScene>(
                    container
                ) {
                    it.currentPage == 2
                }

                waitForButton(
                    Strings.settingsConnectOnline
                )

                waitForNoText(
                    Strings.settingsChangeWorldField
                )

                onlinePlay =
                    true

                container.changeTo {
                    SettingsScene(
                        roadGraph = graph,
                        roadLevel = level,
                        currentPage = 2
                    )
                }

                waitForScene<SettingsScene>(
                    container
                ) {
                    it.currentPage == 2
                }

                waitForButton(
                    Strings.settingsChangeWorldField
                )

                waitForNoText(
                    Strings.settingsConnectOnline
                )
            } finally {
                onlinePlay =
                    previousOnlinePlay

                cleanConnectionState()
            }
        }

    @Test
    fun settingsOnlineConnectFailureKeepsOfflineGameActive() =
        viewsTest {
            val previousOnlinePlay =
                onlinePlay

            val server =
                TrafficServerFixture(
                    worldStatus =
                        HttpStatusCode
                            .ServiceUnavailable
                )

            server.start()
            cleanConnectionState()

            val (graph, level) =
                createSettingsData()

            try {
                onlinePlay =
                    false

                val container =
                    sceneContainer()

                container.changeTo {
                    SettingsScene(
                        roadGraph = graph,
                        roadLevel = level,
                        currentPage = 2,
                        serverClientFactory = {
                            ServerConnectionClient(
                                httpBaseUrl =
                                    server.baseUrl
                            )
                        }
                    )
                }

                waitForScene<SettingsScene>(
                    container
                ) {
                    it.currentPage == 2
                }

                waitForButton(
                    Strings.settingsConnectOnline
                ).simulateClick()

                waitUntil(
                    "Temporary client was not cleared."
                ) {
                    ServerConnectionService.client ==
                        null
                }

                waitForText(
                    Strings
                        .settingsOnlineConnectFailedTitle
                )

                waitForText(
                    Strings
                        .settingsOnlineConnectFailedMessage
                )

                waitForButton(
                    Strings.retry
                )

                assertTrue(
                    !onlinePlay
                )

                assertNull(
                    ServerConnectionService.client
                )

                assertTrue(
                    container.currentScene
                        is SettingsScene
                )
            } finally {
                onlinePlay =
                    previousOnlinePlay

                cleanConnectionState()
                server.stop()
            }
        }

    @Test
    fun offlineSettingsJoinOpensJoinSelectionAndKeepsOfflineUntilFieldConnect() =
        viewsTest {
            val previousOnlinePlay =
                onlinePlay

            val server =
                TrafficServerFixture()

            server.start()
            cleanConnectionState()

            val (graph, level) =
                createSettingsData()

            try {
                onlinePlay =
                    false

                val container =
                    sceneContainer()

                container.changeTo {
                    SettingsScene(
                        roadGraph = graph,
                        roadLevel = level,
                        currentPage = 2,
                        serverClientFactory = {
                            ServerConnectionClient(
                                httpBaseUrl =
                                    server.baseUrl
                            )
                        }
                    )
                }

                waitForScene<SettingsScene>(
                    container
                )

                waitForButton(
                    Strings.settingsConnectOnline
                ).simulateClick()

                waitForScene<OnlineConnectionModeScene>(
                    container
                )

                waitForButton(
                    Strings.onlineJoin
                ).simulateClick()

                waitForScene<JoinWorldFieldSelectionScene>(
                    container
                )

                assertTrue(
                    !onlinePlay
                )

                assertNull(
                    ServerConnectionService.client
                        ?.getConnectedFieldId()
                )
            } finally {
                onlinePlay =
                    previousOnlinePlay

                cleanConnectionState()
                server.stop()
            }
        }

    @Test
    fun offlineSettingsCreateOpensCreateFieldSelectionAndKeepsOfflineUntilFieldConnect() =
        viewsTest {
            val previousOnlinePlay =
                onlinePlay

            val previousClient =
                ServerConnectionService.client

            val server =
                TrafficServerFixture()

            server.start()
            cleanConnectionState()

            val (graph, level) =
                createSettingsData()

            try {
                onlinePlay =
                    false

                val container =
                    sceneContainer()

                container.changeTo {
                    SettingsScene(
                        roadGraph = graph,
                        roadLevel = level,
                        currentPage = 2,
                        serverClientFactory = {
                            ServerConnectionClient(
                                httpBaseUrl =
                                    server.baseUrl
                            )
                        }
                    )
                }

                waitForScene<SettingsScene>(
                    container
                )

                views.stage.delay(
                    100.milliseconds
                )

                waitForButton(
                    Strings.settingsConnectOnline
                ).simulateClick()

                views.stage.delay(
                    100.milliseconds
                )

                waitForScene<OnlineConnectionModeScene>(
                    container
                )

                views.stage.delay(
                    100.milliseconds
                )

                waitForButton(
                    Strings.onlineCreate
                ).simulateClick()

                views.stage.delay(
                    100.milliseconds
                )

                waitForScene<CreateWorldFieldSelectionScene>(
                    container
                )

                waitForButton(
                    Strings.onlineCancel
                )

                waitForButton(
                    Strings.onlineContinue
                )

                assertTrue(
                    !onlinePlay
                )

                assertNotNull(
                    ServerConnectionService.client
                )

                assertNull(
                    ServerConnectionService.client
                        ?.getConnectedFieldId()
                )
            } finally {
                onlinePlay =
                    previousOnlinePlay

                ServerConnectionService.client =
                    previousClient

                cleanConnectionState()
                server.stop()
            }
        }

    @Test
    fun createButtonPostsWorldWithConfiguredDimensions() =
        viewsTest {
            val server =
                TrafficServerFixture()

            server.start()

            val client =
                ServerConnectionClient(
                    httpBaseUrl =
                        server.baseUrl
                )

            ServerConnectionService.client =
                client

            try {
                val container =
                    sceneContainer()

                container.changeTo {
                    OnlineConnectionModeScene()
                }

                waitForScene<OnlineConnectionModeScene>(
                    container
                )

                waitForButton(
                    Strings.onlineCreate
                ).simulateClick()

                waitUntil(
                    "World creation request was not recorded."
                ) {
                    server.lastWorldCreationRequest !=
                        null
                }

                assertEquals(
                    "2",
                    server.lastWorldCreationRequest
                        ?.get("columns")
                        ?.jsonPrimitive
                        ?.content
                )

                assertEquals(
                    "2",
                    server.lastWorldCreationRequest
                        ?.get("rows")
                        ?.jsonPrimitive
                        ?.content
                )
            } finally {
                cleanConnectionState()
                server.stop()
            }
        }

    @Test
    fun createFieldSelectionShowsReturnedWorldId() =
        viewsTest {
            val server =
                TrafficServerFixture()

            server.start()

            val client =
                ServerConnectionClient(
                    httpBaseUrl =
                        server.baseUrl
                )

            ServerConnectionService.client =
                client

            try {
                client.prepareCreatedWorld(
                    worldId = "world-1",
                    columns = 2,
                    rows = 2
                )

                val container =
                    sceneContainer()

                container.changeTo {
                    CreateWorldFieldSelectionScene(
                        "world-1"
                    )
                }

                waitForScene<CreateWorldFieldSelectionScene>(
                    container
                )

                waitForText(
                    Strings.onlineCreatedWorldTitle(
                        "world-1"
                    )
                )

                waitForText(
                    Strings.onlineContinue
                )
            } finally {
                cleanConnectionState()
                server.stop()
            }
        }
}
