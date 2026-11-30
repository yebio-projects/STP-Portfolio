package serviceTest

import service.server.ServerTrustStore
import java.security.cert.X509Certificate
import java.time.Instant
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ServerTrustStoreTest {
    @Test
    fun bundledServerCertificateLoadsFromClasspathResource() {
        val certificate = ServerTrustStore.certificate()
        val trustManager = ServerTrustStore.trustManager()

        assertNotNull(trustManager)
        assertEquals(
            "EB8A0313C204273D6530AFAC43232D9CDE06814D",
            ServerTrustStore.sha1Thumbprint(certificate)
        )
    }

    @Test
    fun bundledServerCertificateMatchesExpectedTrafficSimHost() {
        val certificate = ServerTrustStore.certificate()

        certificate.checkValidity(Date.from(Instant.parse("2026-07-17T00:00:00Z")))
        assertTrue(dnsSubjectAlternativeNames(certificate).contains("traficsim.se.uni-kassel.de"))
    }

    private fun dnsSubjectAlternativeNames(certificate: X509Certificate): List<String> {
        return certificate.subjectAlternativeNames
            .orEmpty()
            .filter { entry -> entry.firstOrNull() == DNS_SAN_TYPE }
            .mapNotNull { entry -> entry.getOrNull(1) as? String }
    }

    private companion object {
        const val DNS_SAN_TYPE = 2
    }
}
