package com.ivor.cloudplay.data.providers

enum class ProviderContentType {
    MOVIE,
    SERIES
}

data class ProviderTitle(
    val id: String,
    val title: String,
    val posterUrl: String? = null,
    val description: String? = null,
    val year: String? = null,
    val categoryId: String? = null,
    val categoryName: String? = null,
    val contentType: ProviderContentType = ProviderContentType.MOVIE
)

interface CatalogProvider {
    val id: String
    val name: String

    suspend fun getCatalog(): Result<List<ProviderTitle>>
}
