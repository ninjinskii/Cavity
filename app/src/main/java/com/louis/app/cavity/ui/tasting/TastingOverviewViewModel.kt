package com.louis.app.cavity.ui.tasting

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.db.dao.BoundedTasting
import com.louis.app.cavity.db.dao.BottleWithTastingActions
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.HistoryRepository
import com.louis.app.cavity.domain.repository.TastingRepository
import com.louis.app.cavity.domain.repository.WineRepository
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.HistoryEntry
import com.louis.app.cavity.model.TastingAction
import com.louis.app.cavity.ui.notifications.NotificationBuilder
import com.louis.app.cavity.util.toInt
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface TastingOverviewEvent {
    data object TastingConfirmed : TastingOverviewEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class TastingOverviewViewModel(
    app: Application,
    private val wineRepository: WineRepository,
    private val bottleRepository: BottleRepository,
    private val historyRepository: HistoryRepository,
    private val tastingRepository: TastingRepository,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private val tastingId = savedStateHandle.getStateFlow(TASTING_ID_KEY, -1L)
    private val _event = Channel<TastingOverviewEvent>(Channel.BUFFERED)
    val event = _event.receiveAsFlow()

    val bottles: StateFlow<List<BottleWithTastingActions>> = tastingId
        .flatMapLatest(tastingRepository::getBottlesWithTastingActionsForTasting)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setActionIsChecked(tastingAction: TastingAction, isChecked: Boolean) {
        viewModelScope.launch(IO) {
            tastingRepository.updateTastingAction(tastingAction.copy(done = isChecked.toInt()))
        }
    }

    fun updateBottleTasting(bottle: Bottle, tastingId: Long?) {
        viewModelScope.launch(IO) {
            bottleRepository.updateBottle(bottle.copy(tastingId = tastingId))
        }
    }

    fun updateBottleComment(bottle: Bottle, comment: String) {
        viewModelScope.launch(IO) {
            bottleRepository.updateBottle(bottle.copy(tastingTasteComment = comment))
        }
    }

    fun requestNotificationsForTastingAction(context: Context, tastingAction: TastingAction) {
        viewModelScope.launch(IO) {
            val bottle = bottleRepository.getBottleByIdNotLive(tastingAction.bottleId)
            val wine = wineRepository.getWineByIdNotLive(bottle.wineId)
            val tasting = tastingRepository.getTastingById(bottle.tastingId ?: return@launch)

            val notification = NotificationBuilder.buildTastingNotification(
                context,
                tasting ?: return@launch,
                wine,
                tastingAction
            )

            NotificationBuilder.notify(context, notification)
        }
    }

    fun confirmTasting() {
        viewModelScope.launch(IO) {
            val boundedTasting =
                tastingRepository.getBoundedTastingById(tastingId.value) ?: return@launch

            tastingRepository.updateTasting(boundedTasting.tasting.copy(done = true))

            updateStocks(boundedTasting)

            emitEvent(TastingOverviewEvent.TastingConfirmed)
        }
    }

    private suspend fun updateStocks(boundedTasting: BoundedTasting) {
        val (tasting, bottles, friends) = boundedTasting

        bottles
            .filter { it.consumed == false.toInt() }
            .forEach { bottle ->
                val entry = HistoryEntry(
                    id = 0,
                    tasting.date,
                    bottle.id,
                    tasting.id,
                    comment = bottle.tastingTasteComment,
                    type = HistoryEntryType.TASTING,
                    favorite = 0
                )

                bottleRepository.run {
                    tastingRepository.transaction {
                        consumeBottle(bottle.id)
                        historyRepository.insertHistoryEntry(entry, friends.map { it.id })
                        tastingRepository.deleteTastingActionsForBottle(bottle.id)
                    }
                }
            }
    }

    private fun emitEvent(event: TastingOverviewEvent) {
        _event.trySend(event)
    }

    companion object {
        private const val TASTING_ID_KEY = "tastingId"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                TastingOverviewViewModel(
                    app = app,
                    wineRepository = WineRepository.getInstance(app),
                    bottleRepository = BottleRepository.getInstance(app),
                    historyRepository = HistoryRepository.getInstance(app),
                    tastingRepository = TastingRepository.getInstance(app),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
