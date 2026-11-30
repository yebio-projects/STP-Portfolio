package testsupport

import service.server.ServerTrustStore
import java.io.File
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

object TestCertificates {
    private const val X509_TYPE = "X.509"
    private const val KEY_STORE_PATH = "test/certificates/traffic-test-server.p12"
    private const val CERTIFICATE_PATH = "test/certificates/traffic-test-server.crt"
    const val KEY_ALIAS: String = "traffic-test"
    const val PASSWORD: String = "changeit"

    fun serverKeyStore(): KeyStore {
        val keyStore = KeyStore.getInstance("PKCS12")
        File(KEY_STORE_PATH).inputStream().use { stream ->
            keyStore.load(stream, PASSWORD.toCharArray())
        }
        return keyStore
    }

    fun serverCertificate(): X509Certificate {
        return File(CERTIFICATE_PATH).inputStream().use { stream ->
            CertificateFactory.getInstance(X509_TYPE)
                .generateCertificate(stream) as X509Certificate
        }
    }

    fun serverTrustManager() = ServerTrustStore.trustManagerFor(
        certificate = serverCertificate(),
        alias = KEY_ALIAS
    )
}
