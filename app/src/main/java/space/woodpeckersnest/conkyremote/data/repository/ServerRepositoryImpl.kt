package space.woodpeckersnest.conkyremote.data.repository

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import space.woodpeckersnest.conkyremote.data.model.AuthType
import space.woodpeckersnest.conkyremote.data.model.ConnectionState
import space.woodpeckersnest.conkyremote.data.model.LogCategory
import space.woodpeckersnest.conkyremote.data.model.LogLevel
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import space.woodpeckersnest.conkyremote.data.storage.SecureCredentialStorage
import java.io.ByteArrayOutputStream
import java.security.Security
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "conky_remote_settings")

class ServerRepositoryImpl(
    context: Context? = null,
    private val logRepository: AppLogRepository = context?.let { AppLogRepositoryImpl.getInstance(it) } ?: AppLogRepositoryImpl.getInstanceForTest()
) : ServerRepository {

    private val appContext = context?.applicationContext

    companion object {
        private const val TAG = "ServerRepositoryImpl"

        @Volatile
        private var INSTANCE: ServerRepositoryImpl? = null

        init {
            setupBouncyCastle()
        }

        fun setupBouncyCastle() {
            try {
                Security.removeProvider("BC")
                Security.insertProviderAt(BouncyCastleProvider(), 1)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to register BouncyCastle provider", e)
            }
        }

        fun getInstance(context: Context): ServerRepositoryImpl {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ServerRepositoryImpl(
                    context.applicationContext,
                    AppLogRepositoryImpl.getInstance(context.applicationContext)
                ).also { INSTANCE = it }
            }
        }
    }

    private val credentialStorage = SecureCredentialStorage.getInstance(context)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    private val profilesKey = stringPreferencesKey("saved_server_profiles")
    private val thresholdsKey = stringPreferencesKey("saved_threshold_config")
    private val activeProfileKey = stringPreferencesKey("active_server_profile_id")

    private val defaultProfiles = listOf(
        ServerProfile(
            id = "demo-linux-1",
            name = "Demo Linux Server",
            host = "demo",
            port = 22,
            username = "admin",
            authType = AuthType.PASSWORD,
            passwordOrKey = SecureCredentialStorage.MASKED_CREDENTIAL,
            pollingIntervalSeconds = 2
        )
    )

    private val defaultThresholds = ThresholdConfig(
        cpuWarningPercent = 80.0f,
        ramWarningPercent = 75.0f,
        diskWarningPercent = 75.0f
    )

    // Without a context (unit tests) nothing is loaded from DataStore, so the defaults are used as
    // the initial state. With a context the state starts empty and is filled by loadInitialData().
    private val _profilesState = MutableStateFlow<List<ServerProfile>>(
        if (appContext == null) defaultProfiles else emptyList()
    )
    private val _thresholdState = MutableStateFlow<ThresholdConfig>(defaultThresholds)
    private val _activeProfileIdState = MutableStateFlow<String?>(
        if (appContext == null) defaultProfiles.first().id else null
    )

    // False until the persisted data has been loaded from DataStore. The initial values above
    // must never be exposed to collectors, otherwise they can start connecting to the wrong server
    // (e.g. the first profile of the list) before the real active profile ID is known.
    // Without a context (unit tests) there is nothing to load, so it starts as loaded.
    private val _isLoaded = MutableStateFlow(appContext == null)

    // Multi-server SSH connection pool
    private val activeSessions = ConcurrentHashMap<String, Session>()

    // History map for calculating network Rx/Tx deltas
    private val networkSamples = ConcurrentHashMap<String, NetworkSample>()

    // History map for calculating CPU stat deltas
    private val cpuSamples = ConcurrentHashMap<String, CpuSample>()

    // Previous per-process CPU ticks, used to find the top CPU process between two polls
    private val processSamples = ConcurrentHashMap<String, ProcessSample>()

    // One shared polling flow per server, so that every collector reads the same samples
    private val sharedMetricsFlows = HashMap<ServerProfile, Flow<SystemMetrics>>()

    // State map for generating mock fallback metrics smoothly
    private val mockStates = ConcurrentHashMap<String, MockState>()

    private data class NetworkSample(
        val rxBytes: Long,
        val txBytes: Long,
        val timestampMs: Long
    )

    private data class CpuSample(
        val totalTicks: Long,
        val idleTicks: Long
    )

    // A PID can be reused, so the start time is needed to identify a process
    private data class ProcessKey(
        val pid: Int,
        val startTime: Long
    )

    private data class ProcessSample(
        val totalTicks: Long,
        val processTicks: Map<ProcessKey, Long>
    )

    private data class MockState(
        var cpu: Float = 25.0f,
        var ramUsed: Long = 6144L,
        var swapUsed: Long = 512L,
        var diskUsed: Double = 142.5,
        var rxKbps: Double = 125.0,
        var txKbps: Double = 45.0,
        var uptime: Long = 345600L
    )

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    init {
        setupBouncyCastle()
        appContext?.let { ctx ->
            scope.launch {
                try {
                    Log.d(TAG, "Initializing DataStore load")
                    loadInitialData(ctx)
                } catch (e: Exception) {
                    Log.e(TAG, "Error initializing DataStore in ServerRepositoryImpl", e)
                } finally {
                    // Always release the collectors, even if loading failed (defaults stay in place)
                    _isLoaded.value = true
                }
            }
        }
    }

    private suspend fun loadInitialData(ctx: Context) {
        // Only the first snapshot is read: after this, the in-memory state is the source of truth.
        // Collecting every DataStore emission could overwrite newer in-memory values (e.g. the
        // active profile ID) with stale ones and briefly re-select the wrong server.
        ctx.dataStore.data.map { preferences ->
            val profilesJson = preferences[profilesKey]
            val thresholdsJson = preferences[thresholdsKey]
            val activeId = preferences[activeProfileKey]

            val loadedProfiles = if (!profilesJson.isNullOrEmpty()) {
                try {
                    val rawList = json.decodeFromString<List<ServerProfile>>(profilesJson)
                    rawList.map { profile ->
                        if (profile.passwordOrKey.isNotBlank() &&
                            profile.passwordOrKey != SecureCredentialStorage.MASKED_CREDENTIAL &&
                            profile.passwordOrKey != SecureCredentialStorage.MASKED_CREDENTIAL_ALT
                        ) {
                            credentialStorage.saveCredential(profile.id, profile.passwordOrKey)
                        }
                        profile.copy(passwordOrKey = SecureCredentialStorage.MASKED_CREDENTIAL)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Error decoding profiles JSON, falling back to defaults", e)
                    defaultProfiles
                }
            } else {
                defaultProfiles
            }

            val loadedThresholds = if (!thresholdsJson.isNullOrEmpty()) {
                try {
                    json.decodeFromString<ThresholdConfig>(thresholdsJson)
                } catch (e: Exception) {
                    Log.w(TAG, "Error decoding thresholds JSON, falling back to defaults", e)
                    defaultThresholds
                }
            } else {
                defaultThresholds
            }

            Triple(loadedProfiles, loadedThresholds, activeId ?: loadedProfiles.firstOrNull()?.id)
        }.first().let { (profiles, thresholds, activeId) ->
            _profilesState.value = profiles
            _thresholdState.value = thresholds
            _activeProfileIdState.value = activeId ?: profiles.firstOrNull()?.id
        }
    }

    private suspend fun saveProfiles(profiles: List<ServerProfile>) {
        val sanitizedProfiles = profiles.map { it.copy(passwordOrKey = SecureCredentialStorage.MASKED_CREDENTIAL) }
        _profilesState.value = sanitizedProfiles
        appContext?.let { ctx ->
            try {
                ctx.dataStore.edit { preferences ->
                    preferences[profilesKey] = json.encodeToString(sanitizedProfiles)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error saving profiles to DataStore", e)
            }
        }
    }

    private suspend fun saveThresholds(config: ThresholdConfig) {
        _thresholdState.value = config
        appContext?.let { ctx ->
            try {
                ctx.dataStore.edit { preferences ->
                    preferences[thresholdsKey] = json.encodeToString(config)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error saving thresholds to DataStore", e)
            }
        }
    }

    /**
     * Delays the first emission of a state flow until the persisted data has been loaded.
     */
    private fun <T> Flow<T>.afterLoad(): Flow<T> = flow {
        _isLoaded.first { it }
        emitAll(this@afterLoad)
    }

    override fun getProfiles(): Flow<List<ServerProfile>> = _profilesState.asStateFlow().afterLoad()

    override suspend fun getProfileById(id: String): ServerProfile? {
        return _profilesState.value.firstOrNull { it.id == id }
    }

    override suspend fun addProfile(profile: ServerProfile) {
        if (profile.passwordOrKey.isNotBlank() &&
            profile.passwordOrKey != SecureCredentialStorage.MASKED_CREDENTIAL &&
            profile.passwordOrKey != SecureCredentialStorage.MASKED_CREDENTIAL_ALT
        ) {
            credentialStorage.saveCredential(profile.id, profile.passwordOrKey)
        }
        val sanitizedProfile = profile.copy(passwordOrKey = SecureCredentialStorage.MASKED_CREDENTIAL)
        val current = _profilesState.value.toMutableList()
        current.removeAll { it.id == sanitizedProfile.id }
        current.add(sanitizedProfile)
        saveProfiles(current)
        logRepository.logAsync(
            LogLevel.SUCCESS,
            LogCategory.PROFILE,
            "Profile created: ${sanitizedProfile.name}",
            "ID: ${sanitizedProfile.id}, Host: ${sanitizedProfile.host}:${sanitizedProfile.port}"
        )
        if (_activeProfileIdState.value.isNullOrEmpty()) {
            setActiveProfileId(sanitizedProfile.id)
        }
    }

    override suspend fun updateProfile(profile: ServerProfile) {
        disconnectSession(profile.id)
        if (profile.passwordOrKey.isNotBlank() &&
            profile.passwordOrKey != SecureCredentialStorage.MASKED_CREDENTIAL &&
            profile.passwordOrKey != SecureCredentialStorage.MASKED_CREDENTIAL_ALT
        ) {
            credentialStorage.saveCredential(profile.id, profile.passwordOrKey)
        }
        val sanitizedProfile = profile.copy(passwordOrKey = SecureCredentialStorage.MASKED_CREDENTIAL)
        val current = _profilesState.value.toMutableList()
        val index = current.indexOfFirst { it.id == sanitizedProfile.id }
        if (index >= 0) {
            current[index] = sanitizedProfile
        } else {
            current.add(sanitizedProfile)
        }
        saveProfiles(current)
        logRepository.logAsync(
            LogLevel.INFO,
            LogCategory.PROFILE,
            "Profile updated: ${sanitizedProfile.name}",
            "ID: ${sanitizedProfile.id}, Host: ${sanitizedProfile.host}:${sanitizedProfile.port}"
        )
    }

    override suspend fun deleteProfile(id: String) {
        disconnectSession(id)
        credentialStorage.deleteCredential(id)
        val current = _profilesState.value.toMutableList()
        val profileToDelete = current.firstOrNull { it.id == id }
        val profileName = profileToDelete?.name ?: id
        current.removeAll { it.id == id }
        saveProfiles(current)
        logRepository.logAsync(
            LogLevel.WARNING,
            LogCategory.PROFILE,
            "Profile deleted: '$profileName'",
            "Profile '$profileName' (ID: $id) removed"
        )
        if (_activeProfileIdState.value == id) {
            val nextId = current.firstOrNull()?.id ?: ""
            setActiveProfileId(nextId)
        }
    }

    override fun getActiveProfileId(): Flow<String?> = _activeProfileIdState.asStateFlow().afterLoad()

    override suspend fun setActiveProfileId(id: String) {
        _activeProfileIdState.value = id
        val profileName = _profilesState.value.firstOrNull { it.id == id }?.name
        val message = if (!profileName.isNullOrBlank()) {
            "Active profile switched to '$profileName'"
        } else if (id.isNotBlank()) {
            "Active profile switched to '$id'"
        } else {
            "Active profile cleared"
        }
        val details = if (!profileName.isNullOrBlank()) {
            "Active server profile set to '$profileName' (ID: $id)"
        } else {
            "Active server profile set to $id"
        }
        logRepository.logAsync(
            LogLevel.INFO,
            LogCategory.PROFILE,
            message,
            details
        )
        appContext?.let { ctx ->
            try {
                ctx.dataStore.edit { preferences ->
                    preferences[activeProfileKey] = id
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error saving active profile ID to DataStore", e)
            }
        }
    }

    /**
     * Disconnects the persistent SSH session for a specific profile ID.
     */
    @Synchronized
    override fun disconnectSession(profileId: String) {
        val session = activeSessions.remove(profileId)
        if (session != null) {
            try {
                if (session.isConnected) {
                    session.disconnect()
                }
                logRepository.logAsync(
                    LogLevel.INFO,
                    LogCategory.SSH,
                    "SSH session disconnected",
                    "Active SSH session terminated for profile ID: $profileId"
                )
            } catch (e: Exception) {
                Log.w(TAG, "Error disconnecting SSH session for profile $profileId: ${e.message}")
            }
        }
    }

    /**
     * Disconnects the active persistent SSH session, if any.
     */
    @Synchronized
    override fun disconnectActiveSession() {
        val activeId = _activeProfileIdState.value
        if (activeId != null) {
            disconnectSession(activeId)
        }
    }

    override fun getCredential(profileId: String): String? {
        return credentialStorage.getCredential(profileId)
    }

    override fun exportProfilesJson(): String {
        val redacted = _profilesState.value.map { it.copy(passwordOrKey = SecureCredentialStorage.MASKED_CREDENTIAL) }
        val jsonStr = json.encodeToString(redacted)
        logRepository.logAsync(
            LogLevel.INFO,
            LogCategory.SYSTEM,
            "Server profiles exported to JSON",
            "Exported ${redacted.size} server profiles"
        )
        return jsonStr
    }

    override suspend fun importProfilesJson(jsonString: String): Result<Int> {
        return try {
            val profiles = json.decodeFromString<List<ServerProfile>>(jsonString)
            profiles.forEach { addProfile(it) }
            logRepository.log(
                LogLevel.SUCCESS,
                LogCategory.SYSTEM,
                "Server profiles imported from JSON",
                "Successfully imported ${profiles.size} profiles"
            )
            Result.success(profiles.size)
        } catch (e: Exception) {
            logRepository.log(
                LogLevel.ERROR,
                LogCategory.SYSTEM,
                "Failed to import profiles from JSON",
                e.message ?: "Invalid JSON format"
            )
            Result.failure(e)
        }
    }

    override suspend fun testConnection(profile: ServerProfile, passphrase: String?): Result<Unit> = withContext(Dispatchers.IO) {
        val lowerHost = profile.host.lowercase().trim()
        if (lowerHost == "demo") {
            return@withContext Result.success(Unit)
        }

        try {
            val session = getOrConnectSession(profile, passphrase)
            if (session.isConnected) {
                executeCommandOnSession(session)
                Result.success(Unit)
            } else {
                Result.failure(Exception("Impossibile stabilire la connessione SSH"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Connection test failed for ${profile.host}:${profile.port}", e)
            disconnectSession(profile.id)
            val errorMsg = when {
                e is java.net.UnknownHostException || e.message?.contains("unknown host", ignoreCase = true) == true ->
                    "Unknown host '${profile.host}'"
                e is java.net.ConnectException || e.message?.contains("refused", ignoreCase = true) == true ->
                    "Connection refused on ${profile.host}:${profile.port}"
                e is java.util.concurrent.TimeoutException || e.message?.contains("timeout", ignoreCase = true) == true ->
                    "Connection timed out (${profile.host}:${profile.port})"
                e.message?.contains("Auth fail", ignoreCase = true) == true || e.message?.contains("Authentication", ignoreCase = true) == true ->
                    "Authentication failed for user '${profile.username}'"
                e.message?.contains("invalid", ignoreCase = true) == true && e.message?.contains("key", ignoreCase = true) == true ->
                    "Invalid SSH key"
                else -> e.message ?: "Connection failed to ${profile.host}:${profile.port}"
            }
            Result.failure(Exception(errorMsg, e))
        }
    }

    /**
     * Obtains an existing persistent SSH session for [profile] if connected,
     * or opens a new single persistent SSH session with a 15-second server alive interval.
     */
    @Synchronized
    fun getOrConnectSession(profile: ServerProfile, passphrase: String? = null): Session {
        val existing = activeSessions[profile.id]
        if (existing != null && existing.isConnected) {
            return existing
        }

        disconnectSession(profile.id)
        setupBouncyCastle()

        val jsch = JSch()

        val rawSecret = if (profile.passwordOrKey.isNotBlank() &&
            profile.passwordOrKey != SecureCredentialStorage.MASKED_CREDENTIAL &&
            profile.passwordOrKey != SecureCredentialStorage.MASKED_CREDENTIAL_ALT
        ) {
            profile.passwordOrKey
        } else {
            credentialStorage.getCredential(profile.id) ?: profile.passwordOrKey
        }

        if (profile.authType == AuthType.KEY && rawSecret.isNotBlank() &&
            rawSecret != SecureCredentialStorage.MASKED_CREDENTIAL &&
            rawSecret != SecureCredentialStorage.MASKED_CREDENTIAL_ALT
        ) {
            val keyData = rawSecret.trim()
            try {
                val keyContent = try {
                    val file = java.io.File(keyData)
                    if (file.exists() && file.isFile) {
                        file.readText()
                    } else {
                        keyData
                    }
                } catch (_: Exception) {
                    keyData
                }

                val normalizedKey = keyContent
                    .replace("\r\n", "\n")
                    .replace("\r", "\n")
                    .trim()
                val formattedKeyBytes = (normalizedKey + "\n").toByteArray(Charsets.UTF_8)
                val passphraseBytes = if (!passphrase.isNullOrEmpty()) passphrase.toByteArray(Charsets.UTF_8) else null

                jsch.addIdentity("key_${profile.id}", formattedKeyBytes, null, passphraseBytes)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to set SSH identity key for profile ${profile.id}: ${e.message}")
                throw IllegalArgumentException("Invalid SSH key: ${e.message}", e)
            }
        }

        val session: Session = jsch.getSession(profile.username, profile.host, profile.port)

        if (profile.authType == AuthType.PASSWORD && rawSecret.isNotBlank() &&
            rawSecret != SecureCredentialStorage.MASKED_CREDENTIAL &&
            rawSecret != SecureCredentialStorage.MASKED_CREDENTIAL_ALT
        ) {
            session.setPassword(rawSecret)
        }

        val config = java.util.Properties()
        config["StrictHostKeyChecking"] = "no"
        config["PreferredAuthentications"] = "publickey,keyboard-interactive,password"
        session.setConfig(config)
        session.setServerAliveInterval(15000)

        val timeoutMs = 5000
        try {
            session.connect(timeoutMs)
            session.timeout = timeoutMs
            logRepository.logAsync(
                LogLevel.SUCCESS,
                LogCategory.SSH,
                "SSH session connected: ${profile.name}",
                "User: ${profile.username}, Host: ${profile.host}:${profile.port}"
            )
        } catch (e: Exception) {
            logRepository.logAsync(
                LogLevel.ERROR,
                LogCategory.SSH,
                "SSH connection failed: ${profile.name}",
                e.message ?: "Failed to connect to ${profile.host}:${profile.port}"
            )
            try {
                session.disconnect()
            } catch (_: Exception) {}
            throw e
        }

        activeSessions[profile.id] = session
        return session
    }

    override fun getMetricsFlow(profile: ServerProfile): Flow<SystemMetrics> {
        if (!profile.enabled) {
            return emptyFlow()
        }
        // Name and thresholds do not affect polling, so changing them must not restart it
        val key = profile.copy(name = "", thresholdConfig = ThresholdConfig())
        return synchronized(sharedMetricsFlows) {
            sharedMetricsFlows.getOrPut(key) {
                pollMetrics(profile).shareIn(
                    scope = scope,
                    started = SharingStarted.WhileSubscribed(
                        stopTimeoutMillis = 1000L,
                        replayExpirationMillis = 0L
                    ),
                    replay = 1
                )
            }
        }
    }

    private fun pollMetrics(profile: ServerProfile): Flow<SystemMetrics> = flow {
        // Samples left over from a previous polling run are too old to compare against
        cpuSamples.remove(profile.id)
        processSamples.remove(profile.id)
        networkSamples.remove(profile.id)

        val isDemoHost = profile.host.trim().equals("demo", ignoreCase = true)

        if (!isDemoHost) {
            emit(createConnectingMetrics(profile))
        }

        while (true) {
            var metrics = fetchSshMetrics(profile)
            // CPU usage is a difference between two samples: right after the first one, take a second
            if (metrics.isConnected && !metrics.hasCpuSample) {
                delay(1000L)
                metrics = fetchSshMetrics(profile)
            }
            emit(metrics)
            val intervalMs = max(profile.pollingIntervalSeconds, 1) * 1000L
            delay(intervalMs)
        }
    }.flowOn(Dispatchers.IO)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getMetricsFlow(profileId: String): Flow<SystemMetrics> = getProfiles().flatMapLatest { profiles ->
        val profile = profiles.firstOrNull { it.id == profileId } ?: ServerProfile(
            id = profileId,
            name = "Server $profileId",
            host = "demo"
        )
        if (!profile.enabled) {
            flowOf()
        } else {
            getMetricsFlow(profile)
        }
    }.flowOn(Dispatchers.IO)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getAllActiveMetricsFlow(): Flow<Map<String, SystemMetrics>> = getProfiles()
        .flatMapLatest { profiles ->
            val enabledProfiles = profiles.filter { it.enabled }
            if (enabledProfiles.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(enabledProfiles.map { profile ->
                    getMetricsFlow(profile).map { metrics -> profile.id to metrics }
                }) { array ->
                    array.toMap()
                }
            }
        }.flowOn(Dispatchers.IO)

    override fun getThresholdConfig(): Flow<ThresholdConfig> = combine(
        getActiveProfileId(),
        getProfiles()
    ) { activeId, profiles ->
        profiles.firstOrNull { it.id == activeId }?.thresholdConfig ?: _thresholdState.value
    }.afterLoad().flowOn(Dispatchers.IO)

    override fun getThresholdConfig(profileId: String): Flow<ThresholdConfig> = getProfiles().map { profiles ->
        profiles.firstOrNull { it.id == profileId }?.thresholdConfig ?: _thresholdState.value
    }.afterLoad().flowOn(Dispatchers.IO)

    override suspend fun updateThresholdConfig(profileId: String, config: ThresholdConfig) {
        val currentProfiles = _profilesState.value.toMutableList()
        val index = currentProfiles.indexOfFirst { it.id == profileId }
        if (index >= 0) {
            val updatedProfile = currentProfiles[index].copy(thresholdConfig = config)
            currentProfiles[index] = updatedProfile
            saveProfiles(currentProfiles)
        } else {
            saveThresholds(config)
        }
        logRepository.logAsync(
            LogLevel.INFO,
            LogCategory.SYSTEM,
            "Threshold configuration updated for profile ID: $profileId",
            "CPU: ${config.cpuWarningPercent}%, RAM: ${config.ramWarningPercent}%, Disk: ${config.diskWarningPercent}%"
        )
    }

    override suspend fun updateThresholdConfig(config: ThresholdConfig) {
        val activeId = _activeProfileIdState.value ?: _profilesState.value.firstOrNull()?.id
        if (activeId != null) {
            updateThresholdConfig(activeId, config)
        } else {
            saveThresholds(config)
        }
    }

    private fun fetchSshMetrics(profile: ServerProfile): SystemMetrics {
        val isDemoHost = profile.host.trim().equals("demo", ignoreCase = true)
        if (isDemoHost) {
            Log.i(TAG, "Demo host active for profile '${profile.name}', using simulated metrics")
            return generateMockMetrics(profile, ConnectionState.CONNECTED, null)
        }

        return try {
            fetchRealSshMetrics(profile)
        } catch (e: Exception) {
            Log.e(TAG, "SSH metric fetch failed for ${profile.username}@${profile.host}:${profile.port}: ${e.message}", e)
            val reason = when {
                e is java.net.UnknownHostException || e.message?.contains("unknown host", ignoreCase = true) == true ->
                    "Unknown host (${profile.host})"
                e is java.net.ConnectException || e.message?.contains("refused", ignoreCase = true) == true ->
                    "Connection refused (${profile.host}:${profile.port})"
                e is java.util.concurrent.TimeoutException || e.message?.contains("timeout", ignoreCase = true) == true ->
                    "Connection timed out (${profile.host}:${profile.port})"
                e.message?.contains("Auth fail", ignoreCase = true) == true || e.message?.contains("Authentication", ignoreCase = true) == true ->
                    "Authentication failed for user '${profile.username}'"
                e.message?.contains("invalid", ignoreCase = true) == true && e.message?.contains("key", ignoreCase = true) == true ->
                    "Invalid SSH key"
                else -> e.message ?: "Connessione non riuscita"
            }
            createErrorMetrics(profile, "Impossibile connettersi a ${profile.host}: $reason")
        }
    }

    private fun createConnectingMetrics(profile: ServerProfile): SystemMetrics {
        return SystemMetrics(
            timestamp = System.currentTimeMillis(),
            hasCpuSample = false,
            connectionState = ConnectionState.CONNECTING,
            errorMessage = null
        )
    }

    private fun createErrorMetrics(profile: ServerProfile, errorMessage: String): SystemMetrics {
        return SystemMetrics(
            timestamp = System.currentTimeMillis(),
            cpuUsagePercent = 0f,
            hasCpuSample = false,
            cpuModelName = "",
            cpuCoresCount = 0,
            ramTotalMb = 0,
            ramUsedMb = 0,
            swapTotalMb = 0,
            swapUsedMb = 0,
            diskTotalGb = 0.0,
            diskUsedGb = 0.0,
            loadAverage1m = 0.0,
            loadAverage5m = 0.0,
            loadAverage15m = 0.0,
            networkRxKbps = 0.0,
            networkTxKbps = 0.0,
            uptimeSeconds = 0,
            connectionState = ConnectionState.ERROR,
            errorMessage = errorMessage
        )
    }

    /**
     * Executes real SSH metric fetching using JSch over Dispatchers.IO using a persistent Session.
     */
    fun fetchRealSshMetrics(profile: ServerProfile): SystemMetrics {
        val session = try {
            getOrConnectSession(profile)
        } catch (e: Exception) {
            disconnectSession(profile.id)
            throw e
        }

        val rawOutput = try {
            executeCommandOnSession(session)
        } catch (e: Exception) {
            Log.w(TAG, "SSH command execution failed on persistent session for ${profile.id}, attempting reconnect once: ${e.message}")
            disconnectSession(profile.id)
            val reconnectedSession = getOrConnectSession(profile)
            executeCommandOnSession(reconnectedSession)
        }

        return parseSshOutput(rawOutput, profile)
    }

    private fun executeCommandOnSession(session: Session): String {
        var channel: ChannelExec? = null
        val timeoutMs = 5000
        try {
            channel = session.openChannel("exec") as ChannelExec
            val command = "cat /proc/loadavg && echo \"---\" && free -m && echo \"---\" && df -BG / | tail -n 1 && echo \"---\" && cat /proc/uptime && echo \"---\" && cat /proc/net/dev && echo \"---\" && cat /proc/stat | head -n 1 && echo \"---\" && (grep -m1 \"model name\" /proc/cpuinfo | cut -d: -f2 || grep -m1 \"Hardware\" /proc/cpuinfo | cut -d: -f2 || echo \"CPU\") && echo \"===FREQ===\" && (grep -m1 \"cpu MHz\" /proc/cpuinfo | cut -d: -f2 || cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_max_freq 2>/dev/null || cat /sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq 2>/dev/null || echo \"\") && echo \"---\" && nproc && echo \"---\" && (echo \"SSHD \$PPID\"; ps -eo pid=,user:32=; echo \"===STAT===\"; cat /proc/[0-9]*/stat 2>/dev/null | awk '{ o = index(\$0, \"(\"); if (o == 0) next; rest = \$0; sub(/^.*\\) /, \"\", rest); name = substr(\$0, o + 1, length(\$0) - o - length(rest) - 2); split(rest, f, \" \"); ticks = f[12] + f[13]; if (ticks > 0) printf \"%s %.0f %s %s\\n\", \$1, ticks, f[20], name }'; true) && echo \"---\" && (ps -eo comm,user,%mem --sort=-%mem | head -n 10 || echo \"N/A N/A 0\")"
            channel.setCommand(command)

            val outputStream = ByteArrayOutputStream()
            val errorStream = ByteArrayOutputStream()
            channel.setOutputStream(outputStream)
            channel.setErrStream(errorStream)

            channel.connect(timeoutMs)

            val startTime = System.currentTimeMillis()
            while (!channel.isClosed) {
                if (System.currentTimeMillis() - startTime > 5000) {
                    throw java.util.concurrent.TimeoutException("SSH command execution timed out after 5 seconds")
                }
                Thread.sleep(50)
            }

            val rawOutput = outputStream.toString("UTF-8")
            val errOutput = errorStream.toString("UTF-8")
            if (rawOutput.isBlank() && errOutput.isNotBlank()) {
                throw RuntimeException("SSH command failed: $errOutput")
            }
            return rawOutput
        } finally {
            try {
                channel?.disconnect()
            } catch (_: Exception) {}
        }
    }

    /**
     * Parses the combined SSH output string into a SystemMetrics object.
     */
    fun parseSshOutput(rawOutput: String, profile: ServerProfile): SystemMetrics {
        val sections = rawOutput.split("---").map { it.trim() }
        val nowMs = System.currentTimeMillis()

        val (load1m, load5m, load15m) = if (sections.isNotEmpty()) parseLoadAverage(sections[0]) else Triple(0.0, 0.0, 0.0)
        val (ramTotal, ramUsed, swapTotal, swapUsed) = if (sections.size > 1) parseMemory(sections[1]) else Quad(0L, 0L, 0L, 0L)
        val (diskTotal, diskUsed) = if (sections.size > 2) parseDisk(sections[2]) else Pair(0.0, 0.0)
        val uptime = if (sections.size > 3) parseUptime(sections[3]) else 0L
        val (rxKbps, txKbps) = if (sections.size > 4) parseNetworkDev(sections[4], profile.id, nowMs) else Pair(0.0, 0.0)
        val cpuPercent = if (sections.size > 5) parseCpuStat(sections[5], profile.id) else null
        val cpuModel = if (sections.size > 6) parseCpuModelName(sections[6]) else ""
        val cpuCores = if (sections.size > 7) parseCpuCoresCount(sections[7]) else 0
        val totalTicks = cpuSamples[profile.id]?.totalTicks ?: 0L
        val (topCpuName, topCpuUser, topCpuPercent) = if (sections.size > 8) parseTopCpuProcess(sections[8], profile.id, totalTicks) else Triple("", "", 0.0)
        val (topRamName, topRamUser, topRamPercent) = if (sections.size > 9) parseTopProcess(sections[9]) else Triple("", "", 0.0)

        return SystemMetrics(
            timestamp = nowMs,
            cpuUsagePercent = cpuPercent ?: 0f,
            hasCpuSample = cpuPercent != null,
            cpuModelName = cpuModel,
            cpuCoresCount = cpuCores,
            ramTotalMb = ramTotal,
            ramUsedMb = ramUsed,
            swapTotalMb = swapTotal,
            swapUsedMb = swapUsed,
            diskTotalGb = diskTotal,
            diskUsedGb = diskUsed,
            loadAverage1m = load1m,
            loadAverage5m = load5m,
            loadAverage15m = load15m,
            networkRxKbps = rxKbps,
            networkTxKbps = txKbps,
            uptimeSeconds = uptime,
            topCpuProcessName = topCpuName,
            topCpuProcessUser = topCpuUser,
            topCpuProcessPercent = topCpuPercent,
            topRamProcessName = topRamName,
            topRamProcessUser = topRamUser,
            topRamProcessPercent = topRamPercent,
            connectionState = ConnectionState.CONNECTED,
            errorMessage = null
        )
    }

    fun parseTopProcess(section: String): Triple<String, String, Double> {
        val ignored = setOf("command", "comm", "user", "%cpu", "%mem", "ps", "top", "grep", "sed", "cat", "bash", "sh", "sshd")
        for (rawLine in section.lines()) {
            val line = rawLine.trim()
            if (line.isBlank()) continue
            val tokens = line.split("\\s+".toRegex())
            if (tokens.size < 3) continue
            if (tokens.last().contains("%")) continue
            val percent = tokens.last().toDoubleOrNull() ?: continue
            val user = tokens[tokens.size - 2]
            val name = tokens.subList(0, tokens.size - 2).joinToString(" ")
            val cleanName = name.substringAfterLast('/').lowercase()
            if (ignored.contains(cleanName) || ignored.contains(name.lowercase()) || ignored.contains(user.lowercase())) {
                continue
            }
            return Triple(name, user, percent)
        }
        return Triple("", "", 0.0)
    }

    private fun parseLoadAverage(section: String): Triple<Double, Double, Double> {
        val tokens = section.trim().split("\\s+".toRegex())
        val l1 = tokens.getOrNull(0)?.toDoubleOrNull() ?: 0.0
        val l5 = tokens.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        val l15 = tokens.getOrNull(2)?.toDoubleOrNull() ?: 0.0
        return Triple(l1, l5, l15)
    }

    private fun parseMemory(section: String): Quad<Long, Long, Long, Long> {
        var ramTotal = 0L
        var ramUsed = 0L
        var swapTotal = 0L
        var swapUsed = 0L

        for (line in section.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("Mem:", ignoreCase = true)) {
                val parts = trimmed.split("\\s+".toRegex())
                ramTotal = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                ramUsed = parts.getOrNull(2)?.toLongOrNull() ?: 0L
            } else if (trimmed.startsWith("Swap:", ignoreCase = true)) {
                val parts = trimmed.split("\\s+".toRegex())
                swapTotal = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                swapUsed = parts.getOrNull(2)?.toLongOrNull() ?: 0L
            }
        }
        return Quad(ramTotal, ramUsed, swapTotal, swapUsed)
    }

    private fun parseDisk(section: String): Pair<Double, Double> {
        val lastLine = section.lines().lastOrNull { it.isNotBlank() } ?: ""
        val parts = lastLine.split("\\s+".toRegex())

        fun parseDiskSizeToGb(s: String?): Double {
            if (s.isNullOrBlank()) return 0.0
            val cleaned = s.trim().uppercase()
            val numStr = cleaned.replace("[^0-9.]".toRegex(), "")
            val num = numStr.toDoubleOrNull() ?: return 0.0
            return when {
                cleaned.endsWith("T") -> num * 1024.0
                cleaned.endsWith("G") -> num
                cleaned.endsWith("M") -> num / 1024.0
                cleaned.endsWith("K") -> num / (1024.0 * 1024.0)
                else -> num
            }
        }

        if (parts.size >= 3) {
            val total = parseDiskSizeToGb(parts.getOrNull(1))
            val used = parseDiskSizeToGb(parts.getOrNull(2))
            return Pair(total, used)
        }
        return Pair(0.0, 0.0)
    }

    private fun parseUptime(section: String): Long {
        val firstToken = section.trim().split("\\s+".toRegex()).firstOrNull() ?: ""
        return firstToken.toDoubleOrNull()?.toLong() ?: 0L
    }

    private fun parseNetworkDev(section: String, profileId: String, nowMs: Long): Pair<Double, Double> {
        var totalRx = 0L
        var totalTx = 0L

        for (line in section.lines()) {
            val trimmed = line.trim()
            if (trimmed.contains(":") && !trimmed.startsWith("lo:", ignoreCase = true)) {
                val parts = trimmed.split(":")
                if (parts.size >= 2) {
                    val fields = parts[1].trim().split("\\s+".toRegex())
                    val rx = fields.getOrNull(0)?.toLongOrNull() ?: 0L
                    val tx = fields.getOrNull(8)?.toLongOrNull() ?: 0L
                    totalRx += rx
                    totalTx += tx
                }
            }
        }

        val last = networkSamples[profileId]
        networkSamples[profileId] = NetworkSample(totalRx, totalTx, nowMs)

        if (last != null && nowMs > last.timestampMs) {
            val deltaSec = (nowMs - last.timestampMs) / 1000.0
            if (deltaSec > 0.1) {
                val rxDelta = maxOf(0L, totalRx - last.rxBytes)
                val txDelta = maxOf(0L, totalTx - last.txBytes)
                val rxKbps = (rxDelta / 1024.0) / deltaSec
                val txKbps = (txDelta / 1024.0) / deltaSec
                return Pair(rxKbps, txKbps)
            }
        }
        return Pair(0.0, 0.0)
    }

    /**
     * Returns the process which used the most CPU since the previous poll, as a percentage of the
     * whole machine (same scale as the total CPU usage). The SSH daemon serving this app is skipped;
     * the other monitoring commands are new at every poll, so they are never compared.
     */
    fun parseTopCpuProcess(section: String, profileId: String, totalTicks: Long): Triple<String, String, Double> {
        val none = Triple("", "", 0.0)
        val lines = section.lines().map { it.trim() }
        val separator = lines.indexOf("===STAT===")
        if (separator < 0) return none

        val whitespace = "\\s+".toRegex()
        val header = lines.subList(0, separator)
        val sshdPid = header.firstOrNull { it.startsWith("SSHD ") }?.substringAfter(' ')?.trim()?.toIntOrNull()
        val users = HashMap<Int, String>()
        for (line in header) {
            val parts = line.split(whitespace, limit = 2)
            val pid = parts[0].toIntOrNull() ?: continue
            if (parts.size == 2) users[pid] = parts[1]
        }

        val ticks = HashMap<ProcessKey, Long>()
        val names = HashMap<ProcessKey, String>()
        for (line in lines.subList(separator + 1, lines.size)) {
            // Format: pid ticks starttime name (the name may contain spaces)
            val parts = line.split(whitespace, limit = 4)
            if (parts.size < 4) continue
            val pid = parts[0].toIntOrNull() ?: continue
            val used = parts[1].toLongOrNull() ?: continue
            val startTime = parts[2].toLongOrNull() ?: continue
            val key = ProcessKey(pid, startTime)
            ticks[key] = used
            names[key] = parts[3]
        }

        val last = processSamples[profileId]
        processSamples[profileId] = ProcessSample(totalTicks, ticks)
        if (last == null) return none
        val deltaTotal = totalTicks - last.totalTicks
        if (deltaTotal <= 0) return none

        var topKey: ProcessKey? = null
        var topDelta = 0L
        for ((key, current) in ticks) {
            if (key.pid == sshdPid) continue
            val previous = last.processTicks[key] ?: continue
            if (current - previous > topDelta) {
                topDelta = current - previous
                topKey = key
            }
        }

        val top = topKey ?: return none
        val percent = min(100.0, topDelta * 100.0 / deltaTotal)
        return Triple(names[top] ?: "", users[top.pid] ?: "", percent)
    }

    /**
     * Returns null when usage cannot be computed yet (no previous sample or unreadable input).
     */
    fun parseCpuStat(section: String, profileId: String): Float? {
        val statLine = section.lines().map { it.trim() }.firstOrNull { t ->
            t.startsWith("cpu ") || t.startsWith("cpu\t") || t == "cpu"
        } ?: section.trim()

        val trimmedStatLine = statLine.trim()
        if (trimmedStatLine.startsWith("cpu")) {
            val parts = trimmedStatLine.split("\\s+".toRegex())
            if (parts.size >= 5 && parts[0] == "cpu") {
                val user = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                val nice = parts.getOrNull(2)?.toLongOrNull() ?: 0L
                val system = parts.getOrNull(3)?.toLongOrNull() ?: 0L
                val idleVal = parts.getOrNull(4)?.toLongOrNull() ?: 0L
                val iowait = parts.getOrNull(5)?.toLongOrNull() ?: 0L
                val irq = parts.getOrNull(6)?.toLongOrNull() ?: 0L
                val softirq = parts.getOrNull(7)?.toLongOrNull() ?: 0L
                val steal = parts.getOrNull(8)?.toLongOrNull() ?: 0L

                val total = user + nice + system + idleVal + iowait + irq + softirq + steal
                val idle = idleVal + iowait

                val last = cpuSamples[profileId]
                cpuSamples[profileId] = CpuSample(total, idle)

                if (last != null && last.totalTicks > 0) {
                    val deltaTotal = total - last.totalTicks
                    val deltaIdle = idle - last.idleTicks
                    if (deltaTotal > 0) {
                        val usage = ((deltaTotal - deltaIdle).toDouble() * 100.0 / deltaTotal.toDouble()).toFloat()
                        return max(0f, min(100f, usage))
                    } else {
                        return null
                    }
                } else {
                    return null
                }
            }
        }

        val idleMatch = "([0-9]+(?:\\.[0-9]+)?)\\s*(?:%|\\s)*id".toRegex().find(section)
        if (idleMatch != null) {
            val idleVal = idleMatch.groupValues[1].toFloatOrNull()
            if (idleVal != null) {
                return max(0f, min(100f, 100f - idleVal))
            }
        }

        return null
    }

    fun parseCpuModelName(section: String): String {
        val raw = section.trim()
        if (raw.isBlank()) return ""
        val parts = raw.split("===FREQ===")
        val rawModel = parts.getOrNull(0)?.trim() ?: ""
        val rawFreq = parts.getOrNull(1)?.trim() ?: ""
        return cleanCpuModelName(rawModel, rawFreq)
    }

    fun cleanCpuModelName(rawModelName: String, rawFreq: String? = null): String {
        var text = rawModelName.trim()
        val firstLine = text.lines().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        text = if (firstLine.contains(":")) {
            firstLine.substringAfter(":").trim()
        } else {
            firstLine
        }

        // 1. Remove text inside parentheses e.g. (with IBPB), (R), (TM) -> regex \([^)]*\)
        text = text.replace(Regex("\\([^)]*\\)"), "")

        // 2. Remove the word "Processor" or "processor" (case-insensitive)
        text = text.replace(Regex("(?i)\\bProcessor\\b"), "")

        // 3. Remove redundant occurrences of "CPU" or "cpu" (case-insensitive)
        text = text.replace(Regex("(?i)\\bCPU\\b"), "")

        // 4. Remove redundant core counts if present in model string e.g. "8-Core", "16-Core", "64-Core"
        text = text.replace(Regex("(?i)\\b\\d+-(?:Core|core)s?\\b"), "")
        text = text.replace(Regex("(?i)\\b\\d+\\s+(?:Core|core)s?\\b"), "")

        // Check if GHz is already present in the model name (e.g. "@ 3.80GHz", "3.80GHz", "3.8 GHz")
        val ghzRegex = Regex("(?i)(?:@\\s*)?(\\d+(?:\\.\\d+)?)\\s*GHz")
        val ghzMatch = ghzRegex.find(text)

        var ghzString: String? = null

        if (ghzMatch != null) {
            val numVal = ghzMatch.groupValues[1].toDoubleOrNull()
            if (numVal != null && numVal > 0) {
                ghzString = formatGhz(numVal)
            }
            text = text.replace(ghzMatch.value, "")
        } else {
            // Try to parse rawFreq if GHz was not in model name
            val freqMhz = parseFrequencyMhz(rawFreq)
            if (freqMhz != null && freqMhz > 0) {
                val ghzVal = freqMhz / 1000.0
                ghzString = formatGhz(ghzVal)
            }
        }

        // Clean up '@' symbol and extra double spaces
        text = text.replace("@", "")
        text = text.replace(Regex("\\s+"), " ").trim()

        if (text.equals("CPU", ignoreCase = true)) {
            text = ""
        }

        if (ghzString != null) {
            text = if (text.isNotBlank()) "$text $ghzString" else ghzString
        }

        return text.trim()
    }

    private fun formatGhz(ghz: Double): String {
        val formatted = String.format(java.util.Locale.US, "%.2f", ghz)
        val trimmed = if (formatted.endsWith("0")) {
            String.format(java.util.Locale.US, "%.1f", ghz)
        } else {
            formatted
        }
        return "$trimmed GHz"
    }

    private fun parseFrequencyMhz(rawFreq: String?): Double? {
        if (rawFreq.isNullOrBlank()) return null
        val firstLine = rawFreq.lines().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        val cleaned = if (firstLine.contains(":")) {
            firstLine.substringAfter(":").trim()
        } else {
            firstLine
        }
        val numStr = cleaned.replace("[^0-9.]".toRegex(), "")
        val valDouble = numStr.toDoubleOrNull() ?: return null
        return if (valDouble > 100000.0) {
            valDouble / 1000.0
        } else {
            valDouble
        }
    }

    private fun parseCpuCoresCount(section: String): Int {
        val raw = section.trim()
        val firstLine = raw.lines().firstOrNull { it.isNotBlank() }?.trim() ?: ""
        return firstLine.toIntOrNull() ?: 0
    }

    private fun generateMockMetrics(
        profile: ServerProfile,
        connectionState: ConnectionState,
        errorMessage: String?
    ): SystemMetrics {
        val state = mockStates.getOrPut(profile.id) { MockState() }

        if (connectionState != ConnectionState.ERROR) {
            state.cpu = max(5.0f, min(95.0f, state.cpu + Random.nextFloat() * 8.0f - 4.0f))
            state.ramUsed = max(2048L, min(15872L, state.ramUsed + Random.nextLong(-128, 128)))
            state.swapUsed = max(100L, min(4096L, state.swapUsed + Random.nextLong(-16, 16)))
            state.diskUsed = min(490.0, max(50.0, state.diskUsed + Random.nextDouble(-0.01, 0.05)))
            state.rxKbps = max(5.0, state.rxKbps + Random.nextDouble(-20.0, 30.0))
            state.txKbps = max(2.0, state.txKbps + Random.nextDouble(-10.0, 15.0))
            state.uptime += profile.pollingIntervalSeconds
        }

        val load1m = (state.cpu / 25.0f) + Random.nextDouble(-0.1, 0.1)
        val load5m = max(0.1, load1m * 0.9 + Random.nextDouble(-0.05, 0.05))
        val load15m = max(0.1, load5m * 0.85 + Random.nextDouble(-0.02, 0.02))

        return SystemMetrics(
            timestamp = System.currentTimeMillis(),
            cpuUsagePercent = state.cpu,
            cpuModelName = "Intel Core i7-10700K 3.8 GHz",
            cpuCoresCount = 16,
            ramTotalMb = 16384L,
            ramUsedMb = state.ramUsed,
            swapTotalMb = 4096L,
            swapUsedMb = state.swapUsed,
            diskTotalGb = 500.0,
            diskUsedGb = state.diskUsed,
            loadAverage1m = max(0.05, load1m),
            loadAverage5m = max(0.05, load5m),
            loadAverage15m = max(0.05, load15m),
            networkRxKbps = state.rxKbps,
            networkTxKbps = state.txKbps,
            uptimeSeconds = state.uptime,
            topCpuProcessName = "mysqld",
            topCpuProcessUser = "root",
            topCpuProcessPercent = 14.5,
            topRamProcessName = "java",
            topRamProcessUser = "www-data",
            topRamProcessPercent = 18.2,
            connectionState = connectionState,
            errorMessage = errorMessage
        )
    }
}

