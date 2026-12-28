package space.woodpeckersnest.conkyremote.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import space.woodpeckersnest.conkyremote.data.model.CpuDataPoint
import space.woodpeckersnest.conkyremote.data.model.LogCategory
import space.woodpeckersnest.conkyremote.data.model.LogLevel
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepository
import space.woodpeckersnest.conkyremote.data.repository.ServerRepository
import java.util.Locale

class CpuGraphViewModel(
    private val repository: ServerRepository,
    private val logRepository: AppLogRepository
) : ViewModel() {

    companion object {
        private const val TAG = "CpuGraphViewModel"
    }

    private var recordingJob: Job? = null

    val profiles: StateFlow<List<ServerProfile>> = repository.getProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _userSelectedProfile = MutableStateFlow<ServerProfile?>(null)

    val selectedProfile: StateFlow<ServerProfile?> = combine(
        profiles,
        _userSelectedProfile
    ) { profileList, userSelected ->
        userSelected ?: profileList.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _recordingProfile = MutableStateFlow<ServerProfile?>(null)
    val recordingProfile: StateFlow<ServerProfile?> = _recordingProfile.asStateFlow()

    private val _recordingStartTime = MutableStateFlow<Long?>(null)
    val recordingStartTime: StateFlow<Long?> = _recordingStartTime.asStateFlow()

    private val _dataPoints = MutableStateFlow<List<CpuDataPoint>>(emptyList())
    val dataPoints: StateFlow<List<CpuDataPoint>> = _dataPoints.asStateFlow()

    val averageCpuPercent: StateFlow<Double> = _dataPoints.map { points ->
        if (points.isEmpty()) 0.0 else points.map { it.cpuPercent }.average()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val maxCpuPercent: StateFlow<Double> = _dataPoints.map { points ->
        if (points.isEmpty()) 0.0 else points.maxOf { it.cpuPercent }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    fun selectProfileForRecording(profile: ServerProfile) {
        _userSelectedProfile.value = profile
    }

    fun startRecording(profile: ServerProfile) {
        Log.d(TAG, "Starting CPU recording for server: ${profile.name} (${profile.id})")
        if (_isRecording.value) {
            stopRecording()
        }

        _userSelectedProfile.value = profile
        _recordingProfile.value = profile
        val startTime = System.currentTimeMillis()
        _recordingStartTime.value = startTime
        _dataPoints.value = emptyList()
        _isRecording.value = true

        logRepository.logAsync(
            level = LogLevel.INFO,
            category = LogCategory.SYSTEM,
            message = "CPU Graph recording started: '${profile.name}'",
            details = "Profile ID: ${profile.id}"
        )

        recordingJob = viewModelScope.launch {
            repository.getMetricsFlow(profile.id).collect { metrics ->
                // Skip connecting/error placeholders: they are not real 0% readings
                if (_isRecording.value && metrics.isConnected && metrics.hasCpuSample) {
                    val now = System.currentTimeMillis()
                    val elapsedSec = (now - startTime) / 1000L
                    val point = CpuDataPoint(
                        elapsedSeconds = elapsedSec,
                        cpuPercent = metrics.cpuUsagePercent.toDouble(),
                        timestamp = now
                    )
                    _dataPoints.update { current -> current + point }
                }
            }
        }
    }

    fun stopRecording() {
        Log.d(TAG, "Stopping CPU recording")
        val currentProfile = _recordingProfile.value
        val currentPoints = _dataPoints.value
        val startTime = _recordingStartTime.value

        val elapsedSeconds = if (startTime != null) {
            maxOf(0L, (System.currentTimeMillis() - startTime) / 1000L)
        } else 0L

        val mins = elapsedSeconds / 60
        val secs = elapsedSeconds % 60
        val durationFormatted = String.format(Locale.US, "%02d:%02d", mins, secs)

        val avgCpuVal = if (currentPoints.isEmpty()) 0.0 else currentPoints.map { it.cpuPercent }.average()
        val maxCpuVal = if (currentPoints.isEmpty()) 0.0 else currentPoints.maxOf { it.cpuPercent }

        val avgCpu = String.format(Locale.US, "%.1f", avgCpuVal)
        val maxCpu = String.format(Locale.US, "%.1f", maxCpuVal)

        val profileName = currentProfile?.name ?: ""
        val details = "Duration: $durationFormatted • Recorded ${currentPoints.size} samples • Avg CPU: $avgCpu% • Max CPU: $maxCpu%"

        logRepository.logAsync(
            level = LogLevel.INFO,
            category = LogCategory.SYSTEM,
            message = "CPU Graph recording stopped: '$profileName'",
            details = details
        )

        recordingJob?.cancel()
        recordingJob = null
        _isRecording.value = false
        _recordingProfile.value = null
        _recordingStartTime.value = null
        _dataPoints.value = emptyList()
    }

    fun clearChart() {
        Log.d(TAG, "Clearing chart data points")
        _dataPoints.value = emptyList()
    }
}
