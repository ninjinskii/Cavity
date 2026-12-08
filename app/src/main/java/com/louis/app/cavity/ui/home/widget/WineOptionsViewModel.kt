package com.louis.app.cavity.ui.home.widget

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.R
import com.louis.app.cavity.db.CavityDatabase
import com.louis.app.cavity.db.RoomTransactionRunner
import com.louis.app.cavity.domain.delegates.RemoveWine
import com.louis.app.cavity.domain.delegates.RemoveWineUseCase
import com.louis.app.cavity.domain.delegates.UseCaseResult
import com.louis.app.cavity.domain.error.ErrorReporterFactory
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.WineRepository
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.ui.UiEvent
import com.louis.app.cavity.ui.UiEventManager
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class WineOptionsViewModel(
    app: Application,
    private val removeWine: RemoveWineUseCase,
    wineRepository: WineRepository,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private val wineId: Long = checkNotNull(savedStateHandle["wineId"])

    val wine: StateFlow<Wine?> = wineRepository
        .getWineByIdFlow(wineId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun handleWineDeleteRequest() {
        viewModelScope.launch(IO) {
            val result = removeWine(wine.value)

            when (result) {
                is UseCaseResult.Success -> UiEventManager.send(UiEvent.Snackbar(R.string.wine_deleted))
                is UseCaseResult.Fail -> UiEventManager.send(UiEvent.Snackbar(R.string.base_error))
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val errorReporter = ErrorReporterFactory.create(app)
                val bottleRepository = BottleRepository.getInstance(app)
                val wineRepository = WineRepository.getInstance(app)
                val transactions = RoomTransactionRunner(CavityDatabase.getInstance(app))
                val wineRemover = RemoveWine(wineRepository, bottleRepository, transactions, errorReporter)
                val savedState = createSavedStateHandle()
                WineOptionsViewModel(app, wineRemover, wineRepository, savedState)
            }
        }
    }
}
