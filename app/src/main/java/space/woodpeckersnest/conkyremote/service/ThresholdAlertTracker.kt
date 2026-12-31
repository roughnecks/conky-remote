package space.woodpeckersnest.conkyremote.service

import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

enum class MetricType {
    CPU,
    RAM,
    DISK,
    DISCONNECTION
}

data class AlertTrigger(
    val type: MetricType,
    val title: String,
    val message: String,
    val logMessage: String = "",
    val logDetails: String = ""
)

class ThresholdAlertTracker {
    private data class ProfileTrackerState(
        var cpuConsecutiveCount: Int = 0,
        var ramConsecutiveCount: Int = 0,
        var diskConsecutiveCount: Int = 0,
        var isCpuAlertActive: Boolean = false,
        var isRamAlertActive: Boolean = false,
        var isDiskAlertActive: Boolean = false,
        var lastIsConnected: Boolean? = null,
        var isDisconnectedAlertActive: Boolean = false
    )

    private val profileStates = ConcurrentHashMap<String, ProfileTrackerState>()

    fun getCpuConsecutiveCount(profileId: String): Int =
        profileStates[profileId]?.cpuConsecutiveCount ?: 0

    fun getRamConsecutiveCount(profileId: String): Int =
        profileStates[profileId]?.ramConsecutiveCount ?: 0

    fun getDiskConsecutiveCount(profileId: String): Int =
        profileStates[profileId]?.diskConsecutiveCount ?: 0

    fun isCpuAlertActive(profileId: String): Boolean =
        profileStates[profileId]?.isCpuAlertActive ?: false

    fun isRamAlertActive(profileId: String): Boolean =
        profileStates[profileId]?.isRamAlertActive ?: false

    fun isDiskAlertActive(profileId: String): Boolean =
        profileStates[profileId]?.isDiskAlertActive ?: false

    fun isDisconnectedAlertActive(profileId: String): Boolean =
        profileStates[profileId]?.isDisconnectedAlertActive ?: false

    val cpuConsecutiveCount: Int
        get() = profileStates.values.firstOrNull()?.cpuConsecutiveCount ?: 0

    val ramConsecutiveCount: Int
        get() = profileStates.values.firstOrNull()?.ramConsecutiveCount ?: 0

    val diskConsecutiveCount: Int
        get() = profileStates.values.firstOrNull()?.diskConsecutiveCount ?: 0

    val isCpuAlertActive: Boolean
        get() = profileStates.values.any { it.isCpuAlertActive }

    val isRamAlertActive: Boolean
        get() = profileStates.values.any { it.isRamAlertActive }

    val isDiskAlertActive: Boolean
        get() = profileStates.values.any { it.isDiskAlertActive }

    fun reset() {
        profileStates.clear()
    }

    fun reset(profileId: String) {
        profileStates.remove(profileId)
    }

