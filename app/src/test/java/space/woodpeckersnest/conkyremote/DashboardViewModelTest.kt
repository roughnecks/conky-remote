package space.woodpeckersnest.conkyremote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import space.woodpeckersnest.conkyremote.data.model.ConnectionState
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import space.woodpeckersnest.conkyremote.data.repository.ServerRepository
import space.woodpeckersnest.conkyremote.data.repository.ServerRepositoryImpl
import space.woodpeckersnest.conkyremote.ui.viewmodel.DashboardViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repository: ServerRepository
    private lateinit var viewModel: DashboardViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = ServerRepositoryImpl(context = null)
        viewModel = DashboardViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialProfilesAndActiveProfile() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.activeProfile.collect {} }

        val profilesList = viewModel.profiles.value
        assertEquals(1, profilesList.size)

        val activeProfile = viewModel.activeProfile.value
        assertNotNull(activeProfile)
        assertEquals("demo-linux-1", activeProfile?.id)
    }

    @Test
    fun testSelectProfileUpdatesActiveProfile() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.activeProfile.collect {} }

        // Only one demo profile exists by default, so add a second one to switch to
        repository.addProfile(
            ServerProfile(
                id = "test-server-2",
                name = "Second Test Server",
                host = "192.0.2.10"
            )
        )
        viewModel.selectProfile("test-server-2")

        val activeProfile = viewModel.activeProfile.value
        assertEquals("test-server-2", activeProfile?.id)
        assertEquals("Second Test Server", activeProfile?.name)
    }

    @Test
    fun testUpdateThresholds() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.activeProfile.collect {} }
        backgroundScope.launch { viewModel.thresholdConfig.collect {} }

        val newThresholds = ThresholdConfig(cpuWarningPercent = 90f, ramWarningPercent = 92f, diskWarningPercent = 95f)
        viewModel.updateThresholds(newThresholds)

        val updated = viewModel.thresholdConfig.first { it.cpuWarningPercent == 90f }
        assertEquals(90f, updated.cpuWarningPercent, 0.01f)
    }

    @Test
    fun testDemoProfileEmitsConnectedMetrics() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.activeProfile.collect {} }

        val metrics = viewModel.systemMetrics.first { it != null && it.connectionState == ConnectionState.CONNECTED }
        val nonNullMetrics = requireNotNull(metrics)
        assertTrue("Demo profile metrics should be connected", nonNullMetrics.isConnected)
        assertNull("Demo profile metrics error message should be null", nonNullMetrics.errorMessage)
        assertTrue("CPU usage should be positive for demo host", nonNullMetrics.cpuUsagePercent > 0f)
    }

    @Test
    fun testOfflineProfileEmitsDisconnectedErrorMetrics() = runTest(testDispatcher) {
        val offlineProfile = ServerProfile(
            id = "offline-server-1",
            name = "Offline Server",
            host = "192.0.2.1",
            port = 22
        )
        repository.addProfile(offlineProfile)

        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.activeProfile.collect {} }

        viewModel.selectProfile("offline-server-1")

        val metrics = viewModel.systemMetrics.first { it != null && it.connectionState != ConnectionState.CONNECTING }
        val nonNullMetrics = requireNotNull(metrics)
        assertFalse("Offline server should have isConnected = false", nonNullMetrics.isConnected)
        assertNotNull("Offline server should have errorMessage", nonNullMetrics.errorMessage)
        assertTrue(
            "Error message should indicate inability to connect",
            nonNullMetrics.errorMessage?.startsWith("Impossibile connettersi a 192.0.2.1:") == true
        )
        assertEquals("CPU percentage should be zero when offline", 0f, nonNullMetrics.cpuUsagePercent, 0.01f)
        assertEquals("RAM total should be zero when offline", 0L, nonNullMetrics.ramTotalMb)
    }

    @Test
    fun testRetryConnectionAction() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.activeProfile.collect {} }

        viewModel.retryConnection()

        val metrics = viewModel.systemMetrics.first { it != null }
        assertNotNull(metrics)
    }

    @Test
    fun testPerProfileThresholdsInDashboardViewModel() = runTest(testDispatcher) {
        val server2 = ServerProfile(
            id = "server-2",
            name = "Server 2",
            host = "demo",
            thresholdConfig = ThresholdConfig(cpuWarningPercent = 60f)
        )
        repository.addProfile(server2)

        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.activeProfile.collect {} }
        backgroundScope.launch { viewModel.thresholdConfig.collect {} }

        // Switch to server 2
        viewModel.selectProfile("server-2")
        val config1 = viewModel.thresholdConfig.first { it.cpuWarningPercent == 60f }
        assertEquals(60f, config1.cpuWarningPercent, 0.01f)

        // Update threshold for active profile (server-2)
        val updatedConfig = ThresholdConfig(cpuWarningPercent = 88f)
        viewModel.updateThresholds(updatedConfig)
        val config2 = viewModel.thresholdConfig.first { it.cpuWarningPercent == 88f }
        assertEquals(88f, config2.cpuWarningPercent, 0.01f)
    }

    @Test
    fun testDisabledProfileEmitsNullMetrics() = runTest(testDispatcher) {
        val disabledProfile = ServerProfile(
            id = "disabled-server-1",
            name = "Disabled Server",
            host = "demo",
            enabled = false
        )
        repository.addProfile(disabledProfile)

        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.activeProfile.collect {} }
        backgroundScope.launch { viewModel.systemMetrics.collect {} }

        // Select enabled demo profile first to populate metrics
        viewModel.selectProfile("demo-linux-1")
        val metricsBefore = viewModel.systemMetrics.first { it != null }
        assertNotNull("Enabled profile should have metrics", metricsBefore)

        // Now select disabled profile
        viewModel.selectProfile("disabled-server-1")

        // systemMetrics should become null for disabled profile (no stale metrics)
        val metricsAfter = viewModel.systemMetrics.first { it == null }
        assertNull("Disabled profile should emit null metrics (no stale metrics)", metricsAfter)
        assertEquals("disabled-server-1", viewModel.activeProfile.value?.id)
        assertFalse(viewModel.activeProfile.value?.enabled == true)
    }
}

