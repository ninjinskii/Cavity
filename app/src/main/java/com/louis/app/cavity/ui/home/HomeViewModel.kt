package com.louis.app.cavity.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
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
import com.louis.app.cavity.ui.navigation.AppRoute
import com.louis.app.cavity.ui.navigation.HomeRoute
import com.louis.app.cavity.util.save
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface HomeEvent {
    data class Navigation(val appRoute: AppRoute) : HomeEvent
}

data class LastWineChange(val wineId: Long, val countyId: Long)

private data class StorageFilter(val requestId: Long, val location: String?)

private data class CountiesForStorage(val requestId: Long, val counties: List<County>)

private data class PendingCountyScroll(val countyId: Long, val requestId: Long)

data class HomeUiState(
    val observedCounty: CountyDetails? = null,
    val nonEmptyCounties: List<County> = emptyList(),
    val storageLocations: List<String> = emptyList(),
    val storageLocation: String? = null,
    val showStorageDialog: Boolean = false,
    val countyToScroll: Long? = null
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
) : AndroidViewModel(app) {

    private val _storageSelection = MutableStateFlow(StorageFilter(requestId = 0, location = null))
    private val _observedCountyId = MutableStateFlow<Long?>(null)
    private val _pendingWineChange = MutableStateFlow<LastWineChange?>(null)
    private val _pendingScroll = MutableStateFlow<PendingCountyScroll?>(null)
    private val _transitionReady = MutableStateFlow(false)
    private val _event = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 1)

    val state: StateFlow<HomeUiState> get() = uiStateFlow
    val event: SharedFlow<HomeEvent> = _event.asSharedFlow()
    val pendingWineChange: StateFlow<LastWineChange?> get() = _pendingWineChange
    val transitionReady: StateFlow<Boolean> get() = _transitionReady

    /**
     * countyId from the arguments of the fragment that initiated a navigation shared element
     * transition to FragmentBottleDetails. Used to remember what fragment of the ViewPager we
     * should focus to resume postponed FragmentWinesParent transition
     */
    var savedSharedElementCountyId: Long? by savedStateHandle save "sourceCountyId"

    private val storageLocationEnabled = prefsRepository.enableBottleStorageLocation
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val activeStorageFilter =
        combine(
            _storageSelection,
            storageLocationEnabled
        ) { selection, enabled ->
            selection.copy(location = selection.location.takeIf { enabled })
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            StorageFilter(requestId = 0, location = null)
        )

    private val countiesForActiveStorage =
        activeStorageFilter.flatMapLatest { filter ->
            countyRepository.getNonEmptyCountiesFlow(filter.location)
                .map { counties -> CountiesForStorage(filter.requestId, counties) }
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            CountiesForStorage(requestId = 0, counties = emptyList())
        )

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
        countiesForActiveStorage,
        observedCounty,
        storageLocations,
        _pendingScroll
    ) { filter, counties, observedCounty, locations, pendingScroll ->
        val countyToScroll = pendingScroll
            ?.takeIf { it.requestId == counties.requestId }
            ?.takeIf { pending -> counties.counties.any { it.id == pending.countyId } }
            ?.countyId

        HomeUiState(
            storageLocation = filter.location,
            nonEmptyCounties = counties.counties,
            observedCounty = observedCounty,
            storageLocations = locations,
            showStorageDialog = locations.isNotEmpty(),
            countyToScroll = countyToScroll
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    fun notifyWineChange(wineId: Long, countyId: Long) {
        _pendingWineChange.value = LastWineChange(wineId, countyId)
    }

    fun acknowledgeWineChange() {
        _pendingWineChange.value = null
    }

    fun acknowledgeCountyScroll() {
        _pendingScroll.value = null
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

    private fun emitEvent(event: HomeEvent) {
        viewModelScope.launch {
            _event.emit(event)
        }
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
