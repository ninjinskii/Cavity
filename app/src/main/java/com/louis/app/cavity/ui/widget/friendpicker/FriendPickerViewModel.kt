package com.louis.app.cavity.ui.widget.friendpicker

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.domain.repository.FriendRepository
import com.louis.app.cavity.domain.repository.HistoryRepository
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.ui.addbottle.adapter.PickableFriend
import com.louis.app.cavity.util.save
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class FriendPickerViewModel(
    app: Application,
    private val friendRepository: FriendRepository,
    private val historyRepository: HistoryRepository,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private var savedFriendFilterQuery: String? by savedStateHandle save FILTER_QUERY_KEY
    private var savedSortByPreference: Boolean? by savedStateHandle save SORT_BY_PREFERENCE_KEY
    private var savedSelectedFriendIds: LongArray? by
        savedStateHandle save SELECTED_FRIEND_IDS_KEY
    private val friendFilterQuery = savedStateHandle.getStateFlow(FILTER_QUERY_KEY, "")
    private val sortFriendsByPreference =
        savedStateHandle.getStateFlow(SORT_BY_PREFERENCE_KEY, true)
    private var selectionInitialized = savedStateHandle.contains(SELECTED_FRIEND_IDS_KEY)
    private val selectedFriendIds =
        savedStateHandle.getStateFlow(SELECTED_FRIEND_IDS_KEY, longArrayOf())

    private val allFriends: StateFlow<List<Friend>> = friendRepository.getAllFriends()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val sortedFilteredFriends: Flow<List<Friend>> =
        combine(sortFriendsByPreference, friendFilterQuery) { sortByPreference, query ->
            sortByPreference to query
        }.flatMapLatest { (sortByPreference, query) ->
            val source = if (sortByPreference) {
                historyRepository.getFriendSortedByFrequence()
            } else {
                allFriends
            }

            source.map { friends ->
                if (query.isBlank()) {
                    friends
                } else {
                    friends.filter { it.name.contains(query, ignoreCase = true) }
                }
            }
        }

    val selectedFriends: StateFlow<List<Friend>> = combine(
        allFriends,
        selectedFriendIds
    ) { friends, selectedIds ->
        val friendsById = friends.associateBy(Friend::id)
        selectedIds.map(friendsById::get).filterNotNull()
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    val pickableFriends: StateFlow<List<PickableFriend>> = combine(
        sortedFilteredFriends,
        selectedFriendIds
    ) { displayedFriends, selectedIds ->
        val selectedIdSet = selectedIds.toSet()

        displayedFriends.map { friend ->
            PickableFriend(friend, friend.id in selectedIdSet)
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList()
    )

    private var initialSelectionLoading = false

    fun fetchFriendsFromEditedBottleId(bottleId: Long) {
        if (
            bottleId <= 0L ||
            initialSelectionLoading ||
            selectionInitialized
        ) {
            return
        }

        initialSelectionLoading = true
        viewModelScope.launch {
            val replenishment = withContext(IO) {
                historyRepository.getReplenishmentForBottleNotPagedNotLive(bottleId)
            }

            // Do not overwrite a selection made while Room was loading the edited bottle.
            if (!selectionInitialized) {
                selectionInitialized = true
                savedSelectedFriendIds =
                    replenishment?.friends?.map(Friend::id)?.toLongArray() ?: longArrayOf()
            }
        }
    }

    fun updateFriendStatus(pickableFriend: PickableFriend) {
        val ids = selectedFriendIds.value.toMutableList()
        selectionInitialized = true

        if (pickableFriend.checked) {
            if (pickableFriend.friend.id !in ids) ids.add(pickableFriend.friend.id)
        } else {
            ids.removeAll { it == pickableFriend.friend.id }
        }

        savedSelectedFriendIds = ids.toLongArray()
    }

    fun toggleSortFriendsByPreference() {
        savedSortByPreference = !sortFriendsByPreference.value
    }

    fun setFriendFilterQuery(query: String) {
        savedFriendFilterQuery = query
    }

    fun getSortByPreference() = sortFriendsByPreference.value

    fun getFriendFilterQuery() = friendFilterQuery.value

    fun getSelectedFriendsIds() = getSelectedFriends().map(Friend::id)

    fun getSelectedFriends(): List<Friend> {
        val friendsById = allFriends.value.associateBy(Friend::id)
        return selectedFriendIds.value.map(friendsById::get).filterNotNull()
    }

    companion object {
        private const val FILTER_QUERY_KEY = "friendPicker.filterQuery"
        private const val SORT_BY_PREFERENCE_KEY = "friendPicker.sortByPreference"
        private const val SELECTED_FRIEND_IDS_KEY = "friendPicker.selectedFriendIds"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                FriendPickerViewModel(
                    app,
                    FriendRepository.getInstance(app),
                    HistoryRepository.getInstance(app),
                    createSavedStateHandle()
                )
            }
        }
    }
}
