package space.woodpeckersnest.conkyremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import space.woodpeckersnest.conkyremote.service.MetricType
import space.woodpeckersnest.conkyremote.service.SystemMonitoringService
import space.woodpeckersnest.conkyremote.service.ThresholdAlertTracker

class SystemMonitoringServiceTest {

    @Test
    fun testFormatNotificationInfoNoProfile() {
        val (title, content, hasWarning) = SystemMonitoringService.formatNotificationInfo(
            profile = null,
            metrics = null,
            thresholdConfig = ThresholdConfig()
        )

        assertEquals("Conky Remote", title)
        assertEquals("No active server selected", content)
        assertFalse(hasWarning)
    }

    @Test
    fun testFormatNotificationInfoConnecting() {
        val profile = ServerProfile(id = "server-1", name = "Prod Server", host = "10.0.0.1")
        val (title, content, hasWarning) = SystemMonitoringService.formatNotificationInfo(
            profile = profile,
            metrics = null,
            thresholdConfig = ThresholdConfig()
        )

        assertEquals("Conky Remote • Prod Server", title)
        assertEquals("Connecting to server...", content)
        assertFalse(hasWarning)
    }

    @Test
    fun testFormatNotificationInfoNormalMetrics() {
        val profile = ServerProfile(id = "server-1", name = "Prod Server", host = "10.0.0.1")
        val metrics = SystemMetrics(
            cpuUsagePercent = 12.4f,
            ramTotalMb = 8192L,
            ramUsedMb = 3686L,
            diskTotalGb = 100.0,
            diskUsedGb = 30.0
        )
        val thresholdConfig = ThresholdConfig(
            cpuWarningPercent = 80.0f,
            ramWarningPercent = 85.0f,
            diskWarningPercent = 90.0f
        )

        val (title, content, hasWarning) = SystemMonitoringService.formatNotificationInfo(
            profile = profile,
            metrics = metrics,
            thresholdConfig = thresholdConfig
        )

        assertEquals("Conky Remote • Prod Server", title)
        assertEquals("CPU: 12% | RAM: 45% | Disk: 30%", content)
        assertFalse(hasWarning)
    }

    @Test
    fun testFormatNotificationInfoWithWarnings() {
        val profile = ServerProfile(id = "server-1", name = "Prod Server", host = "10.0.0.1")
        val metrics = SystemMetrics(
            cpuUsagePercent = 88.0f,
            ramTotalMb = 8192L,
            ramUsedMb = 7500L,
            diskTotalGb = 100.0,
            diskUsedGb = 95.0
        )
        val thresholdConfig = ThresholdConfig(
            cpuWarningPercent = 80.0f,
            ramWarningPercent = 85.0f,
            diskWarningPercent = 90.0f
        )

        val (title, content, hasWarning) = SystemMonitoringService.formatNotificationInfo(
            profile = profile,
            metrics = metrics,
            thresholdConfig = thresholdConfig
        )

        assertEquals("⚠️ Conky Remote • Prod Server", title)
        assertTrue(hasWarning)
        assertTrue(content.contains("CPU: 88%"))
        assertTrue(content.contains("RAM: 92%"))
        assertTrue(content.contains("Disk: 95%"))
        assertTrue(content.contains("[⚠️ High CPU, High RAM, High Disk]"))
    }

    @Test
    fun testFormatNotificationInfoMultiServer() {
        val p1 = ServerProfile(id = "pandora", name = "Pandora", host = "10.0.0.1", enabled = true)
        val p2 = ServerProfile(id = "zeus", name = "Zeus", host = "10.0.0.2", enabled = true)
        val p3 = ServerProfile(id = "hermes", name = "Hermes", host = "10.0.0.3", enabled = true)

        val m1 = SystemMetrics(cpuUsagePercent = 12.0f, ramTotalMb = 8192L, ramUsedMb = 3686L, diskTotalGb = 100.0, diskUsedGb = 30.0)
        val m2 = SystemMetrics(cpuUsagePercent = 25.0f, ramTotalMb = 16384L, ramUsedMb = 4000L, diskTotalGb = 200.0, diskUsedGb = 50.0)

        val profiles = listOf(p1, p2, p3)
        val metricsMap = mapOf("pandora" to m1, "zeus" to m2)

        val (title, content, hasWarning) = SystemMonitoringService.formatNotificationInfo(
            profiles = profiles,
            activeProfileId = "pandora",
            metricsMap = metricsMap
        )

        assertEquals("Conky Remote • 3 Enabled Server(s) Monitored", title)
        assertEquals("Pandora: CPU 12% RAM 45%", content)
        assertFalse(hasWarning)
    }

