package com.louis.app.cavity.ui.addbottle.viewmodel

import androidx.annotation.IdRes
import androidx.lifecycle.SavedStateHandle
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.repository.TagRepository
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.model.Tag
import com.louis.app.cavity.util.save
import com.louis.app.cavity.util.toInt
import kotlinx.coroutines.flow.combine

class OtherInfoManager(
    private val savedStateHandle: SavedStateHandle,
    private val editedBottleId: Long,
    private val tagRepository: TagRepository
) {

    private var savedPdfPath: String? by savedStateHandle save PDF_PATH_KEY

    val hasPdf: Boolean
        get() = !savedPdfPath.isNullOrBlank()

    var partialBottle: Step4Bottle? = null
        private set

    fun loadEditedBottle(bottle: Bottle) {
        if (!savedStateHandle.contains(PDF_PATH_KEY)) {
            setPdfPath(bottle.pdfPath)
        }
    }

    fun getAllTagsWithSelection() = combine(
        tagRepository.getAllTags(),
        tagRepository.getTagIdsForBottle(editedBottleId.takeIf { it > 0L } ?: -1L)
    ) { tags, selectedIds ->
        tags.also { tags -> tags.forEach { it.selected = it.id in selectedIds } }
    }

    fun setPdfPath(path: String) {
        savedPdfPath = path
    }

    fun submitOtherInfo(
        storageLocation: String,
        alcohol: Double?,
        otherInfo: String,
        @IdRes checkedSize: Int,
        addToFavorite: Boolean,
        friendIds: List<Long>,
        tags: List<Tag>
    ) {
        val size = when (checkedSize) {
            R.id.rbSlim -> BottleSize.SLIM
            R.id.rbSmall -> BottleSize.SMALL
            R.id.rbNormal -> BottleSize.NORMAL
            else /* R.id.rbMagnum */ -> BottleSize.MAGNUM
        }

        partialBottle = Step4Bottle(
            storageLocation,
            alcohol,
            otherInfo,
            size,
            addToFavorite.toInt(),
            savedPdfPath.orEmpty(),
            friendIds,
            tags
        )
    }

    data class Step4Bottle(
        val storageLocation: String,
        val alcohol: Double?,
        val otherInfo: String,
        val size: BottleSize,
        val isFavorite: Int,
        val pdfPath: String,
        val giftedBy: List<Long>,
        val tags: List<Tag>
    )

    companion object {
        private const val PDF_PATH_KEY = "addBottle.pdfPath"
    }
}
