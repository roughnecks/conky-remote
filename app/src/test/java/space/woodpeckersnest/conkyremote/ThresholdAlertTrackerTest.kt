package space.woodpeckersnest.conkyremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import space.woodpeckersnest.conkyremote.service.MetricType
import space.woodpeckersnest.conkyremote.service.ThresholdAlertTracker

class ThresholdAlertTrackerTest {

    @Test
    fun testRequiredTicksCalculationBasedOnPollingInterval() {
        val tracker = ThresholdAlertTracker()
        val thresholdConfig = ThresholdConfig(cpuWarningPercent = 80.0f, ramWarningPercent = 80.0f, diskWarningPercent = 80.0f)
        val highMetrics = SystemMetrics(cpuUsagePercent = 85.0f, ramTotalMb = 8192L, ramUsedMb = 7000L, diskTotalGb = 100.0, diskUsedGb = 90.0)

        // 1. Polling interval = 30s -> requiredTicks = 120/30 = 4 ticks
        val profile30s = ServerProfile(id = "p-30s", name = "Server 30s", host = "10.0.0.1", pollingIntervalSeconds = 30)
        repeat(3) {
            val alerts = tracker.evaluate(profile30s, highMetrics, thresholdConfig)
            assertTrue(alerts.isEmpty())
        }
        assertEquals(3, tracker.getCpuConsecutiveCount("p-30s"))
        assertEquals(3, tracker.getRamConsecutiveCount("p-30s"))
        assertEquals(3, tracker.getDiskConsecutiveCount("p-30s"))

        // 4th tick triggers all 3 alerts
        val alerts4th = tracker.evaluate(profile30s, highMetrics, thresholdConfig)
        assertEquals(3, alerts4th.size)
        assertTrue(tracker.isCpuAlertActive("p-30s"))
        assertTrue(tracker.isRamAlertActive("p-30s"))
        assertTrue(tracker.isDiskAlertActive("p-30s"))

        // 2. Polling interval = 120s -> requiredTicks = 120/120 = 1 tick
        val tracker120s = ThresholdAlertTracker()
        val profile120s = ServerProfile(id = "p-120s", name = "Server 120s", host = "10.0.0.2", pollingIntervalSeconds = 120)
        val alerts120s = tracker120s.evaluate(profile120s, highMetrics, thresholdConfig)
        assertEquals(3, alerts120s.size)

        // 3. Polling interval = 300s -> max(1, 120/300) = 1 tick
        val tracker300s = ThresholdAlertTracker()
        val profile300s = ServerProfile(id = "p-300s", name = "Server 300s", host = "10.0.0.3", pollingIntervalSeconds = 300)
        val alerts300s = tracker300s.evaluate(profile300s, highMetrics, thresholdConfig)
        assertEquals(3, alerts300s.size)
    }

    @Test
    fun testDefaultPollingIntervalRequires60Ticks() {
        val tracker = ThresholdAlertTracker()
        val profile = ServerProfile(id = "default-server", name = "Default Server", host = "10.0.0.1", pollingIntervalSeconds = 2)
        val thresholdConfig = ThresholdConfig(cpuWarningPercent = 80.0f)
        val highCpu = SystemMetrics(cpuUsagePercent = 90.0f, ramTotalMb = 8192L, diskTotalGb = 100.0)

        // 59 ticks: no alert
        repeat(59) {
            val alerts = tracker.evaluate(profile, highCpu, thresholdConfig)
            assertTrue(alerts.isEmpty())
        }
        assertEquals(59, tracker.getCpuConsecutiveCount("default-server"))
        assertFalse(tracker.isCpuAlertActive("default-server"))

        // 60th tick: triggers alert
        val alerts60th = tracker.evaluate(profile, highCpu, thresholdConfig)
        assertEquals(1, alerts60th.size)
        assertEquals(MetricType.CPU, alerts60th[0].type)
        assertEquals(60, tracker.getCpuConsecutiveCount("default-server"))
        assertTrue(tracker.isCpuAlertActive("default-server"))
    }

    @Test
    fun testResetClearsTrackerState() {
        val tracker = ThresholdAlertTracker()
        val profile = ServerProfile(id = "reset-server", name = "Reset Server", host = "10.0.0.1", pollingIntervalSeconds = 120)
        val thresholdConfig = ThresholdConfig(cpuWarningPercent = 80.0f, ramWarningPercent = 80.0f, diskWarningPercent = 80.0f)
        val highMetrics = SystemMetrics(cpuUsagePercent = 90.0f, ramTotalMb = 8192L, ramUsedMb = 7500L, diskTotalGb = 100.0, diskUsedGb = 90.0)

        tracker.evaluate(profile, highMetrics, thresholdConfig)
        assertTrue(tracker.isCpuAlertActive("reset-server"))
        assertTrue(tracker.isRamAlertActive("reset-server"))
        assertTrue(tracker.isDiskAlertActive("reset-server"))

        tracker.reset("reset-server")
        assertEquals(0, tracker.getCpuConsecutiveCount("reset-server"))
        assertEquals(0, tracker.getRamConsecutiveCount("reset-server"))
        assertEquals(0, tracker.getDiskConsecutiveCount("reset-server"))
        assertFalse(tracker.isCpuAlertActive("reset-server"))
        assertFalse(tracker.isRamAlertActive("reset-server"))
        assertFalse(tracker.isDiskAlertActive("reset-server"))
    }
}
