package space.woodpeckersnest.conkyremote.data.model

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

@Keep
@Serializable
data class CpuDataPoint(
    val elapsedSeconds: Long,
    val cpuPercent: Double,
    val timestamp: Long = System.currentTimeMillis()
)
