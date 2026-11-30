package service.server

import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

object ServerTrustStore {
    const val SERVER_CERTIFICATE_RESOURCE: String = "certificates/traficsim.crt"

    private const val SERVER_CERTIFICATE_ALIAS = "traficsim-server"
    private const val X509_TYPE = "X.509"
    private const val SHA1_ALGORITHM = "SHA-1"

    fun trustManager(resourcePath: String = SERVER_CERTIFICATE_RESOURCE): X509TrustManager {
        return trustManagerFor(certificate(resourcePath), SERVER_CERTIFICATE_ALIAS)
    }

    fun certificate(resourcePath: String = SERVER_CERTIFICATE_RESOURCE): X509Certificate {
        val certificateStream = ServerTrustStore::class.java.classLoader
            .getResourceAsStream(resourcePath)
            ?: throw IllegalStateException(
                "Could not load bundled server certificate from classpath resource $resourcePath"
            )

        return certificateStream.use { stream ->
            try {
                CertificateFactory.getInstance(X509_TYPE)
                    .generateCertificate(stream) as X509Certificate
            } catch (cause: Exception) {
                throw IllegalStateException(
                    "Could not parse bundled server certificate from classpath resource $resourcePath",
                    cause
                )
            }
        }
    }

    fun trustManagerFor(
        certificate: X509Certificate,
        alias: String = SERVER_CERTIFICATE_ALIAS
    ): X509TrustManager {
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType())
        keyStore.load(null, null)
        keyStore.setCertificateEntry(alias, certificate)

        val trustManagerFactory = TrustManagerFactory.getInstance(
            TrustManagerFactory.getDefaultAlgorithm()
        )
        trustManagerFactory.init(keyStore)

        return trustManagerFactory.trustManagers
            .filterIsInstance<X509TrustManager>()
            .singleOrNull()
            ?: throw IllegalStateException("Could not create X509TrustManager for bundled server certificate")
    }

    fun sha1Thumbprint(certificate: X509Certificate): String {
        val digest = MessageDigest.getInstance(SHA1_ALGORITHM)
            .digest(certificate.encoded)
        return digest.joinToString(separator = "") { byte -> "%02X".format(byte) }
    }
}
