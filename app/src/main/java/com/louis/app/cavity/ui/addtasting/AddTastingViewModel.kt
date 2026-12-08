package com.louis.app.cavity.ui.addtasting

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
import com.louis.app.cavity.domain.error.ErrorReporter
import com.louis.app.cavity.domain.error.ErrorReporterFactory
import com.louis.app.cavity.domain.item.CreateFriendUseCase
import com.louis.app.cavity.domain.item.ItemMutationResult
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.FriendRepository
import com.louis.app.cavity.domain.repository.TastingRepository
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.model.Tasting
import com.louis.app.cavity.model.TastingAction
import com.louis.app.cavity.model.TastingBottle
import com.louis.app.cavity.util.save
import com.louis.app.cavity.util.toBoolean
import com.louis.app.cavity.util.toInt
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AddTastingEvent {
    data class UserFeedback(@param:StringRes val resId: Int) : AddTastingEvent
    data class TastingSaved(val tasting: Tasting) : AddTastingEvent
    data class CancelTastingAlarms(val tastings: List<Tasting>) : AddTastingEvent
}

enum class BottlePreparation {
    FRIDGE,
    JUG,
    UNCORK
}

private data class BottlesWithOccupancy(
    val bottles: List<BoundedBottle> = emptyList(),
    val occupiedBottleIds: Set<Long> = emptySet()
)

