package space.woodpeckersnest.conkyremote.service

import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import java.util.Locale
import kotlin.math.roundToInt

enum class MetricType {
    CPU,
    RAM,
    DISK
}

data class AlertTrigger(
    val type: MetricType,
    val title: String,
    val message: String
)

class ThresholdAlertTracker {
    var cpuConsecutiveCount: Int = 0
        private set
    var isCpuAlertActive: Boolean = false
        private set
    var isRamAlertActive: Boolean = false
        private set
    var isDiskAlertActive: Boolean = false
        private set

    private var lastProfileId: String? = null

    fun reset() {
        cpuConsecutiveCount = 0
        isCpuAlertActive = false
        isRamAlertActive = false
        isDiskAlertActive = false
        lastProfileId = null
    }

    fun evaluate(
        profile: ServerProfile?,
        metrics: SystemMetrics?,
        thresholdConfig: ThresholdConfig
    ): List<AlertTrigger> {
        if (profile == null || metrics == null) {
            reset()
            return emptyList()
        }

        if (profile.id != lastProfileId) {
            reset()
            lastProfileId = profile.id
        }

        val alerts = mutableListOf<AlertTrigger>()
        val serverName = profile.name

        // CPU Alert logic: triggers after 5 consecutive cycles
        if (metrics.cpuUsagePercent >= thresholdConfig.cpuWarningPercent) {
            cpuConsecutiveCount++
            if (cpuConsecutiveCount >= 5 && !isCpuAlertActive) {
                isCpuAlertActive = true
                alerts.add(
                    AlertTrigger(
                        type = MetricType.CPU,
                        title = formatAlertTitle("CPU", serverName),
                        message = formatCpuAlertText(
                            thresholdConfig.cpuWarningPercent,
                            metrics.cpuUsagePercent
                        )
                    )
                )
            }
        } else {
            cpuConsecutiveCount = 0
            isCpuAlertActive = false
        }

        // RAM Alert logic: triggers immediately
        if (metrics.ramUsagePercent >= thresholdConfig.ramWarningPercent) {
            if (!isRamAlertActive) {
                isRamAlertActive = true
                alerts.add(
                    AlertTrigger(
                        type = MetricType.RAM,
                        title = formatAlertTitle("RAM", serverName),
                        message = formatRamAlertText(
                            metrics.ramUsagePercent,
                            metrics.ramUsedMb,
                            metrics.ramTotalMb
                        )
                    )
                )
            }
        } else {
            isRamAlertActive = false
        }

        // Disk Alert logic: triggers immediately
        if (metrics.diskUsagePercent >= thresholdConfig.diskWarningPercent) {
            if (!isDiskAlertActive) {
                isDiskAlertActive = true
                alerts.add(
                    AlertTrigger(
                        type = MetricType.DISK,
                        title = formatAlertTitle("Disk", serverName),
                        message = formatDiskAlertText(
                            metrics.diskUsagePercent,
                            metrics.diskUsedGb,
                            metrics.diskTotalGb
                        )
                    )
                )
            }
        } else {
            isDiskAlertActive = false
        }

        return alerts
    }

    companion object {
        fun formatAlertTitle(metricName: String, serverName: String): String {
            return "⚠️ $metricName Warning • $serverName"
        }

        fun formatCpuAlertText(warningThreshold: Float, currentUsage: Float): String {
            return "CPU usage has been above ${warningThreshold.roundToInt()}% for 5 consecutive checks (Currently ${currentUsage.roundToInt()}%)"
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
    }
}
