package space.woodpeckersnest.conkyremote.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import space.woodpeckersnest.conkyremote.data.model.AppLogEntry
import space.woodpeckersnest.conkyremote.data.model.LogCategory
import space.woodpeckersnest.conkyremote.data.model.LogLevel
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepository

enum class LogFilter(val label: String) {
    ALL("ALL"),
    SSH("SSH"),
    ALERT("ALERT"),
    PROFILE("PROFILE"),
    ERROR("ERROR")
}

class LogsViewModel(
    private val repository: AppLogRepository
) : ViewModel() {

    companion object {
        private const val TAG = "LogsViewModel"
    }

    private val _selectedFilter = MutableStateFlow(LogFilter.ALL)
    val selectedFilter: StateFlow<LogFilter> = _selectedFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val rawLogs: StateFlow<List<AppLogEntry>> = repository.getLogs()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val filteredLogs: StateFlow<List<AppLogEntry>> = combine(
        rawLogs,
        _selectedFilter,
        _searchQuery
    ) { logs, filter, query ->
        logs.filter { entry ->
            val matchesFilter = when (filter) {
                LogFilter.ALL -> true
                LogFilter.SSH -> entry.category == LogCategory.SSH
                LogFilter.ALERT -> entry.category == LogCategory.ALERT
                LogFilter.PROFILE -> entry.category == LogCategory.PROFILE
                LogFilter.ERROR -> entry.level == LogLevel.ERROR
            }
            val matchesQuery = if (query.isBlank()) {
                true
            } else {
                val q = query.trim()
                entry.message.contains(q, ignoreCase = true) ||
                    entry.category.name.contains(q, ignoreCase = true) ||
                    entry.level.name.contains(q, ignoreCase = true) ||
                    entry.timestamp.contains(query, ignoreCase = true) ||
                    (entry.details?.contains(q, ignoreCase = true) == true)
            }
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setFilter(filter: LogFilter) {
        _selectedFilter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearLogs() {
        viewModelScope.launch {
            Log.d(TAG, "Clearing all logs from ViewModel")
            repository.clearLogs()
        }
    }

    fun getFormattedLogsText(): String {
        val currentLogs = filteredLogs.value
        if (currentLogs.isEmpty()) {
            return "No logs available."
        }
        return currentLogs.joinToString("\n") { entry ->
            val detailsPart = if (!entry.details.isNullOrBlank()) " | Details: ${entry.details}" else ""
            "[${entry.timestamp}] [${entry.level.name}] [${entry.category.name}] ${entry.message}$detailsPart"
        }
    }
}
