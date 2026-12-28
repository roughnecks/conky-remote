package space.woodpeckersnest.conkyremote.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.repository.ServerRepository

class ProfilesViewModel(
    private val repository: ServerRepository
) : ViewModel() {

    init {
        Log.d("ProfilesViewModel", "Initialized with repository: $repository")
    }

    val profiles: StateFlow<List<ServerProfile>> = repository.getProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProfileId: StateFlow<String?> = repository.getActiveProfileId()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun selectProfile(id: String) {
        viewModelScope.launch {
            repository.setActiveProfileId(id)
        }
    }

    fun addProfile(profile: ServerProfile) {
        viewModelScope.launch {
            repository.addProfile(profile)
        }
    }

    fun updateProfile(profile: ServerProfile) {
        viewModelScope.launch {
            repository.updateProfile(profile)
        }
    }

    fun toggleProfileEnabled(profile: ServerProfile, enabled: Boolean = !profile.enabled) {
        viewModelScope.launch {
            repository.updateProfile(profile.copy(enabled = enabled))
        }
    }

    fun deleteProfile(id: String) {
        viewModelScope.launch {
            repository.deleteProfile(id)
        }
    }

    suspend fun testConnection(profile: ServerProfile): Result<Unit> {
        return repository.testConnection(profile)
    }
}