    @Test
    fun testFormatNotificationInfoFiltersDisabledProfiles() {
        val p1 = ServerProfile(id = "pandora", name = "Pandora", host = "10.0.0.1", enabled = true)
        val p2 = ServerProfile(id = "zeus", name = "Zeus", host = "10.0.0.2", enabled = false)
        val p3 = ServerProfile(id = "hermes", name = "Hermes", host = "10.0.0.3", enabled = true)

        val m1 = SystemMetrics(cpuUsagePercent = 12.0f, ramTotalMb = 8192L, ramUsedMb = 3686L, diskTotalGb = 100.0, diskUsedGb = 30.0)

        val profiles = listOf(p1, p2, p3)
        val metricsMap = mapOf("pandora" to m1)

        val (title, content, hasWarning) = SystemMonitoringService.formatNotificationInfo(
            profiles = profiles,
            activeProfileId = "pandora",
            metricsMap = metricsMap
        )

        assertEquals("Conky Remote • 2 Enabled Server(s) Monitored", title)
        assertEquals("Pandora: CPU 12% RAM 45%", content)
        assertFalse(hasWarning)
    }

    @Test
    fun testCpuAlertConsecutiveCyclesAndAntiSpam() {
        val tracker = ThresholdAlertTracker()
        val profile = ServerProfile(id = "server-1", name = "Prod Server", host = "10.0.0.1", pollingIntervalSeconds = 24)
        val thresholdConfig = ThresholdConfig(cpuWarningPercent = 80.0f)

        val highCpuMetrics = SystemMetrics(
            cpuUsagePercent = 86.0f,
            ramTotalMb = 8192L,
            ramUsedMb = 2000L,
            diskTotalGb = 100.0,
            diskUsedGb = 30.0
        )

        // Cycles 1 to 4: CPU >= 80%, count increments, no alert triggered yet (requiredTicks = 120/24 = 5)
        for (i in 1..4) {
            val alerts = tracker.evaluate(profile, highCpuMetrics, thresholdConfig)
            assertEquals(i, tracker.getCpuConsecutiveCount("server-1"))
            assertFalse(tracker.isCpuAlertActive("server-1"))
            assertTrue(alerts.isEmpty())
        }

        // Cycle 5: 5th consecutive high CPU tick -> CPU alert triggers
        val cycle5Alerts = tracker.evaluate(profile, highCpuMetrics, thresholdConfig)
        assertEquals(5, tracker.getCpuConsecutiveCount("server-1"))
        assertTrue(tracker.isCpuAlertActive("server-1"))
        assertEquals(1, cycle5Alerts.size)

        val cpuAlert = cycle5Alerts[0]
        assertEquals(MetricType.CPU, cpuAlert.type)
        assertEquals("⚠️ High CPU Warning • Prod Server", cpuAlert.title)
        assertEquals(
            "CPU usage has been above 80% for 5 consecutive checks (Currently 86%)",
            cpuAlert.message
        )

        // Cycle 6: Anti-spam check - remains high, but NO duplicate alert fired
        val cycle6Alerts = tracker.evaluate(profile, highCpuMetrics, thresholdConfig)
        assertEquals(6, tracker.getCpuConsecutiveCount("server-1"))
        assertTrue(tracker.isCpuAlertActive("server-1"))
        assertTrue(cycle6Alerts.isEmpty())

        // Cycle 7: CPU drops below threshold -> counter resets to 0, alert state resets
        val normalCpuMetrics = highCpuMetrics.copy(cpuUsagePercent = 50.0f)
        val cycle7Alerts = tracker.evaluate(profile, normalCpuMetrics, thresholdConfig)
        assertEquals(0, tracker.getCpuConsecutiveCount("server-1"))
        assertFalse(tracker.isCpuAlertActive("server-1"))
        assertTrue(cycle7Alerts.isEmpty())
    }

