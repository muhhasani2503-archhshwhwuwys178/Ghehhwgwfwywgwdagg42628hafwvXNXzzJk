package com.ivor.cloudplay.presentation.lk21

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.cloudplay.data.providers.ProviderContentType
import com.ivor.cloudplay.data.providers.ProviderRegistry
import com.ivor.cloudplay.data.providers.ProviderTitle
import com.ivor.cloudplay.data.providers.lk21.Lk21Repository
import com.ivor.cloudplay.data.providers.lk21.Lk21Series
import com.ivor.cloudplay.data.remote.TmdbApi
import com.ivor.cloudplay.data.remote.model.AnimeDetailsDto
import com.ivor.cloudplay.data.remote.model.AnimeDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface Lk21DetailsUiState {
    data object Loading : Lk21DetailsUiState
    data class Success(
        val title: ProviderTitle,
        val tmdb: AnimeDetailsDto? = null,
        val series: Lk21Series? = null
    ) : Lk21DetailsUiState
    data class Error(val message: String) : Lk21DetailsUiState
}

@HiltViewModel
class Lk21DetailsViewModel @Inject constructor(
    private val providerRegistry: ProviderRegistry,
    private val tmdbApi: TmdbApi,
    private val lk21Repository: Lk21Repository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val url: String = checkNotNull(savedStateHandle["url"])

    private val _uiState =
        MutableStateFlow<Lk21DetailsUiState>(Lk21DetailsUiState.Loading)

    val uiState: StateFlow<Lk21DetailsUiState> = _uiState.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _uiState.value = Lk21DetailsUiState.Loading
            val provider = providerRegistry.get("lk21")
            if (provider == null) {
                _uiState.value = Lk21DetailsUiState.Error("Provider LK21 tidak ditemukan")
                return@launch
            }

            provider.getCatalog().fold(
                onSuccess = { titles ->
                    val title = titles.firstOrNull { it.id == url }
                    if (title == null) {
                        _uiState.value = Lk21DetailsUiState.Error(
                            "Konten tidak ditemukan di katalog LK21. Coba muat ulang katalog."
                        )
                        return@fold
                    }

                    // Search only the matching TMDB media endpoint. Never use /search/multi
                    // here: it can return the opposite media type for similarly named titles.
                    val seriesDetails = if (title.contentType == ProviderContentType.SERIES) {
                        runCatching { lk21Repository.getSeriesDetails(title.id) }.getOrNull()
                    } else {
                        null
                    }

                    val tmdbDetails = runCatching {
                        val results = when (title.contentType) {
                            ProviderContentType.MOVIE -> tmdbApi.searchMovie(title.title).results
                            ProviderContentType.SERIES -> tmdbApi.searchTv(title.title).results
                        }
                        val match = chooseBestMatch(results, title)
                        match?.let { result ->
                            when (title.contentType) {
                                ProviderContentType.MOVIE -> tmdbApi.getMovieDetails(result.id)
                                ProviderContentType.SERIES -> tmdbApi.getAnimeDetails(result.id)
                            }
                        }
                    }.getOrNull()

                    _uiState.value = Lk21DetailsUiState.Success(title, tmdbDetails, seriesDetails)
                },
                onFailure = { error ->
                    _uiState.value = Lk21DetailsUiState.Error(
                        error.message ?: "Gagal memuat katalog LK21"
                    )
                }
            )
        }
    }

    private fun chooseBestMatch(
        results: List<AnimeDto>,
        source: ProviderTitle
    ): AnimeDto? {
        if (results.isEmpty()) return null
        val wanted = normalize(source.title)
        val sourceYear = source.year?.take(4)

        return results.maxByOrNull { candidate ->
            val candidateTitle = normalize(candidate.name)
            var score = when {
                candidateTitle == wanted -> 100
                candidateTitle.startsWith(wanted) || wanted.startsWith(candidateTitle) -> 65
                candidateTitle.contains(wanted) || wanted.contains(candidateTitle) -> 45
                else -> 0
            }
            val candidateYear = candidate.date.take(4)
            if (!sourceYear.isNullOrBlank() && candidateYear == sourceYear) score += 25
            score
        }?.takeIf { candidate ->
            val candidateTitle = normalize(candidate.name)
            candidateTitle == wanted ||
                candidateTitle.startsWith(wanted) || wanted.startsWith(candidateTitle) ||
                candidateTitle.contains(wanted) || wanted.contains(candidateTitle)
        }
    }

    private fun normalize(value: String): String = value
        .lowercase()
        .replace(Regex("\\(.*?\\)"), " ")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
}
