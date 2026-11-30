package com.ivor.cloudplay.presentation.lk21

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ivor.cloudplay.data.providers.ProviderContentType

@Composable
fun Lk21DetailsScreen(
    onBackClick: () -> Unit,
    onPlayClick: (String) -> Unit,
    viewModel: Lk21DetailsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Kembali"
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            when (val state = uiState) {
                is Lk21DetailsUiState.Loading -> CircularProgressIndicator()
                is Lk21DetailsUiState.Error -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(state.message)
                        androidx.compose.material3.Button(onClick = { viewModel.load() }) {
                            Text("Coba lagi")
                        }
                    }
                }
                is Lk21DetailsUiState.Success -> {
                    val title = state.title
                    val tmdb = state.tmdb
                    val series = state.series
                    val isSeries = title.contentType == ProviderContentType.SERIES
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val poster = tmdb?.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
                            ?: title.posterUrl
                        if (!poster.isNullOrBlank()) {
                            AsyncImage(
                                model = poster,
                                contentDescription = title.title,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(300.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Fit
                            )
                        }
                        Text(
                            text = tmdb?.name?.takeIf { it.isNotBlank() } ?: title.title,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = if (isSeries) "TV SERIES" else "MOVIE",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val year = tmdb?.date?.take(4)?.takeIf { it.length == 4 } ?: title.year
                        year?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        tmdb?.voteAverage?.let {
                            if (it > 0.0) Text("★ ${"%.1f".format(it)} / 10")
                        }
                        if (isSeries) {
                            tmdb?.let {
                                val seasons = it.numberOfSeasons
                                val episodes = it.numberOfEpisodes
                                if (seasons != null || episodes != null) {
                                    Text(
                                        listOfNotNull(
                                            seasons?.let { value -> "$value Season" },
                                            episodes?.let { value -> "$value Episode" }
                                        ).joinToString(" • ")
                                    )
                                }
                            }
                        } else {
                            tmdb?.runtime?.let { Text("Durasi: $it menit") }
                        }
                        if (isSeries && series != null) {
                            series.seasons.forEach { season ->
                                Text(
                                    season.title,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                season.episodes.forEach { episode ->
                                    Text(
                                        "Episode ${episode.episodeNumber}: ${episode.title}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
                                    )
                                }
                            }
                            if (series.seasons.isEmpty()) {
                                Text(
                                    "Daftar episode belum tersedia dari sumber LK21.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val description = tmdb?.overview?.takeIf { it.isNotBlank() }
                            ?: series?.description
                            ?: title.description
                        description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium)
                        }
                        title.categoryName?.let {
                            Text("Sumber kategori: $it", style = MaterialTheme.typography.labelMedium)
                        }
                        if (tmdb == null) {
                            Text(
                                "Metadata TMDB belum ditemukan. Informasi dasar diambil dari LK21.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // Playback for LK21 is not wired in the current navigation graph.
                    }
                }
            }
        }
    }
}
