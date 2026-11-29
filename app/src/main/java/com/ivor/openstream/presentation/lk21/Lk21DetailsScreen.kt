package com.ivor.cloudplay.presentation.lk21

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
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
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            when (val state = uiState) {
                is Lk21DetailsUiState.Loading -> {
                    CircularProgressIndicator()
                }

                is Lk21DetailsUiState.Error -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(state.message)
                        Button(onClick = { viewModel.load() }) {
                            Text("Coba lagi")
                        }
                    }
                }

                is Lk21DetailsUiState.Success -> {
                    val title = state.title

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!title.posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = title.posterUrl,
                                contentDescription = title.title,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(280.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Fit
                            )
                        }

                        Text(
                            text = title.title,
                            style = MaterialTheme.typography.headlineSmall
                        )

                        title.year?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium)
                        }

                        title.categoryName?.let {
                            Text(it, style = MaterialTheme.typography.labelLarge)
                        }

                        title.description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium)
                        }

                        Button(
                            onClick = { onPlayClick(title.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Putar film")
                        }
                    }
                }
            }
        }
    }
}
