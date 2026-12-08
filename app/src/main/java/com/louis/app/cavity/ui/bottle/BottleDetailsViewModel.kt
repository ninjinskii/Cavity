package com.louis.app.cavity.ui.bottle

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.repository.WineRepository
import com.louis.app.cavity.domain.item.ItemMutationResult
import com.louis.app.cavity.domain.item.UpdateTagUseCase
import com.louis.app.cavity.db.dao.BoundedBottle
import com.louis.app.cavity.domain.repository.BottleRepository
import com.louis.app.cavity.domain.repository.GrapeRepository
import com.louis.app.cavity.domain.repository.HistoryRepository
import com.louis.app.cavity.domain.repository.ReviewRepository
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.util.toBoolean
import com.louis.app.cavity.util.toInt
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch
import androidx.core.net.toUri
import com.louis.app.cavity.domain.repository.TagRepository
import com.louis.app.cavity.model.Tag
import com.louis.app.cavity.model.TagXBottle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface BottleDetailsEvent {
    data class OpenPdf(val uri: Uri) : BottleDetailsEvent
    data class UserFeedback(val resId: Int) : BottleDetailsEvent
    data class RevertConsumption(val boundedBottle: BoundedBottle) : BottleDetailsEvent
    data class RemoveFromTasting(val bottleId: Long, val tastingId: Long?) : BottleDetailsEvent
    data class RemoveTag(val tagId: Long, val bottleId: Long?) : BottleDetailsEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class BottleDetailsViewModel(
    app: Application,
    private val wineRepository: WineRepository,
    private val bottleRepository: BottleRepository,
    private val grapeRepository: GrapeRepository,
    private val reviewRepository: ReviewRepository,
    private val historyRepository: HistoryRepository,
    private val tagRepository: TagRepository,
    private val updateTagUseCase: UpdateTagUseCase,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private val bottleId = savedStateHandle.getStateFlow(BOTTLE_ID_KEY, -1L)
    private val _event = Channel<BottleDetailsEvent>(Channel.BUFFERED)
    val event = _event.receiveAsFlow()

    val bottle = bottleId.flatMapLatest { bottleRepository.getBottleById(it) }

    val grapes = bottleId.flatMapLatest { grapeRepository.getQGrapesAndGrapeForBottle(it) }

    val reviews = bottleId.flatMapLatest { reviewRepository.getFReviewAndReviewForBottle(it) }

    val tags = bottleId.flatMapLatest { tagRepository.getTagsForBottle(it) }

    val replenishmentEntry = bottleId.flatMapLatest {
        historyRepository.getReplenishmentForBottleNotPaged(it)
    }

    fun getWineById(wineId: Long) = wineRepository.getWineById(wineId)

    fun getBottlesForWine(wineId: Long) =
        bottleRepository.getBottlesForWine(wineId).map { bottles ->
            val showTastingLogIsRelevant = bottles.any { it.bottle.consumed.toBoolean() }
            bottles to showTastingLogIsRelevant
        }
            .flowOn(IO)

    fun setBottleId(bottleId: Long) {
        savedStateHandle[BOTTLE_ID_KEY] = bottleId
    }

    fun getBottleId() = bottleId.value.takeIf { it > 0L }

    fun deleteBottle() {
        val bottleId = getBottleId() ?: return
        viewModelScope.launch(IO) {
            val wineId = bottleRepository.getBottleByIdNotLive(bottleId).wineId
            maybeDeleteWine(bottleId, wineId)
            bottleRepository.deleteBottleById(bottleId)
        }
    }

    fun toggleFavorite() {
        val bottleId = getBottleId() ?: return

        viewModelScope.launch(IO) {
            bottleRepository.run {
                val bottle = getBottleByIdNotLive(bottleId)
                if (bottle.isFavorite.toBoolean()) unfav(bottleId) else fav(bottleId)
            }
        }
    }

    fun removeTag(tag: Tag) {
        val bottleId = getBottleId() ?: run {
            emitEvent(BottleDetailsEvent.UserFeedback(R.string.base_error))
            return
        }

        viewModelScope.launch(IO) {
            tagRepository.deleteTagBottleXRef(TagXBottle(tag.id, bottleId))
            emitEvent(BottleDetailsEvent.RemoveTag(tag.id, bottleId))
        }
    }

    fun preparePdf() {
        val bottleId = getBottleId() ?: return

        viewModelScope.launch(IO) {
            val bottle = bottleRepository.getBottleByIdNotLive(bottleId)
            val path = bottle.pdfPath

            if (path.isNotBlank()) {
                emitEvent(BottleDetailsEvent.OpenPdf(path.toUri()))
            } else {
                emitEvent(BottleDetailsEvent.UserFeedback(R.string.no_pdf))
            }
        }
    }

    fun clearPdfPath() {
        val bottleId = getBottleId() ?: return
        viewModelScope.launch(IO) {
            val bottle = bottleRepository.getBottleByIdNotLive(bottleId)
            bottleRepository.updateBottle(bottle.copy(pdfPath = ""))
        }
    }

    fun revertBottleConsumption() {
        val bottleId = getBottleId() ?: run {
            emitEvent(BottleDetailsEvent.UserFeedback(R.string.base_error))
            return
        }

        viewModelScope.launch(IO) {
            val bottle = bottleRepository.getBottleByIdNotLive(bottleId)
            if (bottle.consumed.toBoolean()) {
                revertBottleConsumptionInternal(bottleId)
            } else {
                removeBottleFromTasting(bottleId)
            }
        }
    }

    private suspend fun revertBottleConsumptionInternal(bottleId: Long) {
        val boundedBottle = bottleRepository.getBoundedBottleByIdNotLive(bottleId)
        val wine = boundedBottle.wine

        wineRepository.transaction {
            wineRepository.updateWine(wine.copy(hidden = false.toInt()))
            bottleRepository.revertBottleConsumption(bottleId)
        }

        emitEvent(BottleDetailsEvent.RevertConsumption(boundedBottle))
    }

    private suspend fun removeBottleFromTasting(bottleId: Long) {
        val bottle = bottleRepository.getBottleByIdNotLive(bottleId)
        val tastingId = bottle.tastingId

        bottle.tastingId = null
        bottleRepository.updateBottle(bottle)

        emitEvent(BottleDetailsEvent.RemoveFromTasting(bottleId, tastingId))
    }

    fun cancelRemoveBottleFromTasting(bottleId: Long, tastingId: Long?) {
        viewModelScope.launch(IO) {
            val bottle = bottleRepository.getBottleByIdNotLive(bottleId)
            bottle.tastingId = tastingId
            bottleRepository.updateBottle(bottle)
        }
    }

    fun cancelRemoveTag(tagId: Long, bottleId: Long?) {
        viewModelScope.launch(IO) {
            bottleId?.let {
                tagRepository.insertTagBottleXRefs(listOf(TagXBottle(tagId, it)))
            }
        }
    }

    fun updateTag(tag: Tag) {
        viewModelScope.launch(IO) {
            val message = when (updateTagUseCase(tag)) {
                is ItemMutationResult.Success -> R.string.tag_updated
                ItemMutationResult.AlreadyExists -> R.string.tag_already_exists
                ItemMutationResult.InvalidInput -> R.string.empty_tag_name
                ItemMutationResult.Failure -> R.string.base_error
            }
            emitEvent(BottleDetailsEvent.UserFeedback(message))
        }
    }

    private suspend fun maybeDeleteWine(deletedBottleId: Long, wineId: Long) {
        val wine = wineRepository.getWineByIdNotLive(wineId)
        val wineBottles = bottleRepository.getBottlesForWineNotLive(wineId)
        val folder = mutableListOf<Bottle>() to mutableListOf<Bottle>()
        val (consumed, stock) = wineBottles.fold(folder) { pair, bottle ->
            pair.apply {
                when (bottle.consumed.toBoolean()) {
                    true -> first += bottle
                    else -> second += bottle
                }
            }
        }

        val hasOtherConsumedBottle = consumed.size > 1
        val hasStock = stock.isNotEmpty()
        val isSameBottle = consumed.firstOrNull()?.id == deletedBottleId

        if (wine.hidden.toBoolean() && !hasOtherConsumedBottle && !hasStock && isSameBottle) {
            wineRepository.deleteWineById(wineId)
        }
    }

    private fun emitEvent(event: BottleDetailsEvent) {
        _event.trySend(event)
    }

    companion object {
        private const val BOTTLE_ID_KEY = "bottleId"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                BottleDetailsViewModel(
                    app = app,
                    wineRepository = WineRepository.getInstance(app),
                    bottleRepository = BottleRepository.getInstance(app),
                    grapeRepository = GrapeRepository.getInstance(app),
                    reviewRepository = ReviewRepository.getInstance(app),
                    historyRepository = HistoryRepository.getInstance(app),
                    tagRepository = TagRepository.getInstance(app),
                    updateTagUseCase = UpdateTagUseCase(TagRepository.getInstance(app)),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
