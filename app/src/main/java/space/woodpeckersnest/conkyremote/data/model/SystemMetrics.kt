package space.woodpeckersnest.conkyremote.data.model

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

@Keep
@Serializable
enum class ConnectionState {
    CONNECTING,
    CONNECTED,
    ERROR
}

@Keep
@Serializable
data class SystemMetrics(
    val timestamp: Long = System.currentTimeMillis(),
    val cpuUsagePercent: Float = 0f,
    // False while cpuUsagePercent is only a placeholder (connecting, error or no previous sample)
    val hasCpuSample: Boolean = true,
    val cpuModelName: String = "",
    val cpuCoresCount: Int = 0,
    val ramTotalMb: Long = 0,
    val ramUsedMb: Long = 0,
    val swapTotalMb: Long = 0,
    val swapUsedMb: Long = 0,
    val diskTotalGb: Double = 0.0,
    val diskUsedGb: Double = 0.0,
    val loadAverage1m: Double = 0.0,
    val loadAverage5m: Double = 0.0,
    val loadAverage15m: Double = 0.0,
    val networkRxKbps: Double = 0.0,
    val networkTxKbps: Double = 0.0,
    val uptimeSeconds: Long = 0,
    val topCpuProcessName: String = "",
    val topCpuProcessUser: String = "",
    val topCpuProcessPercent: Double = 0.0,
    val topRamProcessName: String = "",
    val topRamProcessUser: String = "",
    val topRamProcessPercent: Double = 0.0,
    val connectionState: ConnectionState = ConnectionState.CONNECTED,
    val errorMessage: String? = null
) {
    val isConnected: Boolean
        get() = connectionState == ConnectionState.CONNECTED && errorMessage == null

    val ramUsagePercent: Float
        get() = if (ramTotalMb > 0) (ramUsedMb.toFloat() / ramTotalMb.toFloat()) * 100f else 0f

    val swapUsagePercent: Float
        get() = if (swapTotalMb > 0) (swapUsedMb.toFloat() / swapTotalMb.toFloat()) * 100f else 0f

    val diskUsagePercent: Float
        get() = if (diskTotalGb > 0) ((diskUsedGb / diskTotalGb) * 100).toFloat() else 0f
}
