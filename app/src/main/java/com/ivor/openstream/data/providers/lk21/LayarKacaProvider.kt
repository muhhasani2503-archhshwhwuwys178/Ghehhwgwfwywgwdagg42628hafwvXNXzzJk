
package com.ivor.cloudplay.data.providers.lk21

import com.ivor.cloudplay.data.providers.CatalogProvider
import com.ivor.cloudplay.data.providers.ProviderTitle
import com.ivor.cloudplay.data.providers.ProviderContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

class LayarKacaProvider @Inject constructor() : CatalogProvider {

    override val id = "lk21"
    override val name = "LK21"

    private val mainUrl = "https://tv13.lk21official.cc"
    private val seriesUrl = "https://dramamu.lk21.de"

    private data class Category(
        val id: String,
        val name: String,
        val path: String
    )

    private val categories = listOf(
        Category("latest", "Film Terbaru", "latest"),
        Category("popular", "Top Bulan Ini", "populer"),
        Category("action", "Action Terbaru", "genre/action"),
        Category("horror", "Horror Terbaru", "genre/horror"),
        Category("romance", "Romance Terbaru", "genre/romance"),
        Category("comedy", "Comedy Terbaru", "genre/comedy"),
        Category("korea", "Korea Terbaru", "country/south-korea"),
        Category("thailand", "Thailand Terbaru", "country/thailand"),
        Category("india", "India Terbaru", "country/india"),
        Category(
            "top-series",
            "Series Unggulan",
            "nontondrama?page=top-movie-today"
        ),
        Category(
            "latest-series",
            "Series Update",
            "nontondrama?page=latest-series"
        )
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun getCatalog(): Result<List<ProviderTitle>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val allTitles = mutableListOf<ProviderTitle>()
                val errors = mutableListOf<String>()

                for (category in categories) {
                    try {
                        val baseUrl = if (category.id.contains("series", ignoreCase = true) || category.id == "top-series") seriesUrl else mainUrl
                        val url = "$baseUrl/${category.path}"

                        val request = Request.Builder()
                            .url(url)
                            .header(
                                "User-Agent",
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36"
                            )
                            .header("Accept", "text/html,application/xhtml+xml")
                            .header("Referer", "$baseUrl/")
                            .build()

                        val html = client.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) {
                                throw IOException(
                                    "HTTP ${response.code} pada ${category.name}"
                                )
                            }

                            response.body?.string()
                                ?: throw IOException("Halaman kosong")
                        }

                        val document = Jsoup.parse(html, url)

                        val cards = document.select(
                            "article:has(h3.poster-title)"
                        )

                        val titles = cards.mapNotNull { card ->
                            parseCard(card, category)
                        }

                        if (titles.isEmpty()) {
                            errors.add("${category.name}: tidak ada film terbaca")
                        }

                        allTitles.addAll(titles)

                    } catch (e: Exception) {
                        errors.add("${category.name}: ${e.message}")
                    }
                }

                val result = allTitles.distinctBy {
                    "${it.categoryId}:${it.id}"
                }

                if (result.isEmpty()) {
                    throw IOException(
                        "Katalog LK21 kosong. " +
                            errors.joinToString("; ")
                    )
                }

                result
            }
        }

    private fun parseCard(
        element: Element,
        category: Category
    ): ProviderTitle? {

        val rawTitle = element
            .selectFirst("h3.poster-title")
            ?.text()
            ?.trim()
            ?: return null

        val link = element.selectFirst("a[href]") ?: return null

        val href = link.absUrl("href")
            .ifBlank { link.attr("href") }

        if (!href.startsWith("http")) return null

        val image = element.selectFirst("img[itemprop=image], img")

        val rawPoster = image?.let {
            it.attr("data-src")
                .ifBlank {
                    it.attr("data-lazy-src")
                        .ifBlank { it.attr("src") }
                }
        }

        val poster = rawPoster
            ?.takeIf { it.isNotBlank() }
            ?.let {
                when {
                    it.startsWith("//") -> "https:$it"
                    it.startsWith("http") -> it
                    else -> image?.absUrl("data-src")
                }
            }

        val cleanTitle = rawTitle
            .replace(Regex("\\(\\d{4}\\)"), "")
            .trim()

        if (cleanTitle.isBlank()) return null

        val cardText = element.text()

        val year = Regex("\\b(19|20)\\d{2}\\b")
            .find(cardText)
            ?.value

        // LK21's series catalogue cards can still be marked up as schema.org/Movie.
        // Prefer the visible episode/season markers from the card over schema/category labels.
        val episodeMarker = element.selectFirst(
            ".episode, [class*=episode], [itemprop=numberOfEpisodes]"
        )?.text().orEmpty()
        val seasonMarker = element.selectFirst(
            ".duration, [class*=season], [itemprop=numberOfSeasons]"
        )?.text().orEmpty()
        val hasSeriesMarkers =
            Regex("(?i)\\bEPS\\s*\\d*").containsMatchIn(episodeMarker) ||
            Regex("(?i)\\bS\\.\\s*\\d+").containsMatchIn(seasonMarker) ||
            element.selectFirst("[itemprop=numberOfEpisodes], [itemprop=numberOfSeasons]") != null

        val categorySuggestsSeries = category.id.contains("series", ignoreCase = true) ||
            category.id == "top-series"

        return ProviderTitle(
            id = href,
            title = cleanTitle,
            posterUrl = poster,
            year = year,
            categoryId = category.id,
            categoryName = category.name,
            contentType = if (hasSeriesMarkers || categorySuggestsSeries) {
                ProviderContentType.SERIES
            } else {
                ProviderContentType.MOVIE
            }
        )
    }
}
