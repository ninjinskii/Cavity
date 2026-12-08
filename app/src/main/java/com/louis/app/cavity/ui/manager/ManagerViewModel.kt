package com.louis.app.cavity.ui.manager

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.item.CreateCountyUseCase
import com.louis.app.cavity.domain.item.CreateFriendUseCase
import com.louis.app.cavity.domain.item.CreateGrapeUseCase
import com.louis.app.cavity.domain.item.CreateReviewUseCase
import com.louis.app.cavity.domain.item.ItemMutationResult
import com.louis.app.cavity.domain.repository.CountyRepository
import com.louis.app.cavity.domain.repository.FriendRepository
import com.louis.app.cavity.domain.repository.GrapeRepository
import com.louis.app.cavity.domain.repository.RepositoryUpsertResult.*
import com.louis.app.cavity.domain.repository.ReviewRepository
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.model.Grape
import com.louis.app.cavity.model.Review
import com.louis.app.cavity.util.save
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface ManagerEvent {
    data class UserFeedback(@param:StringRes val resId: Int) : ManagerEvent
}

class ManagerViewModel(
    app: Application,
    private val countyRepository: CountyRepository,
    private val grapeRepository: GrapeRepository,
    private val reviewRepository: ReviewRepository,
    private val friendRepository: FriendRepository,
    private val createCountyUseCase: CreateCountyUseCase,
    private val createGrapeUseCase: CreateGrapeUseCase,
    private val createReviewUseCase: CreateReviewUseCase,
    private val createFriendUseCase: CreateFriendUseCase,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {
    private var friendPickingImageId: Long? by savedStateHandle save FRIEND_PICKING_IMAGE_ID_KEY
    private val _event = Channel<ManagerEvent>(Channel.BUFFERED)
    val event = _event.receiveAsFlow()

    fun getCountiesWithWines() = countyRepository.getCountiesWithWines()

    fun getGrapeWithQuantifiedGrapes() = grapeRepository.getGrapeWithQuantifiedGrapes()

    fun getReviewWithFilledReviews() = reviewRepository.getReviewWithFilledReviews()

    fun getAllFriends() = friendRepository.getAllFriends()

    fun createCounty(name: String) = createItem(
        create = { createCountyUseCase(name) },
        message = { result ->
            when (result) {
                is ItemMutationResult.Success -> R.string.county_added
                ItemMutationResult.AlreadyExists -> R.string.county_already_exists
                ItemMutationResult.InvalidInput -> R.string.empty_county_name
                ItemMutationResult.Failure -> R.string.base_error
            }
        }
    )

    fun createGrape(name: String) = createItem(
        create = { createGrapeUseCase(name) },
        message = { result ->
            when (result) {
                is ItemMutationResult.Success -> R.string.grape_added
                ItemMutationResult.AlreadyExists -> R.string.grape_already_exists
                ItemMutationResult.InvalidInput -> R.string.empty_grape_name
                ItemMutationResult.Failure -> R.string.base_error
            }
        }
    )

    fun createReview(name: String, type: Int) = createItem(
        create = { createReviewUseCase(name, type) },
        message = { result ->
            when (result) {
                is ItemMutationResult.Success -> R.string.review_added
                ItemMutationResult.AlreadyExists -> R.string.contest_name_already_exists
                ItemMutationResult.InvalidInput -> R.string.empty_contest_name
                ItemMutationResult.Failure -> R.string.base_error
            }
        }
    )

    fun createFriend(name: String) = createItem(
        create = { createFriendUseCase(name) },
        message = { result ->
            when (result) {
                is ItemMutationResult.Success -> R.string.friend_added
                ItemMutationResult.AlreadyExists -> R.string.friend_already_exists
                ItemMutationResult.InvalidInput -> R.string.input_error
                ItemMutationResult.Failure -> R.string.base_error
            }
        }
    )

    fun updateCounty(county: County) {
        viewModelScope.launch(IO) {
            val result = countyRepository.updateCounty(county)
            val message = when (result) {
                is Success -> R.string.county_renamed
                is AlreadyExists -> R.string.county_already_exists
                is InvalidName -> R.string.empty_county_name
                else -> R.string.base_error
            }

            emitEvent(ManagerEvent.UserFeedback(message))
        }
    }

    fun updateCounties(counties: List<County>) {
        viewModelScope.launch(IO) {
            val currentCounties = countyRepository.getAllCountiesNotLive()

            // Don't trigger observers for nothing
            if (counties != currentCounties) {
                countyRepository.updateCounties(counties)
            }
        }
    }

    fun deleteCounty(countyId: Long) {
        viewModelScope.launch(IO) {
            countyRepository.deleteCounty(countyId)
            emitEvent(ManagerEvent.UserFeedback(R.string.county_deleted))
        }
    }

    fun updateGrape(grape: Grape) {
        viewModelScope.launch(IO) {
            val result = grapeRepository.updateGrape(grape)
            val message = when (result) {
                is Success -> R.string.grape_renamed
                is AlreadyExists -> R.string.grape_already_exists
                is InvalidName -> R.string.empty_grape_name
                else -> R.string.base_error
            }

            emitEvent(ManagerEvent.UserFeedback(message))
        }
    }

    fun deleteGrape(grape: Grape) {
        viewModelScope.launch(IO) {
            grapeRepository.deleteGrape(grape)
            emitEvent(ManagerEvent.UserFeedback(R.string.grape_deleted))
        }
    }

    fun updateReview(review: Review) {
        viewModelScope.launch(IO) {
            try {
                reviewRepository.updateReview(review)
                emitEvent(ManagerEvent.UserFeedback(R.string.review_renamed))
            } catch (e: IllegalArgumentException) {
                emitEvent(ManagerEvent.UserFeedback(R.string.empty_contest_name))
            } catch (e: SQLiteConstraintException) {
                emitEvent(ManagerEvent.UserFeedback(R.string.contest_name_already_exists))
            }
        }
    }

    fun deleteReview(review: Review) {
        viewModelScope.launch(IO) {
            reviewRepository.deleteReview(review)
            emitEvent(ManagerEvent.UserFeedback(R.string.review_deleted))
        }
    }

    fun updateFriend(friend: Friend, newName: String) {
        viewModelScope.launch(IO) {
            try {
                val newFriend = friend.copy(name = newName)
                friendRepository.updateFriend(newFriend)
                emitEvent(ManagerEvent.UserFeedback(R.string.friend_renamed))
            } catch (e: IllegalArgumentException) {
                emitEvent(ManagerEvent.UserFeedback(R.string.input_error))
            } catch (e: SQLiteConstraintException) {
                emitEvent(ManagerEvent.UserFeedback(R.string.friend_already_exists))
            }
        }
    }

    fun deleteFriend(friend: Friend) {
        viewModelScope.launch(IO) {
            friendRepository.deleteFriend(friend)
            emitEvent(ManagerEvent.UserFeedback(R.string.friend_deleted))
        }
    }

    fun selectFriendImage(friend: Friend) {
        friendPickingImageId = friend.id
    }

    fun setImageForCurrentFriend(imagePath: String) {
        viewModelScope.launch(IO) {
            val friendId = friendPickingImageId ?: return@launch
            val friend = friendRepository.getFriendByIdNotLive(friendId)
            friendRepository.updateFriend(friend.copy(imgPath = imagePath))
            friendPickingImageId = null
        }
    }

    private fun <T> createItem(
        create: suspend () -> ItemMutationResult<T>,
        message: (ItemMutationResult<T>) -> Int
    ) {
        viewModelScope.launch(IO) {
            emitEvent(ManagerEvent.UserFeedback(message(create())))
        }
    }

    private fun emitEvent(event: ManagerEvent) {
        _event.trySend(event)
    }

    companion object {
        private const val FRIEND_PICKING_IMAGE_ID_KEY = "friendPickingImageId"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                ManagerViewModel(
                    app = app,
                    countyRepository = CountyRepository.getInstance(app),
                    grapeRepository = GrapeRepository.getInstance(app),
                    reviewRepository = ReviewRepository.getInstance(app),
                    friendRepository = FriendRepository.getInstance(app),
                    createCountyUseCase = CreateCountyUseCase(CountyRepository.getInstance(app)),
                    createGrapeUseCase = CreateGrapeUseCase(GrapeRepository.getInstance(app)),
                    createReviewUseCase = CreateReviewUseCase(ReviewRepository.getInstance(app)),
                    createFriendUseCase = CreateFriendUseCase(FriendRepository.getInstance(app)),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
