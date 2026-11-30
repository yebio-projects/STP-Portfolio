package scenes

import io.ktor.http.HttpStatusCode
import korlibs.korge.scene.sceneContainer
import korlibs.korge.time.delay
import korlibs.time.milliseconds
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import model.Graph
import model.Level
import model.Sink
import model.Source
import service.server.ServerConnectionClient
import service.server.ServerConnectionService
import testsupport.TrafficServerFixture
import utils.Constants
import utils.Strings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OnlineConnectionScenesTest : SceneUiTestBase() {

    private suspend fun cleanConnectionState() {
        val client = ServerConnectionService.client

        try {
            client?.close()
        } catch (_: Throwable) {
            // The test client may never have completed a connection.
        }

        ServerConnectionService.client = null
        ServerConnectionService.clearConnectionLoss()
    }

    @Test
    fun onlineModeReturnsEarlyWithoutClient() = viewsTest {
        cleanConnectionState()

        try {
            val container = sceneContainer()

            container.changeTo {
                OnlineConnectionModeScene()
            }

            waitForScene<OnlineConnectionModeScene>(
                container
            )

            assertFalse(
                Strings.onlineSelectionTitle in currentTexts()
            )

            assertFalse(
                Strings.onlineCreate in currentTexts()
            )

            assertFalse(
                Strings.onlineJoin in currentTexts()
            )
        } finally {
            cleanConnectionState()
        }
    }

    @Test
    fun createAndJoinScenesReturnEarlyWithoutClient() =
        viewsTest {
            cleanConnectionState()

            try {
                val container = sceneContainer()

                container.changeTo {
                    CreateWorldFieldSelectionScene(
                        "missing-client-world"
                    )
                }

                waitForScene<CreateWorldFieldSelectionScene>(
                    container
                )

                assertFalse(
                    Strings.onlineCreatedWorldTitle(
                        "missing-client-world"
                    ) in currentTexts()
                )

                container.changeTo {
                    JoinWorldFieldSelectionScene()
                }

                waitForScene<JoinWorldFieldSelectionScene>(
                    container
                )

                assertFalse(
                    Strings.onlineWorldLabel in currentTexts()
                )
            } finally {
                cleanConnectionState()
            }
        }

    @Test
    fun onlineModeDisplaysCreateJoinAndDimensionControls() =
        viewsTest {
            val server = TrafficServerFixture()
            server.start()

            val client = ServerConnectionClient(
                httpBaseUrl = server.baseUrl
            )

            ServerConnectionService.client = client

            try {
                val container = sceneContainer()

                container.changeTo {
                    OnlineConnectionModeScene()
                }

                waitForScene<OnlineConnectionModeScene>(
                    container
                )

                waitForText(Strings.onlineSelectionTitle)
                waitForText(Strings.onlineColumns)
                waitForText(Strings.onlineRows)

                waitForButton(Strings.onlineCreate)
                waitForButton(Strings.onlineJoin)
                waitForButton("+")
                waitForButton("-")

                val texts = currentTexts()

                assertTrue(
                    Strings.onlineSelectionTitle in texts
                )

                assertTrue(Strings.onlineColumns in texts)
                assertTrue(Strings.onlineRows in texts)
                assertTrue(Strings.onlineCreate in texts)
                assertTrue(Strings.onlineJoin in texts)
                assertTrue("2" in texts)
            } finally {
                cleanConnectionState()
                server.stop()
            }
        }

    @Test
    fun createButtonCreatesDefaultTwoByTwoWorld() =
        viewsTest {
            val server = TrafficServerFixture()
            server.start()

            val client = ServerConnectionClient(
                httpBaseUrl = server.baseUrl
            )

            ServerConnectionService.client = client

            try {
                val container = sceneContainer()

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
                    server.lastWorldCreationRequest != null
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

                waitForScene<CreateWorldFieldSelectionScene>(
                    container
                )

                waitForText(
                    Strings.onlineCreatedWorldTitle("world-1")
                )

                waitForButton(Strings.onlineContinue)
            } finally {
                cleanConnectionState()
                server.stop()
            }
        }

    @Test
    fun failedWorldCreationDisplaysErrorPopup() =
        viewsTest {
            val server = TrafficServerFixture(
                worldStatus =
                    HttpStatusCode.ServiceUnavailable
            )

            server.start()

            val client = ServerConnectionClient(
                httpBaseUrl = server.baseUrl
            )

            ServerConnectionService.client = client

            try {
                val container = sceneContainer()

                container.changeTo {
                    OnlineConnectionModeScene()
                }

                waitForScene<OnlineConnectionModeScene>(
                    container
                )

                waitForButton(
                    Strings.onlineCreate
                ).simulateClick()

                waitForText(
                    Strings.onlineCreateFailedTitle
                )

                waitForButton(Strings.ok)

                assertTrue(
                    container.currentScene
                        is OnlineConnectionModeScene
                )

                assertSame(
                    client,
                    ServerConnectionService.client
                )
            } finally {
                cleanConnectionState()
                server.stop()
            }
        }

    @Test
    fun createdWorldFieldSelectionDisplaysReturnedWorld() =
        viewsTest {
            val server = TrafficServerFixture()
            server.start()

            val client = ServerConnectionClient(
                httpBaseUrl = server.baseUrl
            )

            ServerConnectionService.client = client

            try {
                client.prepareCreatedWorld(
                    worldId = "world-1",
                    columns = 2,
                    rows = 2
                )

                val container = sceneContainer()

                container.changeTo {
                    CreateWorldFieldSelectionScene(
                        worldId = "world-1"
                    )
                }

                waitForScene<CreateWorldFieldSelectionScene>(
                    container
                )

                waitForText(
                    Strings.onlineCreatedWorldTitle("world-1")
                )

                waitForButton(Strings.onlineContinue)

                assertTrue(
                    Strings.onlineCreatedWorldTitle("world-1")
                        in currentTexts()
                )
            } finally {
                cleanConnectionState()
                server.stop()
            }
        }
    @Test
    fun createWorldFieldSelectionNavigatesToSettingsScene() =
        viewsTest {
            val previousOnlinePlay =
                Constants.onlinePlay

            val server =
                TrafficServerFixture()

            server.start()

            val client =
                ServerConnectionClient(
                    httpBaseUrl =
                        server.baseUrl,
                    trustManagerProvider =
                        null
                )

            val graph =
                Graph()

            val level =
                Level(
                    1,
                    "Settings Return Test",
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

            try {
                Constants.onlinePlay =
                    false

                client.prepareCreatedWorld(
                    worldId = "world-1",
                    columns = 2,
                    rows = 2
                )

                ServerConnectionService.client =
                    client

                server.releaseWebSocketResponse
                    .complete(Unit)

                val container =
                    sceneContainer()

                container.changeTo {
                    CreateWorldFieldSelectionScene(
                        worldId = "world-1",
                        mode =
                            OnlineConnectionMode.Settings(
                                roadGraph = graph,
                                roadLevel = level,
                                returnPage = 2
                            )
                    )
                }

                waitForScene<CreateWorldFieldSelectionScene>(
                    container
                )

                waitForButton(
                    Strings.onlineContinue
                ).simulateClick()

                waitForScene<SettingsScene>(
                    container
                ) {
                    it.currentPage == 2
                }

                val message =
                    server.receiveJson()

                assertEquals(
                    "\"FIELD_CONNECT\"",
                    message["type"]
                        ?.toString()
                )

                assertEquals(
                    "\"field-0-0\"",
                    message["fieldId"]
                        ?.toString()
                )

                assertTrue(
                    Constants.onlinePlay
                )

                assertEquals(
                    "field-0-0",
                    client.getConnectedFieldId()
                )
            } finally {
                if (
                    !server.releaseWebSocketResponse
                        .isCompleted
                ) {
                    server.releaseWebSocketResponse
                        .complete(Unit)
                }

                Constants.onlinePlay =
                    previousOnlinePlay

                ServerConnectionService.client
                    ?.close()

                ServerConnectionService.client =
                    null

                ServerConnectionService
                    .clearConnectionLoss()

                server.stop()
            }
        }

    @Test
    fun cancellingCreatedWorldSelectionReturnsToSettingsAndClosesTemporaryClient() =
        viewsTest {
            val previousOnlinePlay =
                Constants.onlinePlay

            val server =
                TrafficServerFixture()

            server.start()

            val client =
                ServerConnectionClient(
                    httpBaseUrl =
                        server.baseUrl,
                    trustManagerProvider =
                        null
                )

            val graph =
                Graph()

            val level =
                Level(
                    1,
                    "Settings Cancel Test",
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

            try {
                Constants.onlinePlay =
                    false

                client.prepareCreatedWorld(
                    worldId = "world-1",
                    columns = 2,
                    rows = 2
                )

                ServerConnectionService.client =
                    client

                val container =
                    sceneContainer()

                container.changeTo {
                    CreateWorldFieldSelectionScene(
                        worldId = "world-1",
                        mode =
                            OnlineConnectionMode.Settings(
                                roadGraph = graph,
                                roadLevel = level,
                                returnPage = 2,
                                ownsTemporaryClient = true
                            )
                    )
                }

                waitForScene<CreateWorldFieldSelectionScene>(
                    container
                )

                waitForButton(
                    Strings.onlineCancel
                ).simulateClick()

                waitForScene<SettingsScene>(
                    container
                ) {
                    it.currentPage == 2
                }

                waitUntil(
                    "Temporary client was not cleared."
                ) {
                    ServerConnectionService.client ==
                        null
                }

                assertFalse(
                    Constants.onlinePlay
                )

                assertNull(
                    ServerConnectionService.client
                )
            } finally {
                Constants.onlinePlay =
                    previousOnlinePlay

                ServerConnectionService.client
                    ?.close()

                ServerConnectionService.client =
                    null

                ServerConnectionService
                    .clearConnectionLoss()

                server.stop()
            }
        }
}
