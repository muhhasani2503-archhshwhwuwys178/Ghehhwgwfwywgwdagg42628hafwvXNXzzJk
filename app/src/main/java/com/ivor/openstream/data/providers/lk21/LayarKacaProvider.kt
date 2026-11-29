package com.ivor.cloudplay.data.providers.lk21

import com.ivor.cloudplay.data.providers.CatalogProvider
import com.ivor.cloudplay.data.providers.ProviderTitle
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

    private val mainUrl = "https://tv10.lk21official.cc"

    private data class Category(
        val id: String,
        val name: String,
        val path: String
    )

    private val categories = listOf(
        Category("latest", "Film Terbaru", "latest/"),
        Category("top-series", "Series Unggulan", "top-series-today/"),
        Category("latest-series", "Series Update", "latest-series/"),
        Category("popular", "Top Bulan Ini", "populer/"),
        Category("family", "Nonton Bareng Keluarga", "nonton-bareng-keluarga/"),
        Category("action", "Action Terbaru", "genre/action/"),
        Category("romance", "Romance Terbaru", "genre/romance/"),
        Category("comedy", "Comedy Terbaru", "genre/comedy/"),
        Category("horror", "Horror Terbaru", "genre/horror/"),
        Category("korea", "Korea Terbaru", "country/south-korea/"),
        Category("thailand", "Thailand Terbaru", "country/thailand/"),
        Category("india", "India Terbaru", "country/india/")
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
                        val url = "$mainUrl/${category.path}"

                        val request = Request.Builder()
                            .url(url)
                            .header(
                                "User-Agent",
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
                            )
                            .header("Accept", "*/*")
                            .header("Referer", "$mainUrl/")
                            .build()

                        val html = client.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) {
                                throw IOException(
                                    "HTTP ${response.code} pada ${category.name}"
                                )
                            }

                            response.body?.string()
                                ?: throw IOException("Halaman kosong: ${category.name}")
                        }

                        val document = Jsoup.parse(html, url)

                        val cards = document.select(
                            "div#post-container article, " +
                            "div.grid-archive article, " +
                            "div.widget article, " +
                            "article.item"
                        )

                        val titles = cards.mapNotNull { card ->
                            parseCard(card, category)
                        }

                        allTitles.addAll(titles)

                    } catch (e: Exception) {
                        errors.add("${category.name}: ${e.message}")
                    }
                }

                val result = allTitles.distinctBy { "${it.categoryId}:${it.id}" }

                if (result.isEmpty()) {
                    throw IOException(
                        "Katalog LK21 kosong atau tidak dapat diakses. " +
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
        val rawTitle = element.select(
            "h3.poster-title, h2.entry-title, h1.page-title, div.title"
        ).text().trim()

        if (rawTitle.isBlank()) return null

        val link = element.selectFirst("a[href]") ?: return null
        val href = link.absUrl("href").ifBlank { link.attr("href") }

        if (!href.startsWith("http")) return null

        val image = element.selectFirst("img")
        val rawPoster = image?.let {
            it.attr("data-src").ifBlank {
                it.attr("data-lazy-src").ifBlank { it.attr("src") }
            }
        }

        val poster = rawPoster
            ?.takeIf { it.isNotBlank() }
            ?.let { value ->
                when {
                    value.startsWith("//") -> "https:$value"
                    value.startsWith("http") -> value
                    else -> image?.absUrl(
                        if (image.hasAttr("data-src")) "data-src"
                        else if (image.hasAttr("data-lazy-src")) "data-lazy-src"
                        else "src"
                    )
                }
            }

        val cleanTitle = rawTitle
            .replace(
                Regex("(?i)(nonton serial|nonton film|nonton|sub indo|di lk21|lk21|layarkaca21)"),
                ""
            )
            .replace(Regex("(?i)\\bseason\\s*\\d+.*"), "")
            .replace(Regex("\\(\\d{4}\\)"), "")
            .trim()

        if (cleanTitle.isBlank()) return null

        val cardText = element.text()
        val year = element.select("div.year, span.year")
            .text()
            .trim()
            .toIntOrNull()
            ?: Regex("\\b(\\d{4})\\b")
                .find(cardText)
                ?.groupValues
                ?.getOrNull(1)
                ?.toIntOrNull()

        return ProviderTitle(
            id = href,
            title = cleanTitle,
            posterUrl = poster,
            year = year?.toString(),
            categoryId = category.id,
            categoryName = category.name
        )
    }
}
