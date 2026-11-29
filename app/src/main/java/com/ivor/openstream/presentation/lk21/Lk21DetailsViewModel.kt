package com.ivor.cloudplay.presentation.lk21

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.cloudplay.data.providers.ProviderRegistry
import com.ivor.cloudplay.data.providers.ProviderTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface Lk21DetailsUiState {
    data object Loading : Lk21DetailsUiState
    data class Success(val title: ProviderTitle) : Lk21DetailsUiState
    data class Error(val message: String) : Lk21DetailsUiState
}

@HiltViewModel
class Lk21DetailsViewModel @Inject constructor(
    private val providerRegistry: ProviderRegistry,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val url: String = checkNotNull(savedStateHandle["url"])

    private val _uiState =
        MutableStateFlow<Lk21DetailsUiState>(Lk21DetailsUiState.Loading)

    val uiState: StateFlow<Lk21DetailsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = Lk21DetailsUiState.Loading

            val provider = providerRegistry.get("lk21")

            if (provider == null) {
                _uiState.value =
                    Lk21DetailsUiState.Error("Provider LK21 tidak ditemukan")
                return@launch
            }

            provider.getCatalog().fold(
                onSuccess = { titles ->
                    val title = titles.firstOrNull { it.id == url }

                    _uiState.value = if (title != null) {
                        Lk21DetailsUiState.Success(title)
                    } else {
                        Lk21DetailsUiState.Error("Film tidak ditemukan di katalog LK21")
                    }
                },
                onFailure = { error ->
                    _uiState.value = Lk21DetailsUiState.Error(
                        error.message ?: "Gagal memuat detail film"
                    )
                }
            )
        }
    }
}
