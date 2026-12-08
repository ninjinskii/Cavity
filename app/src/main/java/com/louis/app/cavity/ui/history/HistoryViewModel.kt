package com.louis.app.cavity.ui.history

import android.app.Application
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.paging.*
import com.louis.app.cavity.R
import com.louis.app.cavity.db.dao.BoundedHistoryEntry
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.domain.history.isConsumption
import com.louis.app.cavity.domain.repository.HistoryRepository
import com.louis.app.cavity.model.HistoryEntry
import com.louis.app.cavity.util.DateFormatter
import com.louis.app.cavity.util.toBoolean
import kotlinx.coroutines.Dispatchers.Default
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface HistoryEvent {
    data class ScrollTo(val position: Int) : HistoryEvent
    data class ShowDatePicker(val oldestEntryDate: Long) : HistoryEvent
}

class HistoryViewModel(
    app: Application,
    private val historyRepository: HistoryRepository,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {
    private val _event = Channel<HistoryEvent>(Channel.BUFFERED)
    val event = _event.receiveAsFlow()

    private val _filter = MutableStateFlow(
        externalFilter(
            wineId = savedStateHandle[WINE_ID_KEY] ?: -1L,
            bottleId = savedStateHandle[BOTTLE_ID_KEY] ?: -1L,
            tastingLog = savedStateHandle[TASTING_LOG_KEY] ?: false
        )
    )
    val filterFlow: StateFlow<HistoryFilter> = _filter.asStateFlow()

    private val _selectedEntry = MutableStateFlow<BoundedHistoryEntry?>(null)
    val selectedEntry: StateFlow<BoundedHistoryEntry?> = _selectedEntry.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val entries = _filter.flatMapLatest {
        historyRepository.getPagedEntriesFilteredBy(it)
    }
        .cachedIn(viewModelScope)

    fun requestScrollToDate(timestamp: Long) {
        viewModelScope.launch(IO) {
            val filter = _filter.value
            val entries = historyRepository.getAllEntriesNotPagedNotLive()
            val filtered = rawFilter(entries, filter)
            val offset = 1

            withContext(Default) {
                var headerCount = 0
                var currentDay = -1L
                var dateFounded = false

                for ((position, entry) in filtered.withIndex()) {
                    val day = DateFormatter.roundToDay(entry.date)

                    if (day != currentDay) {
                        currentDay = day
                        headerCount++
                    }

                    if (day <= timestamp) {
                        dateFounded = true
                        emitEvent(HistoryEvent.ScrollTo(position + headerCount - offset))
                        break
                    }
                }

                if (!dateFounded) {
                    emitEvent(HistoryEvent.ScrollTo(entries.size + headerCount))
                }
            }
        }
    }

    fun requestDatePicker() {
        viewModelScope.launch(IO) {
            val filter = _filter.value
            val entries = historyRepository.getAllEntriesNotPagedNotLive()
            val filtered = rawFilter(entries, filter)

            if (filtered.isEmpty() || filter is HistoryFilter.WineFilter) {
                return@launch
            }

            val oldestEntryDate = filtered.last().date
            emitEvent(HistoryEvent.ShowDatePicker(oldestEntryDate))
        }
    }

    fun setFilter(filter: HistoryFilter) {
        _selectedEntry.value = null
        _filter.value = filter
    }

    fun setSelectedHistoryEntry(entry: BoundedHistoryEntry?) {
        _selectedEntry.value = entry
    }

    fun updateHistoryEntry(entry: HistoryEntry) {
        viewModelScope.launch(IO) {
            historyRepository.updateEntry(entry)
        }
    }

    // Meant to be used when user wants to use date navigation with a filter on.
    // We have to get all history entries (not paged) & reapply filters ourselves without SQL query
    // to get correct position
    private fun rawFilter(source: List<HistoryEntry>, filter: HistoryFilter): List<HistoryEntry> {
        return when (filter) {
            is HistoryFilter.TypeFilter -> when (filter.chipId) {
                R.id.chipReplenishments -> source.filter { it.type.isReplenishment }
                R.id.chipComsumptions -> source.filter { it.type.isConsumption() }
                R.id.chipTastings -> source.filter { it.type == HistoryEntryType.TASTING }
                R.id.chipGiftedTo -> source.filter { it.type == HistoryEntryType.GIFTED_TO }
                R.id.chipGiftedBy -> source.filter { it.type == HistoryEntryType.GIVEN_BY }
                R.id.chipFavorites -> source.filter { it.favorite.toBoolean() }
                else -> source
            }

            is HistoryFilter.BottleFilter -> source.filter { it.bottleId == filter.bottleId }
            is HistoryFilter.WineFilter -> source // No support for wines
            is HistoryFilter.TastingLog -> source // No support for wines
            is HistoryFilter.NoFilter -> source
        }
    }

    private fun emitEvent(event: HistoryEvent) {
        _event.trySend(event)
    }

    companion object {
        private const val WINE_ID_KEY = "wineId"
        private const val BOTTLE_ID_KEY = "bottleId"
        private const val TASTING_LOG_KEY = "tastingLog"

        private fun externalFilter(
            wineId: Long,
            bottleId: Long,
            tastingLog: Boolean
        ): HistoryFilter = when {
            tastingLog && wineId > 0 -> HistoryFilter.TastingLog(wineId)
            wineId > 0 -> HistoryFilter.WineFilter(wineId)
            bottleId > 0 -> HistoryFilter.BottleFilter(bottleId)
            else -> HistoryFilter.NoFilter
        }

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                HistoryViewModel(
                    app = app,
                    historyRepository = HistoryRepository.getInstance(app),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}

sealed class HistoryFilter {
    @StringRes
    abstract fun getDisplayTextResId(): Int

    class TypeFilter(@param:IdRes val chipId: Int) : HistoryFilter() {
        override fun getDisplayTextResId() = R.string.nothing
    }

    class WineFilter(val wineId: Long) : HistoryFilter() {
        override fun getDisplayTextResId() = R.string.history_filter_wine
    }

    class TastingLog(val wineId: Long) : HistoryFilter() {
        override fun getDisplayTextResId() = R.string.history_filter_tasting_log
    }
    class BottleFilter(val bottleId: Long) : HistoryFilter() {
        override fun getDisplayTextResId() = R.string.history_filter_bottle
    }

    data object NoFilter : HistoryFilter() {
        override fun getDisplayTextResId() = R.string.nothing
    }
}
