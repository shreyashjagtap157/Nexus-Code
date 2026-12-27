package com.example.core.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Optional GET-only web fetcher gated by Settings toggle and domain allowlist.
 * Blocks loopback, private, and link-local IP ranges.
 */
class WebFetcher {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    suspend fun fetchText(
        url: String,
        allowlistDomains: Set<String>,
        maxChars: Int = 16_000
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase()
            require(scheme == "https") { "Only https:// URLs are allowed for fetch_url." }
            val host = uri.host?.lowercase() ?: throw IllegalArgumentException("Missing host in URL.")
            if (allowlistDomains.isEmpty()) {
                throw SecurityException("No allowed domains configured. Add domains in Settings -> Web tools.")
            }
            val allowed = allowlistDomains.any { d ->
                val clean = d.trim().lowercase().removePrefix("*.")
                host == clean || host.endsWith(".$clean")
            }
            if (!allowed) {
                throw SecurityException("Domain '$host' is not in your Settings allowlist.")
            }
            val addrs = runCatching { InetAddress.getAllByName(host) }.getOrDefault(emptyArray())
            for (addr in addrs) {
                if (addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress) {
                    throw SecurityException("Blocked private or loopback address resolution for '$host'.")
                }
            }
            val req = Request.Builder().url(url).get().header("User-Agent", "AnvilCode/1.0").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code} fetching $url")
                }
                val raw = resp.body?.string().orEmpty()
                val text = raw
                    .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (text.length > maxChars) {
                    text.take(maxChars) + "\n... [TRUNCATED: showed $maxChars of ${text.length} chars]"
                } else text
            }
        }
    }
}