    fun evaluate(
        profile: ServerProfile?,
        metrics: SystemMetrics?,
        thresholdConfig: ThresholdConfig = profile?.thresholdConfig ?: ThresholdConfig()
    ): List<AlertTrigger> {
        if (profile == null || metrics == null) {
            return emptyList()
        }

        val requiredTicks = max(1, 120 / max(1, profile.pollingIntervalSeconds))
        val state = profileStates.getOrPut(profile.id) { ProfileTrackerState() }
        val alerts = mutableListOf<AlertTrigger>()
        val serverName = profile.name

        // CPU Alert logic: triggers after requiredTicks consecutive cycles (at least 2 consecutive minutes)
        if (metrics.cpuUsagePercent >= thresholdConfig.cpuWarningPercent) {
            state.cpuConsecutiveCount++
            if (state.cpuConsecutiveCount >= requiredTicks && !state.isCpuAlertActive) {
                state.isCpuAlertActive = true
                alerts.add(
                    AlertTrigger(
                        type = MetricType.CPU,
                        title = formatAlertTitle("High CPU", serverName),
                        message = formatCpuAlertText(
                            thresholdConfig.cpuWarningPercent,
                            metrics.cpuUsagePercent,
                            requiredTicks
                        )
                    )
                )
            }
        } else {
            state.cpuConsecutiveCount = 0
            state.isCpuAlertActive = false
        }

        // RAM Alert logic: triggers after requiredTicks consecutive cycles (at least 2 consecutive minutes)
        if (metrics.ramUsagePercent >= thresholdConfig.ramWarningPercent) {
            state.ramConsecutiveCount++
            if (state.ramConsecutiveCount >= requiredTicks && !state.isRamAlertActive) {
                state.isRamAlertActive = true
                alerts.add(
                    AlertTrigger(
                        type = MetricType.RAM,
                        title = formatAlertTitle("High RAM", serverName),
                        message = formatRamAlertText(
                            metrics.ramUsagePercent,
                            metrics.ramUsedMb,
                            metrics.ramTotalMb
                        )
                    )
                )
            }
        } else {
            state.ramConsecutiveCount = 0
            state.isRamAlertActive = false
        }

        // Disk Alert logic: triggers after requiredTicks consecutive cycles (at least 2 consecutive minutes)
        if (metrics.diskUsagePercent >= thresholdConfig.diskWarningPercent) {
            state.diskConsecutiveCount++
            if (state.diskConsecutiveCount >= requiredTicks && !state.isDiskAlertActive) {
                state.isDiskAlertActive = true
                alerts.add(
                    AlertTrigger(
                        type = MetricType.DISK,
                        title = formatAlertTitle("High Disk", serverName),
                        message = formatDiskAlertText(
                            metrics.diskUsagePercent,
                            metrics.diskUsedGb,
                            metrics.diskTotalGb
                        )
                    )
                )
            }
        } else {
            state.diskConsecutiveCount = 0
            state.isDiskAlertActive = false
        }

        // Disconnection & Connection Failure Tracking logic
        val isConnected = metrics.isConnected
        val isConnecting = metrics.connectionState == space.woodpeckersnest.conkyremote.data.model.ConnectionState.CONNECTING && metrics.errorMessage == null

        if (!isConnecting) {
            val isInitialFailure = state.lastIsConnected == null && !isConnected
            val isConnectionDrop = state.lastIsConnected == true && !isConnected

            if ((isInitialFailure || isConnectionDrop) && !state.isDisconnectedAlertActive) {
                state.isDisconnectedAlertActive = true
                state.lastIsConnected = false
                val errorMsg = metrics.errorMessage ?: "Connection failed"
                alerts.add(
                    AlertTrigger(
                        type = MetricType.DISCONNECTION,
                        title = formatDisconnectionTitle(serverName),
                        message = formatDisconnectionMessage(serverName, profile.host),
                        logMessage = formatDisconnectionLogMessage(serverName),
                        logDetails = formatDisconnectionLogDetails(profile.host, errorMsg)
                    )
                )
            } else if (isConnected) {
                state.isDisconnectedAlertActive = false
                state.lastIsConnected = true
            }
        }

        return alerts
    }

    companion object {
        fun formatAlertTitle(metricName: String, serverName: String): String {
            val typeStr = if (metricName.startsWith("High ")) metricName else "High $metricName"
            return "⚠️ $typeStr Warning • $serverName"
        }

        fun formatCpuAlertText(warningThreshold: Float, currentUsage: Float, consecutiveChecks: Int = 5): String {
            return "CPU usage has been above ${warningThreshold.roundToInt()}% for $consecutiveChecks consecutive checks (Currently ${currentUsage.roundToInt()}%)"
        }

        fun formatRamAlertText(ramPercent: Float, ramUsedMb: Long, ramTotalMb: Long): String {
            val usedGb = String.format(Locale.US, "%.1f", ramUsedMb / 1024.0)
            val totalGb = String.format(Locale.US, "%.1f", ramTotalMb / 1024.0)
            return "RAM usage exceeded warning threshold: ${ramPercent.roundToInt()}% ($usedGb/$totalGb GB)"
        }

        fun formatDiskAlertText(diskPercent: Float, diskUsedGb: Double, diskTotalGb: Double): String {
            fun formatGb(gb: Double): String {
                return if (gb % 1.0 == 0.0) {
                    gb.toInt().toString()
                } else {
                    String.format(Locale.US, "%.1f", gb)
                }
            }
            val usedStr = formatGb(diskUsedGb)
            val totalStr = formatGb(diskTotalGb)
            return "Disk usage exceeded warning threshold: ${diskPercent.roundToInt()}% ($usedStr/$totalStr GB)"
        }

        fun formatDisconnectionTitle(serverName: String): String {
            return "⚠️ Server Disconnected • $serverName"
        }

        fun formatDisconnectionMessage(serverName: String, host: String): String {
            return "SSH connection to $serverName ($host) was lost or failed."
        }

        fun formatDisconnectionLogMessage(serverName: String): String {
            return "SSH connection lost: $serverName"
        }

        fun formatDisconnectionLogDetails(host: String, errorMessage: String): String {
            return "Host: $host • Error: $errorMessage"
        }
    }
}
