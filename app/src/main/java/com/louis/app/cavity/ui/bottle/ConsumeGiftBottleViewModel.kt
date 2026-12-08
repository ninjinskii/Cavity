package com.louis.app.cavity.ui.bottle

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.R
import com.louis.app.cavity.db.dao.BoundedBottle
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.domain.history.isConsumption
import com.louis.app.cavity.domain.item.CreateFriendUseCase
import com.louis.app.cavity.domain.item.ItemMutationResult
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.FriendRepository
import com.louis.app.cavity.domain.repository.HistoryRepository
import com.louis.app.cavity.model.HistoryEntry
import com.louis.app.cavity.util.save
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface ConsumeGiftBottleEvent {
    data class UserFeedback(@param:StringRes val resId: Int) : ConsumeGiftBottleEvent
}

class ConsumeGiftBottleViewModel(
    app: Application,
    private val bottleRepository: BottleRepository,
    private val historyRepository: HistoryRepository,
    private val friendRepository: FriendRepository,
    private val createFriendUseCase: CreateFriendUseCase,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {
    private var savedDate: Long? by savedStateHandle save DATE_KEY
    private val _event = Channel<ConsumeGiftBottleEvent>(Channel.BUFFERED)
    val event = _event.receiveAsFlow()

    var date: Long
        get() = savedDate ?: System.currentTimeMillis().also { savedDate = it }
        set(value) {
            savedDate = value
        }

    fun consumeBottle(
        bottleId: Long,
        comment: String,
        friends: List<Long>,
        date: Long,
        isAGift: Boolean,
        isTasting: Boolean = false
    ) {
        if (isAGift && friends.isEmpty()) {
            emitEvent(ConsumeGiftBottleEvent.UserFeedback(R.string.no_friend))
            return
        }

        val type = when {
            isTasting -> HistoryEntryType.TASTING
            isAGift -> HistoryEntryType.GIFTED_TO
            else -> HistoryEntryType.REMOVE
        }
        val historyEntry = HistoryEntry(0, date, bottleId, null, comment, type, 0)

        viewModelScope.launch(IO) {
            bottleRepository.transaction {
                bottleRepository.consumeBottle(bottleId)
                bottleRepository.removeTastingForBottle(bottleId)
                historyRepository.insertHistoryEntry(historyEntry, friends)
            }
        }
    }

    /**
     * Note: this method work only if boundedBottle has already been consumed once in the past
     * The point of it is to cancel a consumption cancelling so we need to get bottle associated infos.
     */
    fun consumeBottle(boundedBottle: BoundedBottle) {
        val (bottle, _, _, _, historyEntryWithFriends) = boundedBottle
        val consumption = historyEntryWithFriends.find { entryWithFriends ->
            entryWithFriends.historyEntry.type.isConsumption()
        }

        val consumptionEntry = consumption?.historyEntry ?: return
        val consumptionFriend = consumption.friends.map { it.id }
        val isAGift = consumptionEntry.type == HistoryEntryType.GIFTED_TO
        val comment = consumptionEntry.comment
        val date = consumptionEntry.date
        val isTasting = bottle.tastingId != null

        consumeBottle(bottle.id, comment, consumptionFriend, date, isAGift, isTasting)
    }

    fun getAllFriends() = friendRepository.getAllFriends()

    fun createFriend(name: String) {
        viewModelScope.launch(IO) {
            val message = when (createFriendUseCase(name)) {
                is ItemMutationResult.Success -> R.string.friend_added
                ItemMutationResult.AlreadyExists -> R.string.friend_already_exists
                ItemMutationResult.InvalidInput -> R.string.input_error
                ItemMutationResult.Failure -> R.string.base_error
            }
            emitEvent(ConsumeGiftBottleEvent.UserFeedback(message))
        }
    }

    private fun emitEvent(event: ConsumeGiftBottleEvent) {
        _event.trySend(event)
    }

    companion object {
        private const val DATE_KEY = "date"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                ConsumeGiftBottleViewModel(
                    app = app,
                    bottleRepository = BottleRepository.getInstance(app),
                    historyRepository = HistoryRepository.getInstance(app),
                    friendRepository = FriendRepository.getInstance(app),
                    createFriendUseCase = CreateFriendUseCase(FriendRepository.getInstance(app)),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