    @Test
    fun testCpuAlertResetsIfDroppedBefore5Cycles() {
        val tracker = ThresholdAlertTracker()
        val profile = ServerProfile(id = "server-1", name = "Prod Server", host = "10.0.0.1", pollingIntervalSeconds = 24)
        val thresholdConfig = ThresholdConfig(cpuWarningPercent = 80.0f)

        val highCpu = SystemMetrics(cpuUsagePercent = 85.0f, ramTotalMb = 8192L, diskTotalGb = 100.0)
        val normalCpu = SystemMetrics(cpuUsagePercent = 50.0f, ramTotalMb = 8192L, diskTotalGb = 100.0)

        // 3 high CPU ticks
        repeat(3) {
            tracker.evaluate(profile, highCpu, thresholdConfig)
        }
        assertEquals(3, tracker.getCpuConsecutiveCount("server-1"))

        // 1 normal CPU tick -> resets count
        tracker.evaluate(profile, normalCpu, thresholdConfig)
        assertEquals(0, tracker.getCpuConsecutiveCount("server-1"))

        // 4 more high CPU ticks
        for (i in 1..4) {
            val alerts = tracker.evaluate(profile, highCpu, thresholdConfig)
            assertEquals(i, tracker.getCpuConsecutiveCount("server-1"))
            assertTrue(alerts.isEmpty())
        }

        // 5th tick after reset -> fires alert
        val alerts = tracker.evaluate(profile, highCpu, thresholdConfig)
        assertEquals(5, tracker.getCpuConsecutiveCount("server-1"))
        assertEquals(1, alerts.size)
        assertEquals(MetricType.CPU, alerts[0].type)
    }

    @Test
    fun testRamAlertConsecutiveCyclesAndAntiSpam() {
        val tracker = ThresholdAlertTracker()
        val profile = ServerProfile(id = "server-1", name = "Prod Server", host = "10.0.0.1", pollingIntervalSeconds = 24)
        val thresholdConfig = ThresholdConfig(ramWarningPercent = 75.0f)

        val highRamMetrics = SystemMetrics(
            cpuUsagePercent = 10.0f,
            ramTotalMb = 8192L,
            ramUsedMb = 6390L, // 78% (6.24 GB -> 6.2 GB)
            diskTotalGb = 100.0,
            diskUsedGb = 30.0
        )

        // Ticks 1 to 4: RAM >= 75%, count increments, no alert triggered yet (requiredTicks = 5)
        for (i in 1..4) {
            val alerts = tracker.evaluate(profile, highRamMetrics, thresholdConfig)
            assertEquals(i, tracker.getRamConsecutiveCount("server-1"))
            assertFalse(tracker.isRamAlertActive("server-1"))
            assertTrue(alerts.isEmpty())
        }

        // Tick 5: 5th consecutive high RAM tick -> RAM alert triggers
        val tick5Alerts = tracker.evaluate(profile, highRamMetrics, thresholdConfig)
        assertEquals(5, tracker.getRamConsecutiveCount("server-1"))
        assertTrue(tracker.isRamAlertActive("server-1"))
        assertEquals(1, tick5Alerts.size)

        val ramAlert = tick5Alerts[0]
        assertEquals(MetricType.RAM, ramAlert.type)
        assertEquals("⚠️ High RAM Warning • Prod Server", ramAlert.title)
        assertEquals("RAM usage exceeded warning threshold: 78% (6.2/8.0 GB)", ramAlert.message)

        // Tick 6: Anti-spam check - remains high, no new notification
        val tick6Alerts = tracker.evaluate(profile, highRamMetrics, thresholdConfig)
        assertTrue(tracker.isRamAlertActive("server-1"))
        assertTrue(tick6Alerts.isEmpty())

        // Tick 7: Drop below threshold -> state resets
        val normalRamMetrics = highRamMetrics.copy(ramUsedMb = 4000L)
        val tick7Alerts = tracker.evaluate(profile, normalRamMetrics, thresholdConfig)
        assertEquals(0, tracker.getRamConsecutiveCount("server-1"))
        assertFalse(tracker.isRamAlertActive("server-1"))
        assertTrue(tick7Alerts.isEmpty())
    }

