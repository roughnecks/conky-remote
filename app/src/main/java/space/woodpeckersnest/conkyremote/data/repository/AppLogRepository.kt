package space.woodpeckersnest.conkyremote.data.repository

import kotlinx.coroutines.flow.Flow
import space.woodpeckersnest.conkyremote.data.model.AppLogEntry
import space.woodpeckersnest.conkyremote.data.model.LogCategory
import space.woodpeckersnest.conkyremote.data.model.LogLevel

interface AppLogRepository {
    /**
     * Emits the current list of log entries (up to 300, newest first).
     */
    fun getLogs(): Flow<List<AppLogEntry>>

    /**
     * Adds a log entry to repository storage.
     */
    suspend fun log(entry: AppLogEntry)

    /**
     * Adds a log entry with specified level, category, message, and optional details.
     */
    suspend fun log(
        level: LogLevel,
        category: LogCategory,
        message: String,
        details: String? = null
    )

    /**
     * Non-suspending asynchronous log method for calling from non-coroutine contexts.
     */
    fun logAsync(
        level: LogLevel,
        category: LogCategory,
        message: String,
        details: String? = null
    )

    /**
     * Clears all log entries from storage.
     */
    suspend fun clearLogs()
}
