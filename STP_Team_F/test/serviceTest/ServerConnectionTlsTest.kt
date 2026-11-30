package serviceTest

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import service.server.ServerConnectionClient
import testsupport.TestCertificates
import testsupport.TlsTrafficServerFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerConnectionTlsTest {
    @Test
    fun httpsRequestsUseInjectedTrustStore() = runBlocking {
        val server = TlsTrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(
            httpBaseUrl = server.baseUrl,
            trustManagerProvider = { TestCertificates.serverTrustManager() }
        )

        try {
            val fields = client.prepareWorld()

            assertEquals(4, fields.size)
            assertEquals("field-0-0", fields.first().fieldId)
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun httpsRequestsWithoutMatchingTrustStoreFail() = runBlocking {
        val server = TlsTrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(
            httpBaseUrl = server.baseUrl,
            trustManagerProvider = null
        )

        try {
            assertFailsWith<Throwable> {
                client.prepareWorld()
            }
            Unit
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun wssConnectionUsesSameInjectedTrustStore() = runBlocking {
        val server = TlsTrafficServerFixture()
        server.start()
        val client = ServerConnectionClient(
            httpBaseUrl = server.baseUrl,
            trustManagerProvider = { TestCertificates.serverTrustManager() }
        )

        try {
            client.prepareWorld()
            val connection = async { client.connectToField("field-0-0") }

            val connectJson = server.receiveJson()
            assertEquals("FIELD_CONNECT", connectJson.getValue("type").jsonPrimitive.content)
            assertEquals("field-0-0", connectJson.getValue("fieldId").jsonPrimitive.content)
            assertFalse(client.checkConnectionStatus())

            server.releaseWebSocketResponse.complete(Unit)
            assertEquals("field-0-0", connection.await())
            assertTrue(client.checkConnectionStatus())
        } finally {
            client.close()
            server.stop()
        }
    }
}
