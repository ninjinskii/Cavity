package com.louis.app.cavity.ui.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.db.dao.BoundedBottle
import com.louis.app.cavity.domain.repository.StatsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class StatsDetailsViewModel(
    app: Application,
    repository: StatsRepository,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    val bottles: StateFlow<List<BoundedBottle>> = savedStateHandle
        .getStateFlow(BOTTLE_IDS_KEY, longArrayOf())
        .flatMapLatest { repository.getBottlesByIds(it.toList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    companion object {
        private const val BOTTLE_IDS_KEY = "bottleIds"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                StatsDetailsViewModel(
                    app = app,
                    repository = StatsRepository.getInstance(app),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
