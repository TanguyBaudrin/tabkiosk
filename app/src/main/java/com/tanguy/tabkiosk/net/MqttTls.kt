package com.tanguy.tabkiosk.net

import java.io.ByteArrayInputStream
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory

/**
 * FEAT-018: TLS for a private broker.
 * - CA (PEM, one or more certificates): replaces the system trust store for this connection.
 * - Client certificate (PEM) + private key (PEM PKCS#8 `BEGIN PRIVATE KEY`, RSA or EC):
 *   mutual TLS. Convert a PKCS#1 key with `openssl pkcs8 -topk8 -nocrypt -in key.pem`.
 * Hostname verification stays on (Paho default).
 */
object MqttTls {

    /** Null when nothing custom is configured: Paho then uses the system defaults. */
    fun socketFactory(caPem: String, certPem: String, keyPem: String): SSLSocketFactory? {
        if (caPem.isBlank() && certPem.isBlank() && keyPem.isBlank()) return null
        if (certPem.isBlank() != keyPem.isBlank()) {
            throw IllegalArgumentException("client certificate and key must be set together")
        }

        val trustManagers = if (caPem.isNotBlank()) {
            val store = emptyStore()
            parseCertificates(caPem).forEachIndexed { i, cert -> store.setCertificateEntry("ca$i", cert) }
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                .apply { init(store) }.trustManagers
        } else {
            null
        }

        val keyManagers = if (certPem.isNotBlank()) {
            val chain = parseCertificates(certPem)
            val store = emptyStore()
            store.setKeyEntry("client", parseKey(keyPem), CharArray(0), chain.toTypedArray())
            KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                .apply { init(store, CharArray(0)) }.keyManagers
        } else {
            null
        }

        return SSLContext.getInstance("TLS")
            .apply { init(keyManagers, trustManagers, null) }
            .socketFactory
    }

    fun parseCertificates(pem: String): List<Certificate> {
        val certs = CertificateFactory.getInstance("X.509")
            .generateCertificates(ByteArrayInputStream(pem.trim().toByteArray()))
            .toList()
        if (certs.isEmpty()) throw IllegalArgumentException("no certificate in PEM")
        return certs
    }

    fun parseKey(pem: String): PrivateKey {
        if (pem.contains("BEGIN RSA PRIVATE KEY") || pem.contains("BEGIN EC PRIVATE KEY")) {
            throw IllegalArgumentException("PKCS#1/SEC1 key: convert to PKCS#8 (openssl pkcs8 -topk8 -nocrypt)")
        }
        if (pem.contains("ENCRYPTED")) throw IllegalArgumentException("encrypted keys are not supported")
        val body = pem.lineSequence()
            .filterNot { it.startsWith("-----") }
            .joinToString("") { it.trim() }
        val spec = PKCS8EncodedKeySpec(Base64.getDecoder().decode(body))
        for (algorithm in listOf("RSA", "EC")) {
            runCatching { return KeyFactory.getInstance(algorithm).generatePrivate(spec) }
        }
        throw IllegalArgumentException("unsupported private key (RSA or EC PKCS#8 expected)")
    }

    private fun emptyStore(): KeyStore =
        KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
}