    @Test
    fun testDiskAlertConsecutiveCyclesAndAntiSpam() {
        val tracker = ThresholdAlertTracker()
        val profile = ServerProfile(id = "server-1", name = "Prod Server", host = "10.0.0.1", pollingIntervalSeconds = 24)
        val thresholdConfig = ThresholdConfig(diskWarningPercent = 75.0f)

        val highDiskMetrics = SystemMetrics(
            cpuUsagePercent = 10.0f,
            ramTotalMb = 8192L,
            ramUsedMb = 2000L,
            diskTotalGb = 100.0,
            diskUsedGb = 82.0 // 82%
        )

        // Ticks 1 to 4: Disk >= 75%, count increments, no alert triggered yet
        for (i in 1..4) {
            val alerts = tracker.evaluate(profile, highDiskMetrics, thresholdConfig)
            assertEquals(i, tracker.getDiskConsecutiveCount("server-1"))
            assertFalse(tracker.isDiskAlertActive("server-1"))
            assertTrue(alerts.isEmpty())
        }

        // Tick 5: 5th tick -> Disk alert triggers
        val tick5Alerts = tracker.evaluate(profile, highDiskMetrics, thresholdConfig)
        assertEquals(5, tracker.getDiskConsecutiveCount("server-1"))
        assertTrue(tracker.isDiskAlertActive("server-1"))
        assertEquals(1, tick5Alerts.size)

        val diskAlert = tick5Alerts[0]
        assertEquals(MetricType.DISK, diskAlert.type)
        assertEquals("⚠️ High Disk Warning • Prod Server", diskAlert.title)
        assertEquals("Disk usage exceeded warning threshold: 82% (82/100 GB)", diskAlert.message)

        // Tick 6: Anti-spam check
        val tick6Alerts = tracker.evaluate(profile, highDiskMetrics, thresholdConfig)
        assertTrue(tracker.isDiskAlertActive("server-1"))
        assertTrue(tick6Alerts.isEmpty())

        // Tick 7: Drop below threshold -> resets state
        val normalDiskMetrics = highDiskMetrics.copy(diskUsedGb = 50.0)
        val tick7Alerts = tracker.evaluate(profile, normalDiskMetrics, thresholdConfig)
        assertEquals(0, tracker.getDiskConsecutiveCount("server-1"))
        assertFalse(tracker.isDiskAlertActive("server-1"))
        assertTrue(tick7Alerts.isEmpty())
    }

    @Test
    fun testMultiProfileIndependentThresholdTracking() {
        val tracker = ThresholdAlertTracker()
        val profileA = ServerProfile(id = "server-A", name = "Pandora", host = "10.0.0.1", pollingIntervalSeconds = 24)
        val profileB = ServerProfile(id = "server-B", name = "Zeus", host = "10.0.0.2", pollingIntervalSeconds = 24)

        val thresholdConfig = ThresholdConfig(cpuWarningPercent = 80.0f)
        val highCpu = SystemMetrics(cpuUsagePercent = 85.0f, ramTotalMb = 8192L, diskTotalGb = 100.0)

        // 5 ticks on Server A -> triggers CPU alert for Pandora
        repeat(5) {
            tracker.evaluate(profileA, highCpu, thresholdConfig)
        }
        assertEquals(5, tracker.getCpuConsecutiveCount("server-A"))
        assertTrue(tracker.isCpuAlertActive("server-A"))

        // 2 ticks on Server B -> count is 2, no alert for Zeus
        repeat(2) {
            tracker.evaluate(profileB, highCpu, thresholdConfig)
        }
        assertEquals(2, tracker.getCpuConsecutiveCount("server-B"))
        assertFalse(tracker.isCpuAlertActive("server-B"))

        // Server A remains on tick 5
        assertEquals(5, tracker.getCpuConsecutiveCount("server-A"))
    }

