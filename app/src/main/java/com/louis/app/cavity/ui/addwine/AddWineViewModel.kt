package com.louis.app.cavity.ui.addwine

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
import com.louis.app.cavity.domain.repository.CountyRepository
import com.louis.app.cavity.domain.repository.WineRepository
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import com.louis.app.cavity.ui.UiEvent
import com.louis.app.cavity.ui.UiEventManager
import com.louis.app.cavity.util.toBoolean
import com.louis.app.cavity.util.toInt
import kotlinx.coroutines.Dispatchers.Default
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Navigation effects consumed by [FragmentAddWine]. User feedback is sent through [UiEventManager]. */
sealed interface AddWineEvent {
    data class WineSaved(val wine: Wine) : AddWineEvent
}

data class AddWineUiState(
    val counties: List<County> = emptyList(),
    val namings: List<String> = emptyList(),
    val form: AddWineForm = AddWineForm()
)

data class AddWineForm(
    val name: String = "",
    val naming: String = "",
    val cuvee: String = "",
    val isOrganic: Boolean = false,
    val color: WineColor = WineColor.RED,
    val selectedCountyId: Long? = null,
    val imagePath: String = ""
)

@OptIn(ExperimentalCoroutinesApi::class)
class AddWineViewModel(
    app: Application,
    private val countyRepository: CountyRepository,
    private val wineRepository: WineRepository,
    savedStateHandle: SavedStateHandle
) : AndroidViewModel(app) {

    private val editedWineId = savedStateHandle.get<Long>("editedWineId") ?: 0L
    private val initialCountyId = savedStateHandle.get<Long>("countyId")?.takeIf { it > 0L }
    private val _form = MutableStateFlow(AddWineForm(selectedCountyId = initialCountyId))
    private val _event = MutableSharedFlow<AddWineEvent>(extraBufferCapacity = 1)
    private var knownCountyIds: Set<Long>? = null

    private val counties = countyRepository.getAllCounties()
        .onEach(::selectNewCounty)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val namings = _form
        .map { form: AddWineForm -> form.selectedCountyId }
        .distinctUntilChanged()
        .flatMapLatest { countyId ->
            countyId?.let(wineRepository::getNamingsForCounty) ?: flowOf(emptyList())
        }

    val state: StateFlow<AddWineUiState> = combine(
        counties,
        namings,
        _form
    ) { counties, namings, form ->
        AddWineUiState(counties, namings, form)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AddWineUiState())

    val event: SharedFlow<AddWineEvent> = _event.asSharedFlow()

    init {
        if (editedWineId > 0L) {
            viewModelScope.launch(IO) {
                val wine = wineRepository.getWineByIdNotLive(editedWineId)
                _form.value = AddWineForm(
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

    fun saveWine() {
        val form = _form.value
        val countyId = form.selectedCountyId
        if (countyId == null) {
            UiEventManager.send(UiEvent.Snackbar(R.string.no_county))
            return
        }

        val wine = Wine(
            id = editedWineId,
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
                if (duplicate.hidden.toBoolean() && editedWineId == 0L) {
                    val reactivatedWine = duplicate.copy(hidden = false.toInt())
                    wineRepository.updateWine(reactivatedWine)
                    notifyWineSaved(reactivatedWine, R.string.wine_already_exists_emergence)
                } else {
                    UiEventManager.send(UiEvent.Snackbar(R.string.wine_already_exists))
                }
                return@launch
            }

            if (editedWineId > 0L) {
                wineRepository.updateWine(wine)
                notifyWineSaved(wine, R.string.wine_updated)
            } else {
                val wineId = wineRepository.insertWine(wine)
                notifyWineSaved(wine.copy(id = wineId), R.string.wine_added)
            }
        }
    }

    private fun notifyWineSaved(wine: Wine, @StringRes message: Int) {
        UiEventManager.send(UiEvent.Snackbar(message, R.id.snackbarAnchor))
        viewModelScope.launch { _event.emit(AddWineEvent.WineSaved(wine)) }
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
        _form.value = _form.value.transform()
    }

    private suspend fun getSimilarWineIfAny(wine: Wine): Wine? {
        val hiddenWines = wineRepository.getWineByAttributes(wine.color, wine.isOrganic, wine.cuvee)

        return withContext(Default) {
            for (hiddenWine in hiddenWines) {
                val hasCloseNames = levenshtein(hiddenWine.name.lowercase(), wine.name.lowercase()) <=
                    WINE_DUPLICATE_THRESHOLD
                val hasCloseNamings = levenshtein(hiddenWine.naming.lowercase(), wine.naming.lowercase()) <=
                    WINE_DUPLICATE_THRESHOLD
                val isSelf = hiddenWine.id == wine.id && editedWineId > 0L

                if (hasCloseNames && hasCloseNamings && !isSelf) return@withContext hiddenWine
            }

            null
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

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                AddWineViewModel(
                    app = app,
                    countyRepository = CountyRepository.getInstance(app),
                    wineRepository = WineRepository.getInstance(app),
                    savedStateHandle = createSavedStateHandle()
                )
            }
        }
    }
}
