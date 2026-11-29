package com.ivor.cloudplay.data.providers.lk21

enum class Lk21ContentType {
    MOVIE,
    SERIES
}

data class Lk21Movie(
    val id: String,
    val title: String,
    val detailUrl: String,
    val posterUrl: String? = null,
    val year: String? = null,
    val rating: String? = null,
    val description: String? = null
)

data class Lk21Series(
    val id: String,
    val title: String,
    val detailUrl: String,
    val posterUrl: String? = null,
    val year: String? = null,
    val rating: String? = null,
    val description: String? = null,
    val seasons: List<Lk21Season> = emptyList()
)

data class Lk21Season(
    val seasonNumber: Int,
    val title: String,
    val episodes: List<Lk21Episode> = emptyList()
)

data class Lk21Episode(
    val id: String,
    val title: String,
    val episodeNumber: Int,
    val seasonNumber: Int,
    val episodeUrl: String,
    val thumbnailUrl: String? = null
)

data class Lk21Server(
    val id: String,
    val name: String,
    val embedUrl: String,
    val type: Lk21ServerType,
    val headers: Map<String, String> = emptyMap()
)

enum class Lk21ServerType {
    P2P,
    HYDRAX
}

data class Lk21Stream(
    val url: String,
    val quality: String = "Unknown",
    val isM3u8: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<Lk21Subtitle> = emptyList()
)

data class Lk21Subtitle(
    val language: String,
    val url: String
)
