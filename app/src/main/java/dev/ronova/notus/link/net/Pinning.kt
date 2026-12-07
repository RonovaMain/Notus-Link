package dev.ronova.notus.link.net

import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Notus uses a self-signed certificate, so the usual certificate authorities cannot vouch for it. Instead the phone
 * remembers the certificate's SHA-256 fingerprint when the server is added (from the QR code, or after the person
 * confirmed it) and later accepts only a certificate with exactly that fingerprint. Everything is encrypted with TLS,
 * and nobody else on the Wi-Fi can pose as the computer.
 */
object Pinning {
    private val factories = HashMap<String, SSLSocketFactory>()

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { b -> "%02x".format(b) }

    /** "ab12…" -> "AB:12:…" for showing to a person. */
    fun pretty(fp: String): String = fp.uppercase().chunked(2).joinToString(":")

    /** The whole fingerprint in 4 lines of 8 bytes: the same layout as in Notus on the PC, so the two are easy to compare. */
    fun prettyLines(fp: String, perLine: Int = 8): String =
        fp.uppercase().chunked(2).chunked(perLine).joinToString("\n") { line -> line.joinToString(":") }

    @Synchronized
    fun socketFactory(fingerprint: String): SSLSocketFactory {
        val fp = fingerprint.lowercase()
        return factories.getOrPut(fp) {
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}

                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                    if (chain.isEmpty() || sha256Hex(chain[0].encoded) != fp) {
                        throw CertificateException("the certificate does not match the pinned fingerprint")
                    }
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, arrayOf<TrustManager>(tm), null)
            ctx.socketFactory
        }
    }

    /**
     * Opens a TLS handshake only to read the certificate's fingerprint (nothing is sent: no key, no data).
     * The caller must show the fingerprint to the person before trusting it.
     */
    fun probe(host: String, port: Int): String {
        var captured = ""
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                if (chain.isNotEmpty()) captured = sha256Hex(chain[0].encoded)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf<TrustManager>(tm), null)
        val sock = ctx.socketFactory.createSocket() as SSLSocket
        try {
            sock.connect(InetSocketAddress(host, port), 4000)
            sock.soTimeout = 4000
            sock.startHandshake()
        } finally {
            try { sock.close() } catch (e: Exception) { /* closed */ }
        }
        return captured
    }
}
