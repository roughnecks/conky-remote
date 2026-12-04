package space.woodpeckersnest.conkyremote.data.model

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

@Keep
@Serializable
data class ThresholdConfig(
    val cpuWarningPercent: Float = 80.0f,
    val ramWarningPercent: Float = 75.0f,
    val diskWarningPercent: Float = 75.0f
)
