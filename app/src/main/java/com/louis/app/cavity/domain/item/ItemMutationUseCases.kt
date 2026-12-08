package com.louis.app.cavity.domain.item

import com.louis.app.cavity.domain.repository.CountyRepository
import com.louis.app.cavity.domain.repository.FriendRepository
import com.louis.app.cavity.domain.repository.GrapeRepository
import com.louis.app.cavity.domain.repository.RepositoryUpsertResult
import com.louis.app.cavity.domain.repository.ReviewRepository
import com.louis.app.cavity.domain.repository.TagRepository
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.model.Grape
import com.louis.app.cavity.model.Review
import com.louis.app.cavity.model.Tag

sealed interface ItemMutationResult<out T> {
    data class Success<out T>(val item: T) : ItemMutationResult<T>
    data object AlreadyExists : ItemMutationResult<Nothing>
    data object InvalidInput : ItemMutationResult<Nothing>
    data object Failure : ItemMutationResult<Nothing>
}

class CreateCountyUseCase(private val countyRepository: CountyRepository) {
    suspend operator fun invoke(name: String): ItemMutationResult<County> {
        val normalizedName = name.trim()
        val counties = countyRepository.getAllCountiesNotLive()
        if (counties.any { it.name.equals(normalizedName, ignoreCase = true) }) {
            return ItemMutationResult.AlreadyExists
        }

        val county = County(name = normalizedName, prefOrder = counties.size)
        return countyRepository.insertCounty(county).toItemResult { id -> county.copy(id = id) }
    }
}

class CreateGrapeUseCase(private val grapeRepository: GrapeRepository) {
    suspend operator fun invoke(name: String): ItemMutationResult<Grape> {
        val grape = Grape(id = 0, name = name.trim())
        return grapeRepository.insertGrape(grape).toItemResult { id -> grape.copy(id = id) }
    }
}

class CreateReviewUseCase(private val reviewRepository: ReviewRepository) {
    suspend operator fun invoke(name: String, type: Int): ItemMutationResult<Review> {
        val review = Review(id = 0, contestName = name.trim(), type = type)
        if (!review.hasValidName()) return ItemMutationResult.InvalidInput
        return reviewRepository.insertReview(review).toItemResult { id -> review.copy(id = id) }
    }
}

class CreateFriendUseCase(private val friendRepository: FriendRepository) {
    suspend operator fun invoke(name: String): ItemMutationResult<Friend> {
        val friend = Friend(id = 0, name = name.trim(), imgPath = "")
        return friendRepository.insertFriend(friend).toItemResult { id -> friend.copy(id = id) }
    }
}

class CreateTagUseCase(private val tagRepository: TagRepository) {
    suspend operator fun invoke(name: String): ItemMutationResult<Tag> {
        val tag = Tag(id = 0, name = name.trim())
        return tagRepository.insertTag(tag).toItemResult { id -> tag.copy(id = id) }
    }
}

class UpdateTagUseCase(private val tagRepository: TagRepository) {
    suspend operator fun invoke(tag: Tag): ItemMutationResult<Tag> {
        val updatedTag = tag.copy(name = tag.name.trim())
        return tagRepository.updateTag(updatedTag).toItemResult { updatedTag }
    }
}

private inline fun <T> RepositoryUpsertResult<Long>.toItemResult(
    item: (Long) -> T
): ItemMutationResult<T> = when (this) {
    is RepositoryUpsertResult.Success -> ItemMutationResult.Success(item(value))
    RepositoryUpsertResult.AlreadyExists -> ItemMutationResult.AlreadyExists
    RepositoryUpsertResult.InvalidName -> ItemMutationResult.InvalidInput
    RepositoryUpsertResult.Failure -> ItemMutationResult.Failure
}
