package space.woodpeckersnest.conkyremote.data.model

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

@Keep
@Serializable
enum class AuthType {
    PASSWORD,
    KEY
}

@Keep
@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = 22,
    val username: String = "root",
    val authType: AuthType = AuthType.PASSWORD,
    val passwordOrKey: String = "",
    val pollingIntervalSeconds: Int = 2,
    val thresholdConfig: ThresholdConfig = ThresholdConfig(),
    val enabled: Boolean = true
)