    @Test
    fun testFormattingHelpers() {
        val title = ThresholdAlertTracker.formatAlertTitle("CPU", "Test Server")
        assertEquals("⚠️ High CPU Warning • Test Server", title)

        val cpuMsg = ThresholdAlertTracker.formatCpuAlertText(80.0f, 86.4f)
        assertEquals("CPU usage has been above 80% for 5 consecutive checks (Currently 86%)", cpuMsg)

        val ramMsg = ThresholdAlertTracker.formatRamAlertText(78.0f, 6390L, 8192L)
        assertEquals("RAM usage exceeded warning threshold: 78% (6.2/8.0 GB)", ramMsg)

        val diskMsg = ThresholdAlertTracker.formatDiskAlertText(82.0f, 82.0, 100.0)
        assertEquals("Disk usage exceeded warning threshold: 82% (82/100 GB)", diskMsg)
    }

    @Test
    fun testDisconnectionInitialFailureAndDrop() {
        val tracker = ThresholdAlertTracker()
        val profile = ServerProfile(id = "server-1", name = "Prod Server", host = "10.0.0.1")
        val thresholdConfig = ThresholdConfig()

        val connectingMetrics = SystemMetrics(connectionState = space.woodpeckersnest.conkyremote.data.model.ConnectionState.CONNECTING)
        val errorMetrics = SystemMetrics(connectionState = space.woodpeckersnest.conkyremote.data.model.ConnectionState.ERROR, errorMessage = "Connection timed out")
        val connectedMetrics = SystemMetrics(connectionState = space.woodpeckersnest.conkyremote.data.model.ConnectionState.CONNECTED, errorMessage = null)

        // 1. Initial connecting -> no alert
        val alertsConnecting = tracker.evaluate(profile, connectingMetrics, thresholdConfig)
        assertTrue(alertsConnecting.isEmpty())
        assertFalse(tracker.isDisconnectedAlertActive("server-1"))

        // 2. Initial connection failure -> triggers disconnection alert
        val alertsInitialError = tracker.evaluate(profile, errorMetrics, thresholdConfig)
        assertEquals(1, alertsInitialError.size)
        assertTrue(tracker.isDisconnectedAlertActive("server-1"))
        val alert = alertsInitialError[0]
        assertEquals(MetricType.DISCONNECTION, alert.type)
        assertEquals("⚠️ Server Disconnected • Prod Server", alert.title)
        assertEquals("SSH connection to Prod Server (10.0.0.1) was lost or failed.", alert.message)
        assertEquals("SSH connection lost: Prod Server", alert.logMessage)
        assertEquals("Host: 10.0.0.1 • Error: Connection timed out", alert.logDetails)

        // 3. Anti-spam check: remains error -> no duplicate alert
        val alertsAntiSpam = tracker.evaluate(profile, errorMetrics, thresholdConfig)
        assertTrue(alertsAntiSpam.isEmpty())
        assertTrue(tracker.isDisconnectedAlertActive("server-1"))

        // 4. Server successfully reconnects -> resets state
        val alertsReconnect = tracker.evaluate(profile, connectedMetrics, thresholdConfig)
        assertTrue(alertsReconnect.isEmpty())
        assertFalse(tracker.isDisconnectedAlertActive("server-1"))

        // 5. Subsequent connection drop -> triggers new disconnection alert
        val alertsDrop = tracker.evaluate(profile, errorMetrics, thresholdConfig)
        assertEquals(1, alertsDrop.size)
        assertTrue(tracker.isDisconnectedAlertActive("server-1"))
    }

    @Test
    fun testDisconnectionFormattingHelpers() {
        val title = ThresholdAlertTracker.formatDisconnectionTitle("Prod Server")
        assertEquals("⚠️ Server Disconnected • Prod Server", title)

        val msg = ThresholdAlertTracker.formatDisconnectionMessage("Prod Server", "10.0.0.1")
        assertEquals("SSH connection to Prod Server (10.0.0.1) was lost or failed.", msg)

        val logMsg = ThresholdAlertTracker.formatDisconnectionLogMessage("Prod Server")
        assertEquals("SSH connection lost: Prod Server", logMsg)

        val logDetails = ThresholdAlertTracker.formatDisconnectionLogDetails("10.0.0.1", "Connection refused")
        assertEquals("Host: 10.0.0.1 • Error: Connection refused", logDetails)
    }
}
