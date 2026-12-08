package com.louis.app.cavity.ui.addbottle.viewmodel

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
import com.louis.app.cavity.domain.error.ErrorReporter
import com.louis.app.cavity.domain.error.ErrorReporterFactory
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.domain.item.CreateFriendUseCase
import com.louis.app.cavity.domain.item.CreateTagUseCase
import com.louis.app.cavity.domain.item.ItemMutationResult
import com.louis.app.cavity.domain.item.UpdateTagUseCase
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.FriendRepository
import com.louis.app.cavity.domain.repository.GrapeRepository
import com.louis.app.cavity.domain.repository.HistoryRepository
import com.louis.app.cavity.domain.repository.ReviewRepository
import com.louis.app.cavity.domain.repository.TagRepository
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.FReview
import com.louis.app.cavity.model.HistoryEntry
import com.louis.app.cavity.model.HistoryXFriend
import com.louis.app.cavity.model.QGrape
import com.louis.app.cavity.model.Tag
import com.louis.app.cavity.model.TagXBottle
import com.louis.app.cavity.util.toInt
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AddBottleEvent {
    data class Completed(@param:StringRes val resId: Int) : AddBottleEvent
    data class UserFeedback(@param:StringRes val resId: Int) : AddBottleEvent
}

class AddBottleViewModel(
    app: Application,
    private val bottleRepository: BottleRepository,
    private val grapeRepository: GrapeRepository,
    private val reviewRepository: ReviewRepository,
    private val historyRepository: HistoryRepository,
    private val tagRepository: TagRepository,
    private val createFriendUseCase: CreateFriendUseCase,
    private val createTagUseCase: CreateTagUseCase,
    private val updateTagUseCase: UpdateTagUseCase,
    private val errorReporter: ErrorReporter,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {
    private val wineId: Long = checkNotNull(savedStateHandle["wineId"])
    private val editedBottleId: Long = savedStateHandle["editedBottleId"] ?: 0L

    private val _editedBottle = MutableStateFlow<Bottle?>(null)
    private val _event = MutableSharedFlow<AddBottleEvent>(extraBufferCapacity = 1)

    val editedBottle: StateFlow<Bottle?> = _editedBottle.asStateFlow()
    val event: SharedFlow<AddBottleEvent> = _event.asSharedFlow()
    val buyLocations = bottleRepository.getAllBuyLocations()
    val storageLocations = bottleRepository.getAllStorageLocations()
    val editedBottleHistoryEntry = if (editedBottleId > 0L) {
        historyRepository.getReplenishmentForBottleNotPaged(editedBottleId)
    } else {
        flowOf(null)
    }

    val dateManager = DateManager(savedStateHandle)
    val grapeManager = GrapeManager(
        viewModelScope,
        grapeRepository,
        savedStateHandle,
        ::onFeedback
    )
    val reviewManager = ReviewManager(
        viewModelScope,
        reviewRepository,
        savedStateHandle,
        ::onFeedback
    )
    val otherInfoManager = OtherInfoManager(savedStateHandle, editedBottleId, tagRepository)

    init {
        if (editedBottleId > 0L) {
            viewModelScope.launch {
                try {
                    val bottle = withContext(IO) {
                        bottleRepository.getBottleByIdNotLive(editedBottleId)
                    }

                    dateManager.loadEditedBottle(bottle)
                    otherInfoManager.loadEditedBottle(bottle)
                    _editedBottle.value = bottle

                    withContext(IO) {
                        grapeManager.loadEditedBottle(bottle)
                        reviewManager.loadEditedBottle(bottle)
                    }
                } catch (e: Exception) {
                    errorReporter.captureException(e)
                    _event.emit(AddBottleEvent.UserFeedback(R.string.base_error))
                }
            }
        }
    }

    private fun onFeedback(@StringRes resId: Int) {
        emitEvent(AddBottleEvent.UserFeedback(resId))
    }

    fun createFriend(name: String) = mutateItem(
        mutate = { createFriendUseCase(name) },
        message = { result ->
            when (result) {
                is ItemMutationResult.Success -> R.string.friend_added
                ItemMutationResult.AlreadyExists -> R.string.friend_already_exists
                ItemMutationResult.InvalidInput -> R.string.input_error
                ItemMutationResult.Failure -> R.string.base_error
            }
        }
    )

    fun createTag(name: String) {
        viewModelScope.launch(IO) {
            val message = when (createTagUseCase(name)) {
                is ItemMutationResult.Success -> null
                ItemMutationResult.AlreadyExists -> R.string.tag_already_exists
                ItemMutationResult.InvalidInput -> R.string.empty_tag_name
                ItemMutationResult.Failure -> R.string.base_error
            }
            message?.let { _event.emit(AddBottleEvent.UserFeedback(it)) }
        }
    }

    fun updateTag(tag: Tag) = mutateItem(
        mutate = { updateTagUseCase(tag) },
        message = { result ->
            when (result) {
                is ItemMutationResult.Success -> R.string.tag_updated
                ItemMutationResult.AlreadyExists -> R.string.tag_already_exists
                ItemMutationResult.InvalidInput -> R.string.empty_tag_name
                ItemMutationResult.Failure -> R.string.base_error
            }
        }
    )

    fun submitBottleForm() {
        val step1Bottle = dateManager.partialBottle
        val step4Bottle = otherInfoManager.partialBottle
        val editedBottle = editedBottle.value

        if (
            step1Bottle == null ||
            step4Bottle == null ||
            (editedBottleId > 0L && editedBottle == null)
        ) {
            onFeedback(R.string.base_error)
            return
        }

        val bottle = mergeStep1And4Bottles(step1Bottle, step4Bottle, editedBottle)
        val isEdit = editedBottleId > 0L
        val uiQGrapes = grapeManager.qGrapes.value
        val uiFReviews = reviewManager.fReviews.value
        val giftedBy = step4Bottle.giftedBy
        val tags = step4Bottle.tags

        viewModelScope.launch(IO) {
            try {
                val message = if (!isEdit) {
                    val count = step1Bottle.count.coerceAtLeast(1)
                    insertBottles(bottle, uiQGrapes, uiFReviews, giftedBy, tags, count)
                } else {
                    updateBottle(bottle, uiQGrapes, uiFReviews, giftedBy, tags)
                }

                _event.emit(AddBottleEvent.Completed(message))
            } catch (e: Exception) {
                errorReporter.captureException(e)
                _event.emit(AddBottleEvent.UserFeedback(R.string.base_error))
            }
        }
    }

    private suspend fun insertBottles(
        bottle: Bottle,
        uiQGrapes: List<QGrapeUiModel>,
        uiFReviews: List<FReviewUiModel>,
        givenBy: List<Long>,
        tags: List<Tag>,
        count: Int
    ): Int {
        val coercedCount = count.coerceIn(1..MAX_BOTTLE_BATCH_SIZE)
        val message = if (coercedCount > 1) R.string.bottles_added else R.string.bottle_added

        bottleRepository.transaction {
            repeat(coercedCount) {
                val bottleId = bottleRepository.insertBottle(bottle)
                insertBottleMetadata(bottleId, bottle.buyDate, uiQGrapes, uiFReviews, givenBy, tags)
            }
        }

        return message
    }

    private suspend fun updateBottle(
        bottle: Bottle,
        uiQGrapes: List<QGrapeUiModel>,
        uiFReviews: List<FReviewUiModel>,
        givenBy: List<Long>,
        tags: List<Tag>
    ): Int {
        bottleRepository.transaction {
            bottleRepository.updateBottle(bottle)
            insertBottleMetadata(bottle.id, bottle.buyDate, uiQGrapes, uiFReviews, givenBy, tags)
        }

        return R.string.bottle_updated
    }

    private suspend fun insertBottleMetadata(
        bottleId: Long,
        buyDate: Long,
        uiQGrapes: List<QGrapeUiModel>,
        uiFReviews: List<FReviewUiModel>,
        givenBy: List<Long>,
        tags: List<Tag>
    ) {
        bottleRepository.transaction {
            val fReviews = uiFReviews.map { FReview(bottleId, it.reviewId, it.value) }
            val qGrapes = uiQGrapes
                .filter { it.percentage > 0 }
                .map { QGrape(bottleId, it.grapeId, it.percentage) }

            bottleRepository.clearAllQGrapesForBottle(bottleId)
            grapeRepository.insertQGrapes(qGrapes)
            reviewRepository.clearAllFReviewsForBottle(bottleId)
            reviewRepository.insertFReviews(fReviews)

            val type = if (givenBy.isNotEmpty()) HistoryEntryType.GIVEN_BY else HistoryEntryType.ADD
            val entry = HistoryEntry(0, buyDate, bottleId, null, "", type, 0)
            historyRepository.clearReplenishmentsForBottle(bottleId)
            val entryId = historyRepository.insertHistoryEntry(entry)
            historyRepository.insertFriendHistoryXRefs(givenBy.map { HistoryXFriend(entryId, it) })

            tagRepository.clearTagsForBottle(bottleId)
            tagRepository.insertTagBottleXRefs(tags.map { TagXBottle(it.id, bottleId) })
        }
    }

    private fun mergeStep1And4Bottles(
        step1: DateManager.Step1Bottle,
        step4: OtherInfoManager.Step4Bottle,
        editedBottle: Bottle?
    ) = Bottle(
        // Room only delegates ID generation to SQLite when the auto-generated key is 0.
        // `editedBottleId` is -1 for a new bottle, which otherwise persists as a real ID.
        id = editedBottle?.id ?: 0L,
        wineId,
        step1.vintage,
        step1.apogee,
        step4.isFavorite,
        step1.price,
        step1.currency,
        step4.otherInfo,
        step1.location,
        step1.buyDate,
        "",
        step4.size,
        step4.pdfPath,
        step4.storageLocation,
        step4.alcohol,
        consumed = editedBottle?.consumed ?: false.toInt()
    )

    private fun emitEvent(event: AddBottleEvent) {
        viewModelScope.launch { _event.emit(event) }
    }

    private fun <T> mutateItem(
        mutate: suspend () -> ItemMutationResult<T>,
        message: (ItemMutationResult<T>) -> Int
    ) {
        viewModelScope.launch(IO) {
            _event.emit(AddBottleEvent.UserFeedback(message(mutate())))
        }
    }

    companion object {
        private const val MAX_BOTTLE_BATCH_SIZE = 50

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                AddBottleViewModel(
                    app = app,
                    bottleRepository = BottleRepository.getInstance(app),
                    grapeRepository = GrapeRepository.getInstance(app),
                    reviewRepository = ReviewRepository.getInstance(app),
                    historyRepository = HistoryRepository.getInstance(app),
                    tagRepository = TagRepository.getInstance(app),
                    createFriendUseCase = CreateFriendUseCase(FriendRepository.getInstance(app)),
                    createTagUseCase = CreateTagUseCase(TagRepository.getInstance(app)),
                    updateTagUseCase = UpdateTagUseCase(TagRepository.getInstance(app)),
                    errorReporter = ErrorReporterFactory.create(app),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
