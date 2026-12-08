package com.louis.app.cavity.ui.addbottle.viewmodel

import androidx.lifecycle.SavedStateHandle
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.grape.QuantifiedGrapeHelper
import com.louis.app.cavity.domain.repository.GrapeRepository
import com.louis.app.cavity.domain.repository.RepositoryUpsertResult.*
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.Grape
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

class GrapeManager(
    private val viewModelScope: CoroutineScope,
    private val repository: GrapeRepository,
    private val savedStateHandle: SavedStateHandle,
    private val onFeedback: (Int) -> Unit
) {
    private val qGrapeHelper = QuantifiedGrapeHelper()
    private val hasRestoredGrapes = savedStateHandle.contains(Q_GRAPES_KEY)
    private var savedGrapes: ArrayList<QGrapeUiModel>? by savedStateHandle save Q_GRAPES_KEY
    private val restoredGrapes = savedGrapes?.toList().orEmpty()

    private val _grapeDialogEvent = MutableSharedFlow<List<GrapeUiModel>>(extraBufferCapacity = 1)
    private val _qGrapes = MutableStateFlow(restoredGrapes)

    val grapeDialogEvent: SharedFlow<List<GrapeUiModel>> = _grapeDialogEvent.asSharedFlow()
    val qGrapes: StateFlow<List<QGrapeUiModel>> = _qGrapes.asStateFlow()

    init {
        qGrapeHelper.restore(restoredGrapes)
    }

    suspend fun loadEditedBottle(bottle: Bottle) {
        if (hasRestoredGrapes) return

        val qGrapes = repository.getQGrapesAndGrapeForBottleNotLive(bottle.id)
        if (savedStateHandle.contains(Q_GRAPES_KEY)) return

        val uiGrapes = qGrapes.map(QGrapeUiModel::fromQGrape)
        qGrapeHelper.submitQGrapes(qGrapes)
        withContext(Main) { updateQGrapes(uiGrapes) }
    }

    fun addGrapeAndQGrape(grapeName: String) {
        viewModelScope.launch(IO) {
            val grape = Grape(0, grapeName)
            val result = repository.insertGrape(grape)

            withContext(Main) {
                when (result) {
                    is Success -> addQuantifiedGrape(result.value, grapeName)
                    is AlreadyExists -> onFeedback(R.string.grape_already_exists)
                    is InvalidName -> onFeedback(R.string.empty_grape_name)
                    else -> onFeedback(R.string.base_error)
                }
            }
        }
    }

    private fun addQuantifiedGrape(grapeId: Long, grapeName: String) {
        val defaultValue = qGrapeHelper.requestAddQGrape()
        updateQGrapes(qGrapes.value + QGrapeUiModel(grapeId, grapeName, defaultValue))
    }

    // Return the checked value to tell the adapter to set the slider value accordingly
    fun updateQuantifiedGrape(qGrape: QGrapeUiModel, newValue: Int): Int {
        val checkedValue = qGrapeHelper.requestUpdateQGrape(qGrape.percentage, newValue)

        updateQGrapes(qGrapes.value.map {
            if (it.grapeId == qGrape.grapeId) it.copy(percentage = checkedValue) else it
        })

        return checkedValue
    }

    // Delete from recycler view
    fun removeQuantifiedGrape(qGrape: QGrapeUiModel) {
        qGrapeHelper.requestRemoveQGrape(qGrape)
        updateQGrapes(qGrapes.value - qGrape)
    }

    // Delete from dialog
    private fun removeQuantifiedGrape(grapeId: Long) {
        val qGrape = qGrapes.value.find { it.grapeId == grapeId } ?: return
        removeQuantifiedGrape(qGrape)
    }

    fun submitCheckedGrapes(checkableGrapes: List<GrapeUiModel>) {
        for (checkableGrape in checkableGrapes) {
            val (id, name, isChecked) = checkableGrape
            val wasChecked = qGrapes.value.any { it.grapeId == id }

            when {
                isChecked && !wasChecked -> addQuantifiedGrape(id, name)
                !isChecked && wasChecked -> removeQuantifiedGrape(id)
            }
        }
    }

    fun requestGrapeDialog() {
        viewModelScope.launch(IO) {
            val grapes = repository.getAllGrapesNotLive()
            val qGrapes = qGrapes.value.map { it.grapeId }
            val currentCheckedGrapes =
                grapes.map { GrapeUiModel(it.id, it.name, isChecked = it.id in qGrapes) }

            _grapeDialogEvent.emit(currentCheckedGrapes)
        }
    }

    private fun updateQGrapes(grapes: List<QGrapeUiModel>) {
        _qGrapes.value = grapes
        savedGrapes = ArrayList(grapes)
    }

    companion object {
        private const val Q_GRAPES_KEY = "addBottle.qGrapes"
    }
}
