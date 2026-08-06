package com.louis.app.cavity.ui.home

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.db.dao.WineWithBottles
import com.louis.app.cavity.domain.delegates.GetCountyDetails
import com.louis.app.cavity.domain.error.ErrorReporter
import com.louis.app.cavity.domain.error.ErrorReporterFactory
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.CountyRepository
import com.louis.app.cavity.domain.repository.PrefsRepository
import com.louis.app.cavity.domain.repository.WineRepository
import com.louis.app.cavity.domain.stats.RoomStatsQueries
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.CountyDetails
import com.louis.app.cavity.ui.BaseViewModel
import com.louis.app.cavity.ui.navigation.AppRoute
import com.louis.app.cavity.ui.navigation.HomeRoute
import com.louis.app.cavity.util.save
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

sealed interface HomeEvent {
    data class Navigation(val appRoute: AppRoute) : HomeEvent
    data class ScrollToCounty(val countyId: Long) : HomeEvent
}

data class LastWineChange(val wineId: Long, val countyId: Long)

private data class StorageFilter(val requestId: Long, val location: String?)

private data class CountiesForStorage(val requestId: Long, val counties: List<County>)

private data class PendingCountyScroll(val countyId: Long, val requestId: Long)

data class HomeUiState(
    val observedCounty: CountyDetails? = null,
    val lastWineChange: LastWineChange? = null,
    val nonEmptyCounties: List<County> = emptyList(),
    val storageLocations: List<String> = emptyList(),
    val storageLocation: String? = null,
    val showStorageDialog: Boolean = false,
    val transitionReady: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    app: Application,
    private val countyRepository: CountyRepository,
    private val wineRepository: WineRepository,
    bottleRepository: BottleRepository,
    prefsRepository: PrefsRepository,
    private val getCountyDetails: GetCountyDetails,
    private val errorReporter: ErrorReporter,
    savedStateHandle: SavedStateHandle
) :
    BaseViewModel<HomeUiState, HomeEvent>(app, HomeUiState()) {

    private val _storageSelection = MutableStateFlow(StorageFilter(requestId = 0, location = null))
    private val _observedCountyId = MutableStateFlow<Long?>(null)
    private val _lastWineChange = MutableStateFlow<LastWineChange?>(null)
    private val _pendingScroll = MutableStateFlow<PendingCountyScroll?>(null)
    private val _transitionReady = MutableStateFlow(false)

    /**
     * countyId from the arguments of the fragment that initiated a navigation shared element
     * transition to FragmentBottleDetails. Used to remember what fragment of the ViewPager we
     * should focus to resume postponed FragmentWinesParent transition
     */
    var savedSharedElementCountyId: Long? by savedStateHandle save "sourceCountyId"

    private val storageLocationEnabled = prefsRepository.enableBottleStorageLocation
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val activeStorageFilter =
        combine(
            _storageSelection,
            storageLocationEnabled
        ) { selection, enabled ->
            selection.copy(location = selection.location.takeIf { enabled })
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            StorageFilter(requestId = 0, location = null)
        )

    private val countiesForActiveStorage =
        activeStorageFilter.flatMapLatest { filter ->
            countyRepository.getNonEmptyCountiesFlow(filter.location)
                .map { counties -> CountiesForStorage(filter.requestId, counties) }
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            CountiesForStorage(requestId = 0, counties = emptyList())
        )

    private val nonEmptyCounties = countiesForActiveStorage.map { it.counties }

    private val observedCounty =
        combine(_observedCountyId, activeStorageFilter) { id, filter ->
            id to filter.location
        }
            .distinctUntilChanged()
            .flatMapLatest { (countyId, location) ->
                countyId?.let {
                    getCountyDetails(it, location)
                } ?: flowOf(null)
            }

    private val storageLocations = storageLocationEnabled
        .flatMapLatest { enabled ->
            if (enabled) {
                bottleRepository.getAllStorageLocationsFlow()
            } else {
                flowOf(emptyList())
            }
        }

    private val uiStateFlow = combine(
        activeStorageFilter,
        nonEmptyCounties,
        observedCounty,
        storageLocations,
        _lastWineChange
    ) { filter, counties, observedCounty, locations, lastWineChange ->
        HomeUiState(
            storageLocation = filter.location,
            nonEmptyCounties = counties,
            observedCounty = observedCounty,
            storageLocations = locations,
            showStorageDialog = locations.isNotEmpty(),
            lastWineChange = lastWineChange
        )
    }.combine(_transitionReady) { state, transitionReady ->
        state.copy(transitionReady = transitionReady)
    }

    init {
        uiStateFlow
            .onEach { viewState = it }
            .launchIn(viewModelScope)

        combine(
            _pendingScroll,
            countiesForActiveStorage
        ) { pendingScroll, counties -> pendingScroll to counties }
            .onEach { (pendingScroll, counties) ->
                if (pendingScroll?.requestId == counties.requestId) {
                    _pendingScroll.value = null

                    if (counties.counties.any { it.id == pendingScroll.countyId }) {
                        emitEvent(HomeEvent.ScrollToCounty(pendingScroll.countyId))
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    fun notifyWineChange(wineId: Long, countyId: Long) {
        _lastWineChange.value = LastWineChange(wineId, countyId)
    }

    fun acknowledgeWineChange() {
        _lastWineChange.value = null
    }

    fun setObservedCounty(countyId: Long) {
        _observedCountyId.value = countyId
    }

    fun clearObservedCounty() {
        _observedCountyId.value = null
    }

    fun setStorageLocation(bottleStorage: String?, currentCountyId: Long?) {
        val requestId = _storageSelection.value.requestId + 1
        _pendingScroll.value = currentCountyId?.let { PendingCountyScroll(it, requestId) }
        _storageSelection.value = StorageFilter(requestId, bottleStorage)
    }

    fun getWinesWithBottlesByCounty(countyId: Long): Flow<List<WineWithBottles>> {
        if (countyId < 1) {
            errorReporter.captureMessage("Illegal county id: $countyId")
        }

        return wineRepository.getWinesWithBottlesByCountyFlow(countyId)
            .combine(activeStorageFilter) { winesWithBottles, filter ->
                val location = filter.location
                if (location == null) winesWithBottles
                else winesWithBottles.mapNotNull { wineWithBottles ->
                    val availableBottles = wineWithBottles.bottles.filter {
                        it.storageLocation == location && it.consumed == 0
                    }

                    wineWithBottles
                        .copy(
                            bottles = availableBottles,
                            remainingBottles = availableBottles.size
                        )
                        .takeIf { availableBottles.isNotEmpty() }
                }
            }
    }

    fun notifyWineObservingStarted(countyId: Long) {
        val noPendingSharedElement = savedSharedElementCountyId == null
        val isAssociatedCounty = savedSharedElementCountyId == countyId

        if (isAssociatedCounty || noPendingSharedElement) {
            _transitionReady.value = true
        }
    }

    fun acknowledgeTransition() {
        _transitionReady.value = false
    }

    fun handleWineClick(wineWithBottles: WineWithBottles, requesterFragmentCountyId: Long) {
        checkCounty(wineWithBottles, requesterFragmentCountyId)
        savedSharedElementCountyId = requesterFragmentCountyId

        val wineId = wineWithBottles.wine.id
        val route = when {
            isEmptyWine(wineWithBottles) -> HomeRoute.AddBottle(wineId)
            else -> HomeRoute.BottleDetails(wineId)
        }

        emitEvent(HomeEvent.Navigation(route))
    }

    fun handleWineLongClick(wineWithBottles: WineWithBottles, fragmentCountyId: Long) {
        checkCounty(wineWithBottles, fragmentCountyId)
        val storageLocationActive = activeStorageFilter.value.location != null
        val route = HomeRoute.WineOptions(wineWithBottles.wine, storageLocationActive)
        emitEvent(HomeEvent.Navigation(route))
    }

    private fun checkCounty(wineWithBottles: WineWithBottles, fragmentCountyId: Long) {
        if (wineWithBottles.wine.countyId != fragmentCountyId) {
            throw IllegalStateException("Wine view holder listener has wrong FragmentWines context")
        }
    }

    private fun isEmptyWine(wineWithBottles: WineWithBottles): Boolean {
        val (_, bottles, remainingBottles) = wineWithBottles
        val nonEmpty = remainingBottles != bottles.size || bottles.isNotEmpty()
        return !nonEmpty
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val countyRepository = CountyRepository.getInstance(app)
                val wineRepository = WineRepository.getInstance(app)
                val bottleRepository = BottleRepository.getInstance(app)
                val prefsRepository = PrefsRepository.getInstance(app)
                val statQueries = RoomStatsQueries(app)
                val getCountyDetails = GetCountyDetails(statQueries)
                val errorReporter = ErrorReporterFactory.create(app)
                val savedState = createSavedStateHandle()

                HomeViewModel(
                    app,
                    countyRepository,
                    wineRepository,
                    bottleRepository,
                    prefsRepository,
                    getCountyDetails,
                    errorReporter,
                    savedState
                )
            }
        }
    }
}
