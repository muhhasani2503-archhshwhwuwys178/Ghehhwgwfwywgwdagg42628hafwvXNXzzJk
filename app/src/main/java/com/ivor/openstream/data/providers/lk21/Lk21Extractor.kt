package com.ivor.cloudplay.data.providers.lk21

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class Lk21Extractor {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun extract(server: Lk21Server): List<Lk21Stream> =
        withContext(Dispatchers.IO) {
            try {
                when (server.type) {
                    Lk21ServerType.TURBOVIP -> extractTurbo(server)
                    Lk21ServerType.P2P -> extractP2P(server)
                    Lk21ServerType.HOWNETWORK -> extractHowNetwork(server)
                    Lk21ServerType.HYDRAX -> extractHydrax(server)
                    Lk21ServerType.CAST -> extractCast(server)
                    Lk21ServerType.OTHER -> emptyList()
                }
            } catch (e: Exception) {
                emptyList()
            }
        }

    private fun extractTurbo(server: Lk21Server): List<Lk21Stream> {
    val playerUrl = server.embedUrl
    val wrapperReferer = server.headers["Referer"]
        ?: "https://playeriframe.sbs/"

    val request = Request.Builder()
        .url(playerUrl)
        .header(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36"
        )
        .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
        .header("Referer", wrapperReferer)
        .build()

    val html = client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return emptyList()
        response.body?.string() ?: return emptyList()
    }

    var mediaUrl = Regex("""data-hash="([^"]+)"""")
        .find(html)?.groupValues?.get(1)

    if (mediaUrl.isNullOrBlank()) {
        mediaUrl = Regex("""urlPlay\s*=\s*'([^']+)'""")
            .find(html)?.groupValues?.get(1)
    }

    if (mediaUrl.isNullOrBlank()) return emptyList()

    val finalUrl = when {
        mediaUrl.startsWith("//") -> "https:$mediaUrl"
        mediaUrl.startsWith("/") ->
            java.net.URI(playerUrl).resolve(mediaUrl).toString()
        else -> mediaUrl
    }

    return listOf(
        Lk21Stream(
            url = finalUrl,
            quality = "Auto",
            isM3u8 = !finalUrl.substringBefore("?")
                .endsWith(".mp4", ignoreCase = true),
            headers = mapOf(
                "User-Agent" to
                    "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36"
            )
        )
    )
}

    private fun extractP2P(server: Lk21Server): List<Lk21Stream> {
        // Implementasi P2P menyusul.
        return emptyList()
    }

    private fun extractHowNetwork(server: Lk21Server): List<Lk21Stream> {
        // Implementasi HowNetwork menyusul.
        return emptyList()
    }

    private fun extractHydrax(server: Lk21Server): List<Lk21Stream> {
        // Implementasi HYDRAX menyusul.
        return emptyList()
    }

    private fun extractCast(server: Lk21Server): List<Lk21Stream> {
        // Implementasi CAST menyusul.
        return emptyList()
    }
}