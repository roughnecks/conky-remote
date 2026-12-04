package space.woodpeckersnest.conkyremote.data.repository

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import space.woodpeckersnest.conkyremote.data.model.AppLogEntry
import space.woodpeckersnest.conkyremote.data.model.LogCategory
import space.woodpeckersnest.conkyremote.data.model.LogLevel
import kotlin.coroutines.CoroutineContext

private val Context.logsDataStore: DataStore<Preferences> by preferencesDataStore(name = "conky_remote_app_logs")

class AppLogRepositoryImpl private constructor(
    context: Context? = null,
    coroutineContext: CoroutineContext = Dispatchers.IO
) : AppLogRepository {

    private val appContext = context?.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + coroutineContext)
    private val mutex = Mutex()

    private val logsKey = stringPreferencesKey("saved_app_log_entries")
    // encodeDefaults = true is required: AppLogEntry.timestamp has a default value (the current time),
    // and without it the field is omitted when written within the same second it was created,
    // so on the next launch it would be re-created with the load time instead of the original one.
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }

    private val _logsState = MutableStateFlow<List<AppLogEntry>>(emptyList())

    companion object {
        private const val TAG = "AppLogRepositoryImpl"
        const val MAX_LOG_ENTRIES = 300

        @Volatile
        private var INSTANCE: AppLogRepositoryImpl? = null

        fun getInstance(context: Context): AppLogRepositoryImpl {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppLogRepositoryImpl(context.applicationContext).also { INSTANCE = it }
            }
        }

        fun getInstanceForTest(coroutineContext: CoroutineContext = Dispatchers.Unconfined): AppLogRepositoryImpl {
            return AppLogRepositoryImpl(null, coroutineContext)
        }
    }

    init {
        appContext?.let { ctx ->
            scope.launch {
                loadLogsFromDataStore(ctx)
            }
        }
    }

    private suspend fun loadLogsFromDataStore(ctx: Context) {
        mutex.withLock {
            try {
                val preferences = ctx.logsDataStore.data.firstOrNull()
                val jsonString = preferences?.get(logsKey)
                if (!jsonString.isNullOrEmpty()) {
                    val loaded = json.decodeFromString<List<AppLogEntry>>(jsonString)
                    _logsState.value = loaded.take(MAX_LOG_ENTRIES)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading logs from DataStore", e)
            }
        }
    }

    override fun getLogs(): Flow<List<AppLogEntry>> = _logsState.asStateFlow()

    override suspend fun log(entry: AppLogEntry) {
        mutex.withLock {
            val updated = (listOf(entry) + _logsState.value).take(MAX_LOG_ENTRIES)
            _logsState.value = updated
            persistLogs(updated)
        }
    }

    override suspend fun log(
        level: LogLevel,
        category: LogCategory,
        message: String,
        details: String?
    ) {
        val entry = AppLogEntry(
            timestamp = AppLogEntry.createFormattedTimestamp(),
            level = level,
            category = category,
            message = message,
            details = details
        )
        log(entry)
    }

    override fun logAsync(
        level: LogLevel,
        category: LogCategory,
        message: String,
        details: String?
    ) {
        scope.launch {
            log(level, category, message, details)
        }
    }

    override suspend fun clearLogs() {
        mutex.withLock {
            _logsState.value = emptyList()
            appContext?.let { ctx ->
                try {
                    ctx.logsDataStore.edit { preferences ->
                        preferences.remove(logsKey)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error clearing logs from DataStore", e)
                }
            }
        }
    }

    private suspend fun persistLogs(logs: List<AppLogEntry>) {
        appContext?.let { ctx ->
            try {
                val jsonString = json.encodeToString(logs)
                ctx.logsDataStore.edit { preferences ->
                    preferences[logsKey] = jsonString
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error persisting logs to DataStore", e)
            }
        }
    }
}

