package com.louis.app.cavity.ui.addbottle.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.repository.RepositoryUpsertResult.AlreadyExists
import com.louis.app.cavity.domain.repository.RepositoryUpsertResult.InvalidName
import com.louis.app.cavity.domain.repository.RepositoryUpsertResult.Success
import com.louis.app.cavity.domain.repository.ReviewRepository
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.Review
import com.louis.app.cavity.util.save
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Dispatchers.Main
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReviewManager(
    private val viewModelScope: CoroutineScope,
    private val repository: ReviewRepository,
    private val savedStateHandle: SavedStateHandle,
    private val onFeedback: (Int) -> Unit
) {
    private val hasRestoredReviews = savedStateHandle.contains(F_REVIEWS_KEY)
    private var savedReviews: ArrayList<FReviewUiModel>? by savedStateHandle save F_REVIEWS_KEY
    private val restoredReviews = savedReviews?.toList().orEmpty()
    private val _reviewDialogEvent = MutableSharedFlow<List<ReviewUiModel>>(extraBufferCapacity = 1)
    private val _fReviews = MutableStateFlow(restoredReviews)

    val reviewDialogEvent: SharedFlow<List<ReviewUiModel>> = _reviewDialogEvent.asSharedFlow()
    val fReviews: StateFlow<List<FReviewUiModel>> = _fReviews.asStateFlow()

    suspend fun loadEditedBottle(bottle: Bottle) {
        if (hasRestoredReviews) return

        val fReviews = repository.getFReviewAndReviewForBottleNotLive(bottle.id)
        if (savedStateHandle.contains(F_REVIEWS_KEY)) return

        val uiReviews = fReviews.map(FReviewUiModel::fromFReview)
        withContext(Main) { updateReviews(uiReviews) }
    }

    fun addReviewAndFReview(contestName: String, type: Int) {
        viewModelScope.launch(IO) {
            val review = Review(0, contestName, type)
            val result = repository.insertReview(review)
            val defaultValue = getDefaultValue(type)

            withContext(Main) {
                when (result) {
                    is Success -> updateReviews(
                        fReviews.value + FReviewUiModel(
                            result.value,
                            contestName,
                            type,
                            defaultValue
                        )
                    )

                    is AlreadyExists -> onFeedback(R.string.contest_name_already_exists)
                    is InvalidName -> onFeedback(R.string.empty_contest_name)
                    else -> onFeedback(R.string.base_error)
                }
            }
        }
    }

    private fun addFilledReview(reviewId: Long, contestName: String, type: Int) {
        updateReviews(
            fReviews.value + FReviewUiModel(reviewId, contestName, type, getDefaultValue(type))
        )
    }

    fun updateFilledReview(fReview: FReviewUiModel, contestValue: Int) {
        updateReviews(fReviews.value.map {
            if (it.reviewId == fReview.reviewId) it.copy(value = contestValue) else it
        })
    }

    // Delete from recycler view
    fun removeFilledReview(fReview: FReviewUiModel) {
        updateReviews(fReviews.value - fReview)
    }

    // Delete from dialog
    private fun removeFilledReview(reviewId: Long) {
        val fReview = fReviews.value.find { it.reviewId == reviewId } ?: return
        removeFilledReview(fReview)
    }

    fun submitCheckedReviews(checkableReviews: List<ReviewUiModel>) {
        for (checkableReview in checkableReviews) {
            val (id, name, type, isChecked) = checkableReview
            val wasChecked = fReviews.value.any { it.reviewId == id }

            when {
                isChecked && !wasChecked -> addFilledReview(id, name, type)
                !isChecked && wasChecked -> removeFilledReview(id)
            }
        }
    }

    fun requestReviewDialog() {
        viewModelScope.launch(IO) {
            val reviews = repository.getAllReviewsNotLive()
            val selectedReviewIds = fReviews.value.map { it.reviewId }
            val currentCheckedReviews =
                reviews.map {
                    ReviewUiModel(
                        it.id,
                        it.contestName,
                        it.type,
                        isChecked = it.id in selectedReviewIds
                    )
                }

            _reviewDialogEvent.emit(currentCheckedReviews)
        }
    }

    private fun updateReviews(reviews: List<FReviewUiModel>) {
        _fReviews.value = reviews
        savedReviews = ArrayList(reviews)
    }

    private fun getDefaultValue(type: Int) = when (type) {
        0 -> 1
        1 -> 15
        2 -> 80
        3 -> 1
        else -> 0
    }

    companion object {
        private const val F_REVIEWS_KEY = "addBottle.fReviews"
    }
}
