package space.woodpeckersnest.conkyremote.data.repository

import kotlinx.coroutines.flow.Flow
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig

interface ServerRepository {
    /**
     * Returns a Flow emitting the list of all configured server profiles.
     */
    fun getProfiles(): Flow<List<ServerProfile>>

    /**
     * Retrieves a single server profile by its unique ID, or null if not found.
     */
    suspend fun getProfileById(id: String): ServerProfile?

    /**
     * Adds a new server profile to persistence.
     */
    suspend fun addProfile(profile: ServerProfile)

    /**
     * Updates an existing server profile.
     */
    suspend fun updateProfile(profile: ServerProfile)

    /**
     * Deletes a server profile by its unique ID.
     */
    suspend fun deleteProfile(id: String)

    /**
     * Returns a Flow emitting the currently active server profile ID.
     */
    fun getActiveProfileId(): Flow<String?>

    /**
     * Sets the active server profile ID.
     */
    suspend fun setActiveProfileId(id: String)

    /**
     * Returns a Flow emitting system metrics periodically for a given active profile.
     */
    fun getMetricsFlow(profile: ServerProfile): Flow<SystemMetrics>

    /**
     * Returns a Flow emitting system metrics periodically for a given active profile ID.
     */
    fun getMetricsFlow(profileId: String): Flow<SystemMetrics>

    /**
     * Returns a Flow emitting real-time system metrics for all configured profiles concurrently.
     */
    fun getAllActiveMetricsFlow(): Flow<Map<String, SystemMetrics>>

    /**
     * Returns a Flow emitting the current system warning thresholds for the active profile.
     */
    fun getThresholdConfig(): Flow<ThresholdConfig>

    /**
     * Returns a Flow emitting warning thresholds for a specific server profile ID.
     */
    fun getThresholdConfig(profileId: String): Flow<ThresholdConfig>

    /**
     * Updates the system warning thresholds for the active profile.
     */
    suspend fun updateThresholdConfig(config: ThresholdConfig)

    /**
     * Updates the system warning thresholds for a specific profile ID.
     */
    suspend fun updateThresholdConfig(profileId: String, config: ThresholdConfig)

    /**
     * Disconnects the persistent SSH session for the active profile.
     */
    fun disconnectActiveSession()

    /**
     * Disconnects the persistent SSH session for a specific profile ID.
     */
    fun disconnectSession(profileId: String)

    /**
     * Retrieves raw credentials (password or SSH private key) from secure storage for execution.
     */
    fun getCredential(profileId: String): String?

    /**
     * Exports server profiles as a JSON string with raw passwords and private keys redacted ("••••••••").
     */
    fun exportProfilesJson(): String

    /**
     * Imports server profiles from a JSON string into persistence.
     */
    suspend fun importProfilesJson(jsonString: String): Result<Int>

    /**
     * Tests connection parameters for a server profile before saving/activating.
     */
    suspend fun testConnection(profile: ServerProfile, passphrase: String? = null): Result<Unit>
}
