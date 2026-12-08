package com.louis.app.cavity.ui.addwine

import android.app.Application
import android.os.Parcelable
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
import com.louis.app.cavity.domain.item.ItemMutationResult
import com.louis.app.cavity.domain.repository.CountyRepository
import com.louis.app.cavity.domain.repository.WineRepository
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import com.louis.app.cavity.ui.UiEvent
import com.louis.app.cavity.ui.UiEventManager
import com.louis.app.cavity.util.save
import com.louis.app.cavity.util.toBoolean
import com.louis.app.cavity.util.toInt
import kotlinx.coroutines.Dispatchers.Default
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize

/** Navigation effects consumed by [FragmentAddWine]. User feedback is sent through [UiEventManager]. */
sealed interface AddWineEvent {
    data class WineSaved(val wine: Wine) : AddWineEvent
}

@Parcelize
data class AddWineForm(
    val name: String = "",
    val naming: String = "",
    val cuvee: String = "",
    val isOrganic: Boolean = false,
    val color: WineColor = WineColor.RED,
    val selectedCountyId: Long? = null,
    val imagePath: String = ""
) : Parcelable

@OptIn(ExperimentalCoroutinesApi::class)
class AddWineViewModel(
    app: Application,
    private val countyRepository: CountyRepository,
    private val wineRepository: WineRepository,
    private val createCountyUseCase: CreateCountyUseCase,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private val editedWineId = savedStateHandle.get<Long>("editedWineId") ?: 0L
    private val isEditMode = editedWineId > 0L
    private val initialCountyId = savedStateHandle.get<Long>("countyId")?.takeIf { it > 0L }
    private val initialForm = AddWineForm(selectedCountyId = initialCountyId)
    private val hasRestoredForm = savedStateHandle.contains(FORM_KEY)
    private var savedForm: AddWineForm? by savedStateHandle save FORM_KEY
    private val _event = MutableSharedFlow<AddWineEvent>(extraBufferCapacity = 1)
    private var knownCountyIds: Set<Long>? = null

    val counties: StateFlow<List<County>> = countyRepository.getAllCounties()
        .onEach(::selectNewCounty)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val form: StateFlow<AddWineForm> = savedStateHandle.getStateFlow(FORM_KEY, initialForm)

    val namings: StateFlow<List<String>> = form
        .map { form: AddWineForm -> form.selectedCountyId }
        .distinctUntilChanged()
        .flatMapLatest { countyId ->
            countyId?.let(wineRepository::getNamingsForCounty) ?: flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val event: SharedFlow<AddWineEvent> = _event.asSharedFlow()

    init {
        if (isEditMode && !hasRestoredForm) {
            viewModelScope.launch(IO) {
                val wine = wineRepository.getWineByIdNotLive(editedWineId)
                savedForm = AddWineForm(
                    name = wine.name,
                    naming = wine.naming,
                    cuvee = wine.cuvee,
                    isOrganic = wine.isOrganic.toBoolean(),
                    color = wine.color,
                    selectedCountyId = wine.countyId,
                    imagePath = wine.imgPath
                )
            }
        }
    }

    fun onCountySelected(countyId: Long) {
        updateForm { copy(selectedCountyId = countyId) }
    }

    fun onImageChanged(imagePath: String) {
        updateForm { copy(imagePath = imagePath) }
    }

    fun onNameChanged(name: String) = updateForm { copy(name = name) }

    fun onNamingChanged(naming: String) = updateForm { copy(naming = naming) }

    fun onCuveeChanged(cuvee: String) = updateForm { copy(cuvee = cuvee) }

    fun onOrganicChanged(isOrganic: Boolean) = updateForm { copy(isOrganic = isOrganic) }

    fun onColorSelected(color: WineColor) = updateForm { copy(color = color) }

    fun createCounty(name: String) {
        viewModelScope.launch(IO) {
            val message = when (createCountyUseCase(name)) {
                is ItemMutationResult.Success -> R.string.county_added
                ItemMutationResult.AlreadyExists -> R.string.county_already_exists
                ItemMutationResult.InvalidInput -> R.string.empty_county_name
                ItemMutationResult.Failure -> R.string.base_error
            }
            UiEventManager.send(UiEvent.Snackbar(message))
        }
    }

    fun saveWine() {
        val form = form.value
        val countyId = form.selectedCountyId
        if (countyId == null) {
            UiEventManager.send(UiEvent.Snackbar(R.string.no_county))
            return
        }

        val wine = Wine(
            id = if (isEditMode) editedWineId else 0L,
            name = form.name.trim(),
            naming = form.naming.trim(),
            color = form.color,
            cuvee = form.cuvee.trim(),
            isOrganic = form.isOrganic.toInt(),
            imgPath = form.imagePath,
            countyId = countyId
        )

        viewModelScope.launch(IO) {
            val duplicate = getSimilarWineIfAny(wine)

            if (duplicate != null) {
                if (duplicate.hidden.toBoolean() && !isEditMode) {
                    val reactivatedWine = duplicate.copy(hidden = false.toInt())
                    wineRepository.updateWine(reactivatedWine)
                    notifyWineSaved(reactivatedWine, R.string.wine_already_exists_emergence)
                } else {
                    UiEventManager.send(UiEvent.Snackbar(R.string.wine_already_exists))
                }
                return@launch
            }

            if (isEditMode) {
                wineRepository.updateWine(wine)
                notifyWineSaved(wine, R.string.wine_updated)
            } else {
                val wineId = wineRepository.insertWine(wine)
                notifyWineSaved(wine.copy(id = wineId), R.string.wine_added)
            }
        }
    }

    private suspend fun notifyWineSaved(wine: Wine, @StringRes message: Int) {
        UiEventManager.send(UiEvent.Snackbar(message, R.id.snackbarAnchor))
        _event.emit(AddWineEvent.WineSaved(wine))
    }

    private fun selectNewCounty(counties: List<County>) {
        val newCountyId = when (val previous = knownCountyIds) {
            null -> counties.singleOrNull()?.id
            else -> counties.singleOrNull { county -> county.id !in previous }?.id
        }

        knownCountyIds = counties.mapTo(mutableSetOf()) { it.id }
        newCountyId?.let(::onCountySelected)
    }

    private inline fun updateForm(transform: AddWineForm.() -> AddWineForm) {
        savedForm = form.value.transform()
    }

    private suspend fun getSimilarWineIfAny(wine: Wine): Wine? {
        val candidates = wineRepository.getWineByAttributes(wine.color, wine.isOrganic, wine.cuvee)

        return withContext(Default) {
            candidates.firstOrNull { candidate ->
                val hasCloseNames = levenshtein(candidate.name.lowercase(), wine.name.lowercase()) <=
                    WINE_DUPLICATE_THRESHOLD
                val hasCloseNamings = levenshtein(candidate.naming.lowercase(), wine.naming.lowercase()) <=
                    WINE_DUPLICATE_THRESHOLD
                val isEditedWine = candidate.id == editedWineId && isEditMode

                hasCloseNames && hasCloseNamings && !isEditedWine
            }
        }
    }

    private fun levenshtein(lhs: CharSequence, rhs: CharSequence): Int {
        val lhsLength = lhs.length + 1
        val rhsLength = rhs.length + 1

        var cost = Array(lhsLength) { it }
        var newCost = Array(lhsLength) { 0 }

        for (i in 1 until rhsLength) {
            newCost[0] = i

            for (j in 1 until lhsLength) {
                val match = if (lhs[j - 1] == rhs[i - 1]) 0 else 1
                val costReplace = cost[j - 1] + match
                val costInsert = cost[j] + 1
                val costDelete = newCost[j - 1] + 1
                newCost[j] = costInsert.coerceAtMost(costDelete).coerceAtMost(costReplace)
            }

            val swap = cost
            cost = newCost
            newCost = swap
        }

        return cost[lhsLength - 1]
    }

    companion object {
        private const val WINE_DUPLICATE_THRESHOLD = 2
        private const val FORM_KEY = "addWineForm"

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                AddWineViewModel(
                    app = app,
                    countyRepository = CountyRepository.getInstance(app),
                    wineRepository = WineRepository.getInstance(app),
                    createCountyUseCase = CreateCountyUseCase(CountyRepository.getInstance(app)),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
