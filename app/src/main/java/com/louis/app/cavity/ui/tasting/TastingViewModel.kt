package com.louis.app.cavity.ui.tasting

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louis.app.cavity.db.dao.BoundedTasting
import com.louis.app.cavity.domain.repository.FriendRepository
import com.louis.app.cavity.domain.repository.TastingRepository
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.util.DateFormatter
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class TastingUiState(
    val undoneTastings: List<BoundedTasting> = emptyList(),
    val friends: List<Friend> = emptyList(),
    val hasTastingToday: Boolean = false
)

class TastingViewModel(
    app: Application,
    tastingRepository: TastingRepository,
    friendRepository: FriendRepository
) : AndroidViewModel(app) {

    val uiState: StateFlow<TastingUiState> = combine(
        tastingRepository.getUndoneTastings(),
        friendRepository.getAllFriends()
    ) { tastings, friends ->
        TastingUiState(
            undoneTastings = tastings,
            friends = friends,
            hasTastingToday = tastings.any {
                DateFormatter.isToday(it.tasting.date) && !it.tasting.done
            }
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        TastingUiState()
    )

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                TastingViewModel(
                    app = app,
                    tastingRepository = TastingRepository.getInstance(app),
                    friendRepository = FriendRepository.getInstance(app)
                )
            }
        }
    }
}
