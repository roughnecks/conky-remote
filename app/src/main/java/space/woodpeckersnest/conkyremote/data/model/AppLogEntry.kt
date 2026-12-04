package space.woodpeckersnest.conkyremote.data.model

import androidx.annotation.Keep
import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Keep
@Serializable
enum class LogLevel {
    INFO,
    WARNING,
    ERROR,
    SUCCESS
}

@Keep
@Serializable
enum class LogCategory {
    SSH,
    ALERT,
    PROFILE,
    SYSTEM
}

@Keep
@Serializable
data class AppLogEntry(
    val id: String = java.util.UUID.randomUUID().toString(),
    val timestamp: String = createFormattedTimestamp(),
    val level: LogLevel,
    val category: LogCategory,
    val message: String,
    val details: String? = null
) {
    companion object {
        private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        fun createFormattedTimestamp(): String {
            return LocalDateTime.now().format(dateTimeFormatter)
        }
    }
}
