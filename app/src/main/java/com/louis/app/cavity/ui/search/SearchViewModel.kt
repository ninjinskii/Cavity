package com.louis.app.cavity.ui.search

import android.app.Application
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.R
import com.louis.app.cavity.db.dao.BoundedBottle
import com.louis.app.cavity.domain.item.ItemMutationResult
import com.louis.app.cavity.domain.item.UpdateTagUseCase
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.CountyRepository
import com.louis.app.cavity.domain.repository.FriendRepository
import com.louis.app.cavity.domain.repository.GrapeRepository
import com.louis.app.cavity.domain.repository.ReviewRepository
import com.louis.app.cavity.domain.repository.TagRepository
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.model.Grape
import com.louis.app.cavity.model.Review
import com.louis.app.cavity.model.Tag
import com.louis.app.cavity.ui.search.filters.*
import com.louis.app.cavity.util.save
import kotlinx.coroutines.Dispatchers.Default
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers.IO

sealed interface SearchEvent {
    data class UserFeedback(val resId: Int) : SearchEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(
    app: Application,
    private val countyRepository: CountyRepository,
    private val bottleRepository: BottleRepository,
    private val grapeRepository: GrapeRepository,
    private val reviewRepository: ReviewRepository,
    private val friendRepository: FriendRepository,
    private val tagRepository: TagRepository,
    private val updateTagUseCase: UpdateTagUseCase,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private val _sort = MutableStateFlow(Sort(SortCriteria.NONE))
    val sortFlow: StateFlow<Sort> = _sort.asStateFlow()

    private val _globalFilter = MutableStateFlow<WineFilter>(FilterConsumed(false))
    private val _event = Channel<SearchEvent>(Channel.BUFFERED)
    val event = _event.receiveAsFlow()
    private val searchControllerMap = mutableMapOf(
        R.id.searchView to NoFilter,
        R.id.chipSelected to NoFilter,
        R.id.countyChipGroup to NoFilter,
        R.id.colorChipGroup to NoFilter,
        R.id.otherChipGroup to FilterConsumed(false),
        R.id.vintageSlider to NoFilter,
        R.id.beyondLayout to NoFilter,
        R.id.untilLayout to NoFilter,
        R.id.priceSlider to NoFilter,
        R.id.alcoholSlider to NoFilter,
        R.id.grapeChipGroup to NoFilter,
        R.id.reviewChipGroup to NoFilter,
        R.id.friendChipGroup to NoFilter,
        R.id.tagChipGroup to NoFilter,
        R.id.storageLocation to NoFilter,
        R.id.rbGroupSize to NoFilter
    )

    val results: StateFlow<List<BoundedBottle>> = searchResults(flowOf(emptySet()))
        .map { it.bottles }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun pickModeState(selectedBottleIds: Flow<Set<Long>>): Flow<PickModeSearchState> {
        return searchResults(selectedBottleIds).map { result ->
            PickModeSearchState(
                bottles = result.bottles.map { bottle ->
                    BottleListItem(
                        boundedBottle = bottle,
                        isSelected = bottle.bottle.id in result.selectedBottleIds
                    )
                },
                selectedCount = result.selectedBottleIds.size
            )
        }
    }

    var selectedCounties = emptyList<County>()
    var selectedGrapes = emptyList<Grape>()
    var selectedReviews = emptyList<Review>()
    var selectedFriends = emptyList<Friend>()
    var selectedTags = emptyList<Tag>()
    var currentBeyondDate: Long? by savedStateHandle save CURRENT_BEYOND_DATE_KEY
    var currentUntilDate: Long? by savedStateHandle save CURRENT_UNTIL_DATE_KEY
    var onFragmentLeaveSavedState: Bundle? by savedStateHandle save FRAGMENT_STATE_KEY

    var friendFilterMode: Int
        get() = savedStateHandle[FRIEND_FILTER_MODE_KEY] ?: 1
        private set(value) {
            savedStateHandle[FRIEND_FILTER_MODE_KEY] = if (value !in 0..2) 0 else value
        }

    fun getAllCounties() = countyRepository.getAllCounties()

    fun getAllGrapes() = grapeRepository.getAllGrapes()

    fun getAllReviews() = reviewRepository.getAllReviews()

    fun getAllFriends() = friendRepository.getAllFriends()

    fun getAllTags() = tagRepository.getAllTags()

    fun updateTag(tag: Tag) {
        viewModelScope.launch(IO) {
            val message = when (updateTagUseCase(tag)) {
                is ItemMutationResult.Success -> R.string.tag_updated
                ItemMutationResult.AlreadyExists -> R.string.tag_already_exists
                ItemMutationResult.InvalidInput -> R.string.empty_tag_name
                ItemMutationResult.Failure -> R.string.base_error
            }
            _event.send(SearchEvent.UserFeedback(message))
        }
    }

    fun getAllStorageLocations(clearText: String) = bottleRepository.getAllStorageLocations().map {
        listOf(clearText) + it
    }

    fun cycleFriendFilterMode(): Int {
        return ++friendFilterMode
    }

    fun shouldShowConsumedAndUnconsumedBottles(): Boolean {
        return selectedFriends.isNotEmpty()
    }

    fun submitFilter(viewControllerId: Int, wineFilter: WineFilter) {
        searchControllerMap[viewControllerId] = wineFilter
        _globalFilter.value =
            searchControllerMap.values.reduce { acc, wFilter -> acc.andCombine(wFilter) }
    }

    fun submitFilters(wineFilters: Map<Int, WineFilter>) {
        wineFilters.forEach { (viewControllerId, wineFilter) ->
            searchControllerMap[viewControllerId] = wineFilter
        }

        _globalFilter.value =
            searchControllerMap.values.reduce { acc, wFilter -> acc.andCombine(wFilter) }
    }

    fun submitSortOrder(sort: Sort) {
        _sort.value = sort
    }

    private fun filterAndSort(
        bottles: List<BoundedBottle>,
        filter: WineFilter,
        sort: Sort,
        selectedBottleIds: Set<Long>
    ): List<BoundedBottle> {
        var filtered = filter.meetFilters(bottles, WineFilterContext(selectedBottleIds))

        if (sort.criteria != SortCriteria.NONE) {
            filtered = sortWithNullLast(filtered, sort.reversed, sort.criteria.selector)
        }

        return filtered
    }

    private fun searchResults(selectedBottleIds: Flow<Set<Long>>): Flow<SearchResult> {
        return combine(_sort, _globalFilter, selectedBottleIds) { sort, filter, selectedIds ->
            SearchParameters(sort, filter, selectedIds)
        }.flatMapLatest { parameters ->
            bottleRepository.getBoundedBottles().map { bottles ->
                SearchResult(
                    bottles = filterAndSort(
                        bottles,
                        parameters.filter,
                        parameters.sort,
                        parameters.selectedBottleIds
                    ),
                    selectedBottleIds = parameters.selectedBottleIds
                )
            }
        }.flowOn(Default)
    }

    private data class SearchParameters(
        val sort: Sort,
        val filter: WineFilter,
        val selectedBottleIds: Set<Long>
    )

    private data class SearchResult(
        val bottles: List<BoundedBottle>,
        val selectedBottleIds: Set<Long>
    )

    private fun sortWithNullLast(
        list: List<BoundedBottle>,
        reversed: Boolean,
        selector: (BoundedBottle) -> Comparable<*>?
    ): List<BoundedBottle> {
        return list.sortedWith { a, b ->
            val va = selector(a)
            val vb = selector(b)

            when {
                va == null && vb == null -> 0
                va == null -> 1
                vb == null -> -1
                else -> {
                    @Suppress("UNCHECKED_CAST")
                    val cmp = (va as Comparable<Any>).compareTo(vb as Comparable<Any>)
                    if (reversed) -cmp else cmp
                }
            }
        }
    }

    companion object {
        private const val CURRENT_BEYOND_DATE_KEY = "currentBeyondDate"
        private const val CURRENT_UNTIL_DATE_KEY = "currentUntilDate"
        private const val FRAGMENT_STATE_KEY = "fragmentState"
        private const val FRIEND_FILTER_MODE_KEY = "friendFilterMode"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                SearchViewModel(
                    app = app,
                    countyRepository = CountyRepository.getInstance(app),
                    bottleRepository = BottleRepository.getInstance(app),
                    grapeRepository = GrapeRepository.getInstance(app),
                    reviewRepository = ReviewRepository.getInstance(app),
                    friendRepository = FriendRepository.getInstance(app),
                    tagRepository = TagRepository.getInstance(app),
                    updateTagUseCase = UpdateTagUseCase(TagRepository.getInstance(app)),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}

data class PickModeSearchState(
    val bottles: List<BottleListItem>,
    val selectedCount: Int
)
