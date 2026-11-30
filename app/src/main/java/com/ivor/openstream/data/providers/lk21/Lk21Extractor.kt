
package com.ivor.cloudplay.data.providers.lk21

import com.ivor.openstream.data.providers.lk21.HydraxProxy
import android.util.Base64
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class Lk21Extractor {

    private val userAgent =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val abyssUrl = "https://abyssplayer.com"

    suspend fun extract(server: Lk21Server): List<Lk21Stream> =
        withContext(Dispatchers.IO) {
            try {
                when (server.type) {
                    Lk21ServerType.ABYSS -> extractAbyss(server)
                    Lk21ServerType.P2P -> extractP2P(server)
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

    private fun md5(value: String): String {
        return MessageDigest.getInstance("MD5")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private fun extractAbyss(
        server: Lk21Server
    ): List<Lk21Stream> {

        val pageRef = server.headers["Referer"] ?: "$abyssUrl/"

        val slug = extractSlug(server.embedUrl)
            ?: return emptyList()

        val request = Request.Builder()
            .url("$abyssUrl/?v=$slug")
            .header("User-Agent", userAgent)
            .header("Referer", pageRef)
            .header("Origin", abyssUrl)
            .header("Accept", "*/*")
            .build()

        val html = client.newCall(request).execute().use {
            if (!it.isSuccessful) return emptyList()
            it.body?.string() ?: return emptyList()
        }

        val datas = Regex(
            """datas\s*=\s*"([^"]+)""""
        ).find(html)?.groupValues?.get(1)
            ?: return emptyList()

        val decoded = String(
            Base64.decode(datas, Base64.DEFAULT),
            Charsets.ISO_8859_1
        )

        val data = JSONObject(decoded)

        val infoSlug = data.optString("slug").takeIf {
            it.isNotBlank() && it != "null"
        } ?: slug

        val md5Id = data.optString("md5_id")
        val userId = data.optString("user_id")
        val media = data.optString("media")

        if (md5Id.isBlank() || userId.isBlank() || media.isBlank()) {
            return emptyList()
        }

        val keyHex = md5("$userId:$infoSlug:$md5Id")
        val keyBytes = keyHex.toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance("AES/CTR/NoPadding")

        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(keyBytes.copyOfRange(0, 16))
        )

        val decrypted = cipher.doFinal(
            media.toByteArray(Charsets.ISO_8859_1)
        )

        val mediaJson = JSONObject(
            String(decrypted, Charsets.UTF_8)
        )

        val sources = mediaJson
            .optJSONObject("mp4")
            ?.optJSONArray("sources")
            ?: return emptyList()

        val streams = mutableListOf<Lk21Stream>()

        for (i in 0 until sources.length()) {

            val source = sources.optJSONObject(i) ?: continue

            val label = source.optString("label", "Unknown")
            val path = source.optString("path")
            val baseUrl = source.optString("url")
            val size = source.optLong("size", 0L)

            if (path.isBlank() || baseUrl.isBlank()) continue

            val sourceUrl =
                "${baseUrl.trimEnd('/')}/${path.trimStart('/')}"

            val filename = path.substringAfterLast("/")
            val filenameKey = md5(filename)
            val sourceId = HydraxProxy.sourceId(sourceUrl)

            HydraxProxy.start()

            if (HydraxProxy.port <= 0) continue

            val encodedUrl = Base64.encodeToString(
                sourceUrl.toByteArray(Charsets.UTF_8),
                Base64.URL_SAFE or Base64.NO_WRAP
            )

            val proxyUrl =
                "http://127.0.0.1:${HydraxProxy.port}/?url=$encodedUrl" +
                "&key=$filenameKey&size=${if (size > 0) size else ""}" +
                "&sid=$sourceId"

            streams.add(
                Lk21Stream(
                    url = proxyUrl,
                    quality = label,
                    isM3u8 = false,
                    headers = emptyMap()
                )
            )
        }

        return streams
    }

    private fun extractP2P(
        server: Lk21Server
    ): List<Lk21Stream> {

        val cookieJar = SessionCookieJar()

        val sessionClient = client.newBuilder()
            .cookieJar(cookieJar)
            .followRedirects(true)
            .build()

        val pageRequest = Request.Builder()
            .url(server.embedUrl)
            .header("User-Agent", userAgent)
            .header(
                "Accept",
                "text/html,application/xhtml+xml,*/*;q=0.8"
            )
            .apply {
                server.headers["Referer"]
                    ?.takeIf { it.isNotBlank() }
                    ?.let { header("Referer", it) }
            }
            .build()

        val playerUrl = sessionClient.newCall(pageRequest)
            .execute().use {
                if (!it.isSuccessful) return emptyList()
                it.body?.string()
                it.request.url.toString()
            }

        val playerUri = URI(playerUrl)

        val scheme = playerUri.scheme
            ?: return emptyList()

        val host = playerUri.host
            ?: return emptyList()

        val playerOrigin = buildString {
            append("$scheme://$host")
            if (playerUri.port > 0) {
                append(":${playerUri.port}")
            }
        }

        val slug = playerUri.path
            ?.trimEnd('/')
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: return emptyList()

        val verifyRequest = Request.Builder()
            .url("$playerOrigin/verify/$slug")
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")
            .header("Origin", playerOrigin)
            .header("Referer", playerUrl)
            .get()
            .build()

        val verifyJson = sessionClient.newCall(verifyRequest)
            .execute().use {
                if (!it.isSuccessful) return emptyList()
                JSONObject(it.body?.string() ?: return emptyList())
            }

        val status = verifyJson.optString("status")

        if (!status.equals("success", ignoreCase = true)) {
            return emptyList()
        }

        val mediaUrl = verifyJson.optString("fileUrl")

        if (!mediaUrl.startsWith("https://") &&
            !mediaUrl.startsWith("http://")
        ) {
            return emptyList()
        }

        val isM3u8 = mediaUrl.substringBefore("?")
            .endsWith(".m3u8", ignoreCase = true)

        return listOf(
            Lk21Stream(
                url = mediaUrl,
                quality = "Auto",
                isM3u8 = isM3u8,
                headers = emptyMap()
            )
        )
    }

    private fun extractSlug(url: String): String? {

        val vParam = Regex(
            """[?&]v=([a-zA-Z0-9_-]+)"""
        ).find(url)?.groupValues?.get(1)

        if (!vParam.isNullOrBlank()) return vParam

        Regex(
            """(?:e|embed|v|play)/([a-zA-Z0-9_-]{6,20})"""
        ).find(url)?.groupValues?.get(1)?.let {
            return it
        }

        return url.substringBefore("?")
            .trimEnd('/')
            .substringAfterLast('/')
            .takeIf {
                it.matches(Regex("[a-zA-Z0-9_-]{6,20}"))
            }
    }

    private class SessionCookieJar : CookieJar {

        private val cookies = mutableListOf<Cookie>()

        override fun saveFromResponse(
            url: HttpUrl,
            cookies: List<Cookie>
        ) {
            synchronized(this.cookies) {
                cookies.forEach { incoming ->
                    this.cookies.removeAll {
                        it.name == incoming.name &&
                        it.domain == incoming.domain &&
                        it.path == incoming.path
                    }

                    if (incoming.expiresAt > System.currentTimeMillis()) {
                        this.cookies.add(incoming)
                    }
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            synchronized(cookies) {
                cookies.removeAll {
                    it.expiresAt <= System.currentTimeMillis()
                }

                return cookies.filter { it.matches(url) }
            }
        }
    }
}
