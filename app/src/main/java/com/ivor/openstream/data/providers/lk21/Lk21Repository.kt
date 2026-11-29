
package com.ivor.cloudplay.data.providers.lk21

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Lk21Repository @Inject constructor() {

    private val movieUrl = "https://tv13.lk21official.cc"
    private val seriesUrl = "https://dramamu.lk21.de"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val userAgent =
        "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"

    private fun request(
        url: String,
        referer: String
    ): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml,*/*")
            .header("Referer", referer)
            .build()

    private suspend fun fetch(
        url: String,
        referer: String
    ): String = withContext(Dispatchers.IO) {

        client.newCall(request(url, referer)).execute().use { response ->

            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: $url")
            }

            response.body?.string()
                ?: throw IOException("Halaman kosong: $url")
        }
    }

    // MOVIE CATALOG

    suspend fun getMovies(
        path: String = "latest"
    ): List<Lk21Movie> {

        val url = buildUrl(movieUrl, path)
        val html = fetch(url, "$movieUrl/")

        return parseMovies(html, url)
    }

    private fun parseMovies(
        html: String,
        pageUrl: String
    ): List<Lk21Movie> {

        val document = Jsoup.parse(html, pageUrl)

        return document.select("article:has(h3.poster-title)")
            .mapNotNull { card ->

                val titleElement =
                    card.selectFirst("h3.poster-title")
                        ?: return@mapNotNull null

                val title = cleanTitle(titleElement.text())

                val link = card.selectFirst("a[href]")
                    ?: return@mapNotNull null

                val detail = absoluteUrl(
                    pageUrl,
                    link.attr("href")
                )

                if (detail.isBlank()) {
                    return@mapNotNull null
                }

                val poster = extractPoster(card, pageUrl)
                val year = extractYear(card.text())

                Lk21Movie(
                    id = detail,
                    title = title,
                    detailUrl = detail,
                    posterUrl = poster,
                    year = year
                )
            }
            .distinctBy { it.detailUrl }
    }

    // SERIES CATALOG

    suspend fun getSeries(
        path: String = "latest-series"
    ): List<Lk21Series> {

        val url = buildUrl(seriesUrl, path)
        val html = fetch(url, "$seriesUrl/")

        return parseSeries(html, url)
    }

    private fun parseSeries(
        html: String,
        pageUrl: String
    ): List<Lk21Series> {

        val document = Jsoup.parse(html, pageUrl)

        return document.select("article:has(h3.poster-title)")
            .mapNotNull { card ->

                val titleElement =
                    card.selectFirst("h3.poster-title")
                        ?: return@mapNotNull null

                val title = cleanTitle(titleElement.text())

                val link = card.selectFirst("a[href]")
                    ?: return@mapNotNull null

                val detail = absoluteUrl(
                    pageUrl,
                    link.attr("href")
                )

                if (detail.isBlank()) {
                    return@mapNotNull null
                }

                val poster = extractPoster(card, pageUrl)
                val year = extractYear(card.text())

                Lk21Series(
                    id = detail,
                    title = title,
                    detailUrl = detail,
                    posterUrl = poster,
                    year = year
                )
            }
            .distinctBy { it.detailUrl }
    }

    // SERIES DETAILS

    suspend fun getSeriesDetails(
        url: String
    ): Lk21Series = withContext(Dispatchers.IO) {

        val html = fetch(url, "$seriesUrl/")
        val document = Jsoup.parse(html, url)

        val title = document.selectFirst("h1")
            ?.text()
            ?.trim()
            ?: document.title()
                .substringBefore(" - ")
                .trim()

        val poster = document.selectFirst(
            "meta[property=og:image]"
        )?.attr("content")
            ?.takeIf { it.isNotBlank() }
            ?: document.selectFirst("img[itemprop=image]")
                ?.let { image ->
                    image.attr("src")
                        .takeIf { it.isNotBlank() }
                        ?.let { absoluteUrl(url, it) }
                }

        val description = document.selectFirst(
            "meta[property=og:description]"
        )?.attr("content")
            ?.takeIf { it.isNotBlank() }
            ?: document.selectFirst(
                ".description, .desc, .entry-content"
            )?.text()

        val year = extractYear(document.text())

        val seasons = parseSeasons(document)

        Lk21Series(
            id = url,
            title = title,
            detailUrl = url,
            posterUrl = poster,
            year = year,
            description = description,
            seasons = seasons
        )
    }

    // SEASONS AND EPISODES

    private fun parseSeasons(
        document: Document
    ): List<Lk21Season> {

        val seasonElement =
            document.selectFirst("#season-data")
                ?: return emptyList()

        val json = seasonElement.data()
            .ifBlank { seasonElement.html() }
            .trim()

        if (json.isBlank()) return emptyList()

        return try {

            val root = JSONObject(json)
            val seasons = mutableListOf<Lk21Season>()

            val keys = root.keys()

            while (keys.hasNext()) {

                val key = keys.next()
                val seasonNumber = key.toIntOrNull()
                    ?: continue

                val episodeArray = root.optJSONArray(key)
                    ?: continue

                val episodes = mutableListOf<Lk21Episode>()

                for (index in 0 until episodeArray.length()) {

                    val item = episodeArray.optJSONObject(index)
                        ?: continue

                    val slug = item.optString("slug")
                        .takeIf { it.isNotBlank() }
                        ?: continue

                    val episodeNumber = item.optInt(
                        "episode_no",
                        index + 1
                    )

                    val episodeSeason = item.optInt(
                        "s",
                        seasonNumber
                    )

                    val episodeTitle = item.optString(
                        "title",
                        "Episode $episodeNumber"
                    )

                    val episodeUrl = absoluteUrl(
                        seriesUrl,
                        slug
                    )

                    episodes.add(
                        Lk21Episode(
                            id = slug,
                            title = episodeTitle,
                            episodeNumber = episodeNumber,
                            seasonNumber = episodeSeason,
                            episodeUrl = episodeUrl
                        )
                    )
                }

                seasons.add(
                    Lk21Season(
                        seasonNumber = seasonNumber,
                        title = "Season $seasonNumber",
                        episodes = episodes.sortedBy {
                            it.episodeNumber
                        }
                    )
                )
            }

            seasons.sortedBy { it.seasonNumber }

        } catch (e: Exception) {
            throw IOException(
                "Gagal membaca data season: ${e.message}",
                e
            )
        }
    }

    // EPISODE SERVERS

    suspend fun getEpisodeServers(
        episodeUrl: String
    ): List<Lk21Server> = withContext(Dispatchers.IO) {

        val html = fetch(episodeUrl, "$seriesUrl/")
        val document = Jsoup.parse(html, episodeUrl)

        document.select(
            "#player-list a[data-server], " +
                ".server-list a[href], " +
                ".servers a[href], " +
                "[data-server][href]"
        )
            .mapNotNull { element ->
                parseServer(element, episodeUrl)
            }
            .distinctBy { it.embedUrl }
    }

    private fun parseServer(
        element: Element,
        pageUrl: String
    ): Lk21Server? {

        val rawUrl = element.attr("data-url")
            .ifBlank { element.attr("href") }

        if (rawUrl.isBlank()) return null

        val embedUrl = absoluteUrl(pageUrl, rawUrl)

        val serverId = element.attr("data-server")
            .ifBlank { element.attr("class") }
            .ifBlank { element.text().trim().lowercase() }

        val name = element.text().trim()
            .ifBlank { serverId.uppercase() }

        val type = when {

            serverId.contains("p2p", true) ||
                name.contains("p2p", true) -> {
                Lk21ServerType.P2P
            }

            serverId.contains("hydrax", true) ||
                name.contains("hydrax", true) ||
                serverId.contains("abyss", true) ||
                name.contains("abyss", true) -> {
                Lk21ServerType.HYDRAX
            }

            else -> return null
        }

        return Lk21Server(
            id = serverId,
            name = name,
            embedUrl = embedUrl,
            type = type
        )
    }

    // HELPERS

    private fun buildUrl(
        base: String,
        path: String
    ): String {

        val cleanPath = path.trim()

        return if (
            cleanPath.startsWith("http://") ||
            cleanPath.startsWith("https://")
        ) {
            cleanPath
        } else {
            "$base/${cleanPath.trimStart('/')}"
        }
    }

    private fun cleanTitle(
        value: String
    ): String {
        return value
            .trim()
            .replace(Regex("\\(\\d{4}\\)"), "")
            .trim()
    }

    private fun extractYear(
        value: String
    ): String? {
        return Regex("\\b(19|20)\\d{2}\\b")
            .find(value)
            ?.value
    }

    private fun extractPoster(
        card: Element,
        pageUrl: String
    ): String? {

        val image = card.selectFirst("img")
            ?: return null

        val source = image.attr("data-src")
            .ifBlank { image.attr("data-lazy-src") }
            .ifBlank { image.attr("data-original") }
            .ifBlank { image.attr("src") }

        return source
            .takeIf { it.isNotBlank() }
            ?.let { absoluteUrl(pageUrl, it) }
    }

    private fun absoluteUrl(
        base: String,
        value: String
    ): String {

        return try {
            URI(base).resolve(value).toString()
        } catch (_: Exception) {
            value
        }
    }
}
