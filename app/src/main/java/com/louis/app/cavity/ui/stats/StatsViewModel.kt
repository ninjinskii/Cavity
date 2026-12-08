package com.louis.app.cavity.ui.stats

import android.app.Application
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.repository.HistoryRepository
import com.louis.app.cavity.domain.stats.RoomStatsQueries
import com.louis.app.cavity.domain.stats.Stat
import com.louis.app.cavity.domain.stats.StatGroupBy
import com.louis.app.cavity.domain.stats.InventoryStatFilter
import com.louis.app.cavity.domain.stats.StatsQueries
import com.louis.app.cavity.domain.stats.StatsYearTimeSpan
import com.louis.app.cavity.util.save
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class StatsScreenUiState(
    val selectedGroupBy: StatGroupBy,
    val selectedPage: StatPageUiState,
    val years: List<StatsYearTimeSpan>
) {
    val showYearSpanOptions: Boolean
        get() = selectedPage.inventoryStatFilter.supportsYearFiltering

    val showIncludeGivenBottlesOption: Boolean
        get() = selectedPage.inventoryStatFilter.supportsGivenBottleFiltering
}

data class StatPageUiState(
    val inventoryStatFilter: InventoryStatFilter = InventoryStatFilter.Stock,
    val statsTimeSpan: StatsYearTimeSpan = StatsYearTimeSpan.ALL_YEARS,
    val comparisonTimeSpan: StatsYearTimeSpan = StatsYearTimeSpan.ALL_YEARS,
    val includeGifts: Boolean = false
) {
    val comparisonEnabled: Boolean
        get() = comparisonTimeSpan != StatsYearTimeSpan.ALL_YEARS
}

