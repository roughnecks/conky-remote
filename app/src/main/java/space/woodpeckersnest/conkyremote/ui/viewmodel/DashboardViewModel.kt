package space.woodpeckersnest.conkyremote.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import space.woodpeckersnest.conkyremote.data.repository.ServerRepository
import space.woodpeckersnest.conkyremote.service.SystemMonitoringService

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val repository: ServerRepository
) : ViewModel() {

    init {
        Log.d("DashboardViewModel", "Initialized with repository: $repository")
    }

    val isMonitoringServiceRunning: StateFlow<Boolean> = SystemMonitoringService.isServiceRunning

    val profiles: StateFlow<List<ServerProfile>> = repository.getProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProfileId: StateFlow<String?> = repository.getActiveProfileId()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // Combined straight from the repository flows, NOT from the stateIn copies above: those start
    // from placeholder values (empty list / null ID) and update independently of each other, so for
    // a moment we would see "profiles loaded but no active ID" and the fallback below would pick
    // the first profile of the list and open a connection to it before the real one.
    val activeProfile: StateFlow<ServerProfile?> = combine(
        repository.getProfiles(),
        repository.getActiveProfileId()
    ) { profileList, activeId ->
        profileList.firstOrNull { it.id == activeId } ?: profileList.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val allMetrics: StateFlow<Map<String, SystemMetrics>> = repository.getAllActiveMetricsFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val refreshTrigger = kotlinx.coroutines.flow.MutableStateFlow(0L)

    val systemMetrics: StateFlow<SystemMetrics?> = combine(activeProfile, refreshTrigger) { profile, _ -> profile }
        .flatMapLatest { profile ->
            if (profile != null && profile.enabled) {
                repository.getMetricsFlow(profile.id)
            } else {
                flowOf(null)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val thresholdConfig: StateFlow<ThresholdConfig> = repository.getThresholdConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThresholdConfig())

    fun selectProfile(id: String) {
        viewModelScope.launch {
            repository.setActiveProfileId(id)
        }
    }

    fun retryConnection() {
        viewModelScope.launch {
            repository.disconnectActiveSession()
            refreshTrigger.value = System.currentTimeMillis()
        }
    }

    fun updateThresholds(config: ThresholdConfig) {
        viewModelScope.launch {
            repository.updateThresholdConfig(config)
        }
    }
}

