package space.woodpeckersnest.conkyremote.data.storage

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Singleton class for secure storage of SSH private keys and passwords
 * backed by hardware Android KeyStore and EncryptedSharedPreferences.
 */
class SecureCredentialStorage private constructor(context: Context?) {

    private var sharedPreferences: SharedPreferences? = null
    private val inMemoryFallback = mutableMapOf<String, String>()

    init {
        if (context != null) {
            try {
                val appContext = context.applicationContext
                val masterKey = MasterKey.Builder(appContext)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()

                sharedPreferences = EncryptedSharedPreferences.create(
                    appContext,
                    PREFS_FILENAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            } catch (e: Throwable) {
                try {
                    Log.e(TAG, "Error initializing EncryptedSharedPreferences, falling back to memory storage", e)
                } catch (_: Throwable) {
                    // Ignored in unit test JVM environments where Log is not mocked
                }
            }
        }
    }

    /**
     * Encrypts and saves raw password or SSH private key for the specified [profileId].
     */
    fun saveCredential(profileId: String, secret: String) {
        if (secret.isBlank() || (secret == MASKED_CREDENTIAL) || (secret == MASKED_CREDENTIAL_ALT)) {
            return
        }
        val prefs = sharedPreferences
        if (prefs != null) {
            prefs.edit { putString(profileId, secret) }
        } else {
            inMemoryFallback[profileId] = secret
        }
    }

    /**
     * Retrieves decrypted raw password or SSH private key for the specified [profileId].
     */
    fun getCredential(profileId: String): String? {
        val prefs = sharedPreferences
        return if (prefs != null) {
            prefs.getString(profileId, null)
        } else {
            inMemoryFallback[profileId]
        }
    }

    /**
     * Deletes stored credential for the specified [profileId].
     */
    fun deleteCredential(profileId: String) {
        val prefs = sharedPreferences
        if (prefs != null) {
            prefs.edit { remove(profileId) }
        } else {
            inMemoryFallback.remove(profileId)
        }
    }

    companion object {
        private const val TAG = "SecureCredentialStorage"
        private const val PREFS_FILENAME = "secure_server_credentials"
        const val MASKED_CREDENTIAL = "••••••••"
        const val MASKED_CREDENTIAL_ALT = "********"

        @Volatile
        private var INSTANCE: SecureCredentialStorage? = null

        fun getInstance(context: Context? = null): SecureCredentialStorage {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SecureCredentialStorage(context).also { INSTANCE = it }
            }
        }

        fun saveCredential(profileId: String, secret: String) {
            getInstance().saveCredential(profileId, secret)
        }

        fun getCredential(profileId: String): String? {
            return getInstance().getCredential(profileId)
        }

        fun deleteCredential(profileId: String) {
            getInstance().deleteCredential(profileId)
        }

        fun resetInstanceForTesting() {
            synchronized(this) {
                INSTANCE = null
            }
        }
    }
}