data class GlobalStatsUiState(
    val selectedGroupBy: StatGroupBy = StatGroupBy.COUNTY,
)

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(
    app: Application,
    statQueries: StatsQueries,
    historyRepository: HistoryRepository,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private val statFactory = FlowStatsHelper(statQueries)
    private var savedUiState: Bundle? by savedStateHandle save UI_STATE_KEY

    private val globalState = MutableStateFlow(
        GlobalStatsUiState(
            selectedGroupBy = savedUiState
                ?.getString(SELECTED_GROUP_KEY)
                ?.let { runCatching { StatGroupBy.valueOf(it) }.getOrNull() }
                ?: StatGroupBy.COUNTY
        )
    )

    private val pages = MutableStateFlow(restorePages(savedUiState))

    private val years: Flow<List<StatsYearTimeSpan>> =
        historyRepository.getYears()
            .map {
                it.toMutableList().apply {
                    reverse()
                    add(0, StatsYearTimeSpan.ALL_YEARS)
                    add(StatsYearTimeSpan.ALL_YEARS)
                }
            }

    val screenState: StateFlow<StatsScreenUiState> =
        combine(
            globalState,
            pages,
            years
        ) { global, pages, years ->

            val selectedPage = pages.getValue(global.selectedGroupBy)

            StatsScreenUiState(
                selectedGroupBy = global.selectedGroupBy,
                selectedPage = selectedPage,
                years = years
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            StatsScreenUiState(
                selectedGroupBy = globalState.value.selectedGroupBy,
                selectedPage = pages.value.getValue(globalState.value.selectedGroupBy),
                years = emptyList()
            )
        )

    /** Used only by FragmentStats because it need to break the single source of truth by knowing
     * what page of view pager is being shown right now. */
    val pieResultsFlow = screenState.map { it.selectedGroupBy }
        .flatMapLatest { groupBy ->
            pieResults(groupBy)
        }


    fun pageState(statGroupBy: StatGroupBy): Flow<StatPageUiState> =
        pages
            .map { it.getValue(statGroupBy) }
            .distinctUntilChanged()

    fun pieResults(statGroupBy: StatGroupBy): Flow<List<Stat>> =
        pageState(statGroupBy).flatMapLatest { page ->
            statFactory.getResults(
                statGroupBy = statGroupBy,
                timeSpan = page.statsTimeSpan,
                inventoryStatFilter = page.inventoryStatFilter,
                includeGifts = page.includeGifts
            )
        }
            .distinctUntilChanged()

    fun totalBottlesCount(statGroupBy: StatGroupBy): Flow<Int> =
        pieResults(statGroupBy).map { stats ->
            stats.sumOf { it.count }
        }

    fun pieComparisons(statGroupBy: StatGroupBy): Flow<List<Stat>> =
        pageState(statGroupBy).flatMapLatest { page ->
            statFactory.getComparisons(
                statGroupBy = statGroupBy,
                comparisonStatsTimeSpan = page.comparisonTimeSpan,
                inventoryStatFilter = page.inventoryStatFilter,
                includeGifts = page.includeGifts
            )
        }
            .distinctUntilChanged()

    fun setStatFilter(statGroupBy: StatGroupBy, filter: InventoryStatFilter) {
        pages.update { current ->
            current.toMutableMap().apply {
                this[statGroupBy] =
                    getValue(statGroupBy).copy(
                        inventoryStatFilter = filter
                    )
            }
        }
        persistState()
    }

    fun setIncludeGifts(statGroupBy: StatGroupBy, includeGifts: Boolean) {
        pages.update { current ->
            current.toMutableMap().apply {
                this[statGroupBy] =
                    getValue(statGroupBy).copy(
                        includeGifts = includeGifts
                    )
            }
        }
        persistState()
    }

    fun setSelectedGroupBy(statGroupBy: StatGroupBy) {
        globalState.update {
            it.copy(
                selectedGroupBy = statGroupBy
            )
        }
        persistState()
    }

    fun setYear(statsTimeSpan: StatsYearTimeSpan) {
        val currentStatGroupBy = globalState.value.selectedGroupBy

        pages.update { current ->
            current.toMutableMap().apply {
                this[currentStatGroupBy] =
                    getValue(currentStatGroupBy).copy(
                        statsTimeSpan = statsTimeSpan
                    )
            }
        }
        persistState()
    }

    fun setComparisonYear(statsTimeSpan: StatsYearTimeSpan) {
        val currentStatGroupBy = globalState.value.selectedGroupBy

        pages.update { current ->
            current.toMutableMap().apply {
                this[currentStatGroupBy] =
                    getValue(currentStatGroupBy).copy(
                        comparisonTimeSpan = statsTimeSpan
                    )
            }
        }
        persistState()
    }

    @StringRes
    fun getCurrentStatTypeLabel(): Int {
        val groupBy = globalState.value.selectedGroupBy

        return when (pages.value[groupBy]?.inventoryStatFilter) {
            InventoryStatFilter.Stock -> R.string.stock
            InventoryStatFilter.Replenishments -> R.string.replenishments
            InventoryStatFilter.Consumptions -> R.string.consumptions
            else -> R.string.unknown
        }
    }

    private fun restorePages(bundle: Bundle?): Map<StatGroupBy, StatPageUiState> =
        StatGroupBy.entries.associateWith { groupBy ->
            val prefix = groupBy.name
            val default = StatPageUiState()
            if (bundle == null) {
                default
            } else {
                StatPageUiState(
                    inventoryStatFilter = runCatching {
                        InventoryStatFilter.fromButtonId(
                            bundle.getInt("$prefix.filter", default.inventoryStatFilter.buttonId)
                        )
                    }.getOrDefault(default.inventoryStatFilter),
                    statsTimeSpan = bundle.getTimeSpan("$prefix.year", default.statsTimeSpan),
                    comparisonTimeSpan = bundle.getTimeSpan(
                        "$prefix.comparison",
                        default.comparisonTimeSpan
                    ),
                    includeGifts = bundle.getBoolean("$prefix.includeGifts", false)
                )
            }
        }

    private fun persistState() {
        savedUiState = Bundle().apply {
            putString(SELECTED_GROUP_KEY, globalState.value.selectedGroupBy.name)
            pages.value.forEach { (groupBy, page) ->
                val prefix = groupBy.name
                putInt("$prefix.filter", page.inventoryStatFilter.buttonId)
                putTimeSpan("$prefix.year", page.statsTimeSpan)
                putTimeSpan("$prefix.comparison", page.comparisonTimeSpan)
                putBoolean("$prefix.includeGifts", page.includeGifts)
            }
        }
    }

    private fun Bundle.putTimeSpan(key: String, timeSpan: StatsYearTimeSpan) {
        putInt("$key.value", timeSpan.year)
        putLong("$key.start", timeSpan.yearStart)
        putLong("$key.end", timeSpan.yearEnd)
    }

    private fun Bundle.getTimeSpan(
        key: String,
        default: StatsYearTimeSpan
    ): StatsYearTimeSpan {
        if (!containsKey("$key.value")) return default
        return StatsYearTimeSpan(
            year = getInt("$key.value"),
            yearStart = getLong("$key.start"),
            yearEnd = getLong("$key.end")
        )
    }

    companion object {
        private const val UI_STATE_KEY = "statsUiState"
        private const val SELECTED_GROUP_KEY = "selectedGroupBy"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val statQueries = RoomStatsQueries(app)
                val historyRepository = HistoryRepository.getInstance(app)

                StatsViewModel(
                    app = app,
                    statQueries = statQueries,
                    historyRepository = historyRepository,
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