@OptIn(ExperimentalCoroutinesApi::class)
class AddTastingViewModel(
    app: Application,
    private val bottleRepository: BottleRepository,
    private val tastingRepository: TastingRepository,
    private val createFriendUseCase: CreateFriendUseCase,
    private val errorReporter: ErrorReporter,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private var savedTastingDate: Long? by savedStateHandle save TASTING_DATE_KEY
    private var savedOpportunity: String? by savedStateHandle save OPPORTUNITY_KEY
    private var savedIsMidday: Boolean? by savedStateHandle save IS_MIDDAY_KEY
    private var savedFriendIds: LongArray? by savedStateHandle save FRIEND_IDS_KEY
    private var savedDetailsSubmitted: Boolean? by savedStateHandle save DETAILS_SUBMITTED_KEY
    private var savedSelectedBottleIds: LongArray? by
        savedStateHandle save SELECTED_BOTTLE_IDS_KEY
    private var savedFridgeBottleIds: LongArray? by savedStateHandle save FRIDGE_BOTTLE_IDS_KEY
    private var savedJugBottleIds: LongArray? by savedStateHandle save JUG_BOTTLE_IDS_KEY
    private var savedUncorkBottleIds: LongArray? by savedStateHandle save UNCORK_BOTTLE_IDS_KEY

    private val selectedBottleIdArray =
        savedStateHandle.getStateFlow(SELECTED_BOTTLE_IDS_KEY, longArrayOf())
    val selectedBottleIds: StateFlow<Set<Long>> = selectedBottleIdArray
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    private val fridgeBottleIds =
        savedStateHandle.getStateFlow(FRIDGE_BOTTLE_IDS_KEY, longArrayOf())
    private val jugBottleIds =
        savedStateHandle.getStateFlow(JUG_BOTTLE_IDS_KEY, longArrayOf())
    private val uncorkBottleIds =
        savedStateHandle.getStateFlow(UNCORK_BOTTLE_IDS_KEY, longArrayOf())

    private val _event = MutableSharedFlow<AddTastingEvent>(extraBufferCapacity = 1)
    val event: SharedFlow<AddTastingEvent> = _event.asSharedFlow()

    var tastingDate: Long
        get() = checkNotNull(savedTastingDate)
        set(value) {
            savedTastingDate = value
        }

    val selectedBottles: StateFlow<List<BoundedBottle>> = combine(
        bottleRepository.getBoundedBottles(),
        selectedBottleIdArray
    ) { bottles: List<BoundedBottle>, selectedIds: LongArray ->
        val bottlesById = bottles.associateBy { it.bottle.id }
        selectedIds.map(bottlesById::get).filterNotNull()
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        emptyList()
    )

    private val bottlesWithOccupancy = selectedBottles
        .mapLatest { bottles ->
            val occupiedBottleIds = if (bottles.isEmpty()) {
                emptySet()
            } else {
                withContext(IO) {
                    bottleRepository
                        .getTastingBottleIdsIn(bottles.map { it.bottle.id })
                        .toSet()
                }
            }

            BottlesWithOccupancy(bottles, occupiedBottleIds)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, BottlesWithOccupancy())

    val tastingBottles: StateFlow<List<TastingBottle>> = combine(
        bottlesWithOccupancy,
        fridgeBottleIds,
        jugBottleIds,
        uncorkBottleIds
    ) { bottleState, fridgeIds, jugIds, uncorkIds ->
        val fridgeIdSet = fridgeIds.toSet()
        val jugIdSet = jugIds.toSet()
        val uncorkIdSet = uncorkIds.toSet()

        bottleState.bottles.map { boundedBottle ->
            val (bottle, wine) = boundedBottle
            TastingBottle(
                bottleId = bottle.id,
                wine = wine,
                vintage = bottle.vintage,
                size = bottle.bottleSize,
                shouldFridge = (bottle.id in fridgeIdSet).toInt(),
                shouldJug = (bottle.id in jugIdSet).toInt(),
                shouldUncork = (bottle.id in uncorkIdSet).toInt(),
                showOccupiedWarning = bottle.id in bottleState.occupiedBottleIds
            )
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        emptyList()
    )

    init {
        if (savedTastingDate == null) {
            savedTastingDate = System.currentTimeMillis()
        }
    }

    fun submitTasting(
        opportunity: String,
        isMidday: Boolean,
        friends: List<Friend>
    ): Boolean {
        if (friends.isEmpty()) {
            emitEvent(AddTastingEvent.UserFeedback(R.string.no_friend))
            return false
        }

        savedOpportunity = opportunity
        savedIsMidday = isMidday
        savedFriendIds = friends.map(Friend::id).toLongArray()
        savedDetailsSubmitted = true
        return true
    }

    fun createFriend(name: String) {
        viewModelScope.launch(IO) {
            val message = when (createFriendUseCase(name)) {
                is ItemMutationResult.Success -> R.string.friend_added
                ItemMutationResult.AlreadyExists -> R.string.friend_already_exists
                ItemMutationResult.InvalidInput -> R.string.input_error
                ItemMutationResult.Failure -> R.string.base_error
            }
            _event.emit(AddTastingEvent.UserFeedback(message))
        }
    }

    fun saveTasting() {
        val date = savedTastingDate
        val opportunity = savedOpportunity
        val isMidday = savedIsMidday
        val friendIds = savedFriendIds

        if (
            savedDetailsSubmitted != true ||
            date == null ||
            opportunity == null ||
            isMidday == null ||
            friendIds == null
        ) {
            emitEvent(AddTastingEvent.UserFeedback(R.string.base_error))
            return
        }

        val tasting = Tasting(0, date, isMidday, opportunity)
        val bottles = tastingBottles.value

        viewModelScope.launch(IO) {
            try {
                val (savedTasting, cancelledTastings) = tastingRepository.transaction {
                    val tastingId = tastingRepository.insertTasting(tasting)
                    val savedTasting = tasting.copy(id = tastingId)
                    val bottleIds = bottles.map(TastingBottle::bottleId)

                    bottleRepository.boundBottlesToTasting(tastingId, bottleIds)
                    tastingRepository.insertTastingFriendXRef(tastingId, friendIds.toList())

                    val cancelledTastings = if (bottles.any { it.showOccupiedWarning }) {
                        tastingRepository.getEmptyTastings().also { emptyTastings ->
                            if (emptyTastings.isNotEmpty()) {
                                tastingRepository.deleteTastings(emptyTastings)
                            }
                        }
                    } else {
                        emptyList()
                    }

                    bottles.forEach { bottle ->
                        tastingRepository.deleteTastingActionsForBottle(bottle.bottleId)
                    }
                    tastingRepository.insertTastingActions(buildTastingActions(bottles))

                    savedTasting to cancelledTastings
                }

                if (cancelledTastings.isNotEmpty()) {
                    _event.emit(AddTastingEvent.CancelTastingAlarms(cancelledTastings))
                }
                _event.emit(AddTastingEvent.TastingSaved(savedTasting))
            } catch (exception: Exception) {
                errorReporter.captureException(exception)
                _event.emit(AddTastingEvent.UserFeedback(R.string.base_error))
            }
        }
    }

    fun onBottleStateChanged(bottle: BoundedBottle, isSelected: Boolean) {
        val bottleId = bottle.bottle.id
        val ids = selectedBottleIdArray.value.toMutableList()

        if (isSelected) {
            if (bottleId !in ids) ids.add(bottleId)
        } else {
            ids.removeAll { it == bottleId }
            removePreparationForBottle(bottleId)
        }

        savedSelectedBottleIds = ids.toLongArray()
    }

    fun onBottlePreparationChanged(
        bottleId: Long,
        preparation: BottlePreparation,
        enabled: Boolean
    ) {
        when (preparation) {
            BottlePreparation.FRIDGE -> {
                savedFridgeBottleIds = fridgeBottleIds.value.withSelection(bottleId, enabled)
            }
            BottlePreparation.JUG -> {
                savedJugBottleIds = jugBottleIds.value.withSelection(bottleId, enabled)
            }
            BottlePreparation.UNCORK -> {
                savedUncorkBottleIds = uncorkBottleIds.value.withSelection(bottleId, enabled)
            }
        }
    }

    private fun removePreparationForBottle(bottleId: Long) {
        savedFridgeBottleIds = fridgeBottleIds.value.withSelection(bottleId, false)
        savedJugBottleIds = jugBottleIds.value.withSelection(bottleId, false)
        savedUncorkBottleIds = uncorkBottleIds.value.withSelection(bottleId, false)
    }

    private fun LongArray.withSelection(id: Long, selected: Boolean): LongArray {
        val ids = toMutableList()
        if (selected) {
            if (id !in ids) ids.add(id)
        } else {
            ids.removeAll { it == id }
        }
        return ids.toLongArray()
    }

    private fun buildTastingActions(bottles: List<TastingBottle>): List<TastingAction> {
        return buildList {
            bottles.forEach { bottle ->
                if (bottle.shouldFridge.toBoolean()) {
                    add(
                        TastingAction(
                            0,
                            TastingAction.Action.SET_TO_FRIDGE,
                            bottle.bottleId,
                            false.toInt()
                        )
                    )
                }
                if (bottle.shouldJug.toBoolean()) {
                    add(
                        TastingAction(
                            0,
                            TastingAction.Action.SET_TO_JUG,
                            bottle.bottleId,
                            false.toInt()
                        )
                    )
                }
                if (bottle.shouldUncork.toBoolean()) {
                    add(
                        TastingAction(
                            0,
                            TastingAction.Action.UNCORK,
                            bottle.bottleId,
                            false.toInt()
                        )
                    )
                }
            }
        }
    }

    private fun emitEvent(event: AddTastingEvent) {
        viewModelScope.launch { _event.emit(event) }
    }

    companion object {
        private const val TASTING_DATE_KEY = "addTasting.date"
        private const val OPPORTUNITY_KEY = "addTasting.opportunity"
        private const val IS_MIDDAY_KEY = "addTasting.isMidday"
        private const val FRIEND_IDS_KEY = "addTasting.friendIds"
        private const val DETAILS_SUBMITTED_KEY = "addTasting.detailsSubmitted"
        private const val SELECTED_BOTTLE_IDS_KEY = "addTasting.selectedBottleIds"
        private const val FRIDGE_BOTTLE_IDS_KEY = "addTasting.fridgeBottleIds"
        private const val JUG_BOTTLE_IDS_KEY = "addTasting.jugBottleIds"
        private const val UNCORK_BOTTLE_IDS_KEY = "addTasting.uncorkBottleIds"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                AddTastingViewModel(
                    app = app,
                    bottleRepository = BottleRepository.getInstance(app),
                    tastingRepository = TastingRepository.getInstance(app),
                    createFriendUseCase = CreateFriendUseCase(FriendRepository.getInstance(app)),
                    errorReporter = ErrorReporterFactory.create(app),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
