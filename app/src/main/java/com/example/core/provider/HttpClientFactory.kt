package com.example.core.provider

import com.example.core.model.AuthScheme
import com.example.core.model.ProviderProfile
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.net.URI
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Builds OkHttp clients enforcing HTTPS (unless user allows cleartext for local loopback/LAN hosts),
 * using the system trust store plus an optional user-imported CA certificate.
 * Never attaches secret-logging interceptors.
 */
class HttpClientFactory(
    private val customCaLookup: (alias: String) -> String? = { null },
    private val globalAllowCleartextLocal: () -> Boolean = { true }
) {
    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun clientFor(profile: ProviderProfile): OkHttpClient {
        val builder = baseClient.newBuilder()
            .connectTimeout(profile.timeoutSeconds.coerceIn(5, 300).toLong(), TimeUnit.SECONDS)
            .readTimeout(profile.timeoutSeconds.coerceIn(10, 600).toLong(), TimeUnit.SECONDS)
            .writeTimeout(profile.timeoutSeconds.coerceIn(10, 300).toLong(), TimeUnit.SECONDS)

        if (profile.customCaAlias.isNotBlank()) {
            val pem = customCaLookup(profile.customCaAlias)
            if (!pem.isNullOrBlank()) {
                val (socketFactory, trustManager) = buildSslWithCustomCa(pem)
                builder.sslSocketFactory(socketFactory, trustManager)
            }
        }
        return builder.build()
    }

    fun validateUrlSecurity(url: String, profile: ProviderProfile) {
        val uri = runCatching { URI(url) }.getOrNull()
            ?: throw ProviderException(
                com.example.core.model.ProviderErrorInfo(null, "Invalid endpoint URL: $url", url)
            )
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme != "https" && scheme != "http") {
            throw ProviderException(
                com.example.core.model.ProviderErrorInfo(null, "Unsupported URL scheme '$scheme'. Use https://.", url)
            )
        }
        if (scheme == "http") {
            val isLocalHost = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" ||
                host.startsWith("192.168.") || host.startsWith("10.")
            val allowed = profile.allowCleartextLocal && globalAllowCleartextLocal() && isLocalHost
            if (!allowed) {
                throw ProviderException(
                    com.example.core.model.ProviderErrorInfo(
                        null,
                        "HTTP blocked for security. Use HTTPS, or enable cleartext for local hosts in provider settings.",
                        url
                    )
                )
            }
        }
    }

    fun applyAuthHeaders(
        builder: Request.Builder,
        profile: ProviderProfile,
        apiKey: String
    ): Request.Builder {
        if (apiKey.isNotBlank()) {
            when (profile.authScheme) {
                AuthScheme.BEARER -> builder.header("Authorization", "Bearer $apiKey")
                AuthScheme.X_API_KEY -> builder.header("x-api-key", apiKey)
                AuthScheme.API_KEY -> builder.header("api-key", apiKey)
                AuthScheme.CUSTOM_HEADER -> {
                    val h = profile.customAuthHeader.trim()
                    if (h.isNotEmpty()) builder.header(h, apiKey)
                }
                AuthScheme.NONE -> Unit
            }
        }
        profile.extraHeaders.forEach { (k, v) ->
            if (k.isNotBlank()) builder.header(k.trim(), v)
        }
        return builder
    }

    private fun buildSslWithCustomCa(pem: String): Pair<javax.net.ssl.SSLSocketFactory, X509TrustManager> {
        val cf = CertificateFactory.getInstance("X.509")
        val certs = cf.generateCertificates(ByteArrayInputStream(pem.toByteArray(Charsets.UTF_8)))
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }

        // Seed with system trusted CAs first
        val systemKs = KeyStore.getInstance("AndroidCAStore").apply { load(null, null) }
        val aliases = systemKs.aliases()
        var i = 0
        while (aliases.hasMoreElements()) {
            val a = aliases.nextElement()
            systemKs.getCertificate(a)?.let { ks.setCertificateEntry("sys_${i++}", it) }
        }
        certs.forEachIndexed { idx, cert ->
            ks.setCertificateEntry("custom_ca_$idx", cert)
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(ks)
        }
        val tm = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
        return ctx.socketFactory to tm
    }
}
