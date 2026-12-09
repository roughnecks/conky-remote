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
import space.woodpeckersnest.conkyremote.data.model.LogCategory
import space.woodpeckersnest.conkyremote.data.model.LogLevel
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepository
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepositoryImpl
import space.woodpeckersnest.conkyremote.data.repository.ServerRepository
import space.woodpeckersnest.conkyremote.data.repository.ServerRepositoryImpl
import space.woodpeckersnest.conkyremote.ui.viewmodel.CpuGraphViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class CpuGraphViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repository: ServerRepository
    private lateinit var logRepository: AppLogRepository
    private lateinit var viewModel: CpuGraphViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = ServerRepositoryImpl(context = null)
        logRepository = AppLogRepositoryImpl.getInstanceForTest(testDispatcher)
        viewModel = CpuGraphViewModel(repository, logRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialState() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.selectedProfile.collect {} }
        backgroundScope.launch { viewModel.isRecording.collect {} }
        backgroundScope.launch { viewModel.dataPoints.collect {} }
        backgroundScope.launch { viewModel.averageCpuPercent.collect {} }

        assertFalse(viewModel.isRecording.value)
        assertNull(viewModel.recordingProfile.value)
        assertNull(viewModel.recordingStartTime.value)
        assertTrue(viewModel.dataPoints.value.isEmpty())
        assertEquals(0.0, viewModel.averageCpuPercent.value, 0.001)
        assertEquals(0.0, viewModel.maxCpuPercent.value, 0.001)

        val profileList = viewModel.profiles.value
        assertEquals(1, profileList.size)
        assertEquals(profileList.first(), viewModel.selectedProfile.value)
    }

    @Test
    fun testStartRecordingAccumulatesDataPointsAndCalculatesAverage() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.selectedProfile.collect {} }
        backgroundScope.launch { viewModel.isRecording.collect {} }
        backgroundScope.launch { viewModel.recordingProfile.collect {} }
        backgroundScope.launch { viewModel.recordingStartTime.collect {} }
        backgroundScope.launch { viewModel.dataPoints.collect {} }
        backgroundScope.launch { viewModel.averageCpuPercent.collect {} }
        backgroundScope.launch { viewModel.maxCpuPercent.collect {} }

        val targetProfile = viewModel.profiles.value.first()
        viewModel.startRecording(targetProfile)

        assertTrue(viewModel.isRecording.value)
        assertEquals(targetProfile, viewModel.recordingProfile.value)
        assertNotNull(viewModel.recordingStartTime.value)

        // Wait until at least one data point is recorded from the demo metrics stream
        val recordedPoints = viewModel.dataPoints.first { it.isNotEmpty() }
        assertTrue("Data points should be recorded while recording is active", recordedPoints.isNotEmpty())

        val currentPoints = viewModel.dataPoints.value
        val expectedAvg = currentPoints.map { it.cpuPercent }.average()
        val expectedMax = currentPoints.maxOf { it.cpuPercent }

        assertEquals(expectedAvg, viewModel.averageCpuPercent.value, 0.01)
        assertEquals(expectedMax, viewModel.maxCpuPercent.value, 0.01)
    }

    @Test
    fun testStopRecordingResetsStateAndDataPoints() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.selectedProfile.collect {} }
        backgroundScope.launch { viewModel.isRecording.collect {} }
        backgroundScope.launch { viewModel.recordingProfile.collect {} }
        backgroundScope.launch { viewModel.recordingStartTime.collect {} }
        backgroundScope.launch { viewModel.dataPoints.collect {} }

        val targetProfile = viewModel.profiles.value.first()
        viewModel.startRecording(targetProfile)

        // Wait until data point is recorded
        viewModel.dataPoints.first { it.isNotEmpty() }

        viewModel.stopRecording()

        assertFalse(viewModel.isRecording.value)
        assertNull(viewModel.recordingProfile.value)
        assertNull(viewModel.recordingStartTime.value)
        assertTrue(viewModel.dataPoints.value.isEmpty())
        assertEquals(0.0, viewModel.averageCpuPercent.value, 0.001)
        assertEquals(0.0, viewModel.maxCpuPercent.value, 0.001)
    }

    @Test
    fun testClearChartClearsDataPoints() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.selectedProfile.collect {} }
        backgroundScope.launch { viewModel.isRecording.collect {} }
        backgroundScope.launch { viewModel.dataPoints.collect {} }

        val targetProfile = viewModel.profiles.value.first()
        viewModel.startRecording(targetProfile)

        viewModel.dataPoints.first { it.isNotEmpty() }

        viewModel.clearChart()

        assertTrue(viewModel.dataPoints.value.isEmpty())
        // Recording remains active even after chart is cleared
        assertTrue(viewModel.isRecording.value)
    }

    @Test
    fun testSelectProfileForRecording() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.selectedProfile.collect {} }

        val secondProfile = ServerProfile(
            id = "server-profile-2",
            name = "Pandora Server",
            host = "demo"
        )
        repository.addProfile(secondProfile)

        viewModel.selectProfileForRecording(secondProfile)
        assertEquals(secondProfile, viewModel.selectedProfile.value)
    }

    @Test
    fun testStartRecordingLogsEventToAppLogRepository() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.selectedProfile.collect {} }

        val targetProfile = viewModel.profiles.value.first()
        viewModel.startRecording(targetProfile)

        val logs = logRepository.getLogs().first()
        assertEquals(1, logs.size)
        val logEntry = logs[0]
        assertEquals(LogLevel.INFO, logEntry.level)
        assertEquals(LogCategory.SYSTEM, logEntry.category)
        assertEquals("CPU Graph recording started: '${targetProfile.name}'", logEntry.message)
        assertEquals("Profile ID: ${targetProfile.id}", logEntry.details)
    }

    @Test
    fun testStopRecordingLogsEventToAppLogRepository() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }
        backgroundScope.launch { viewModel.selectedProfile.collect {} }
        backgroundScope.launch { viewModel.dataPoints.collect {} }

        val targetProfile = viewModel.profiles.value.first()
        viewModel.startRecording(targetProfile)

        viewModel.dataPoints.first { it.isNotEmpty() }

        viewModel.stopRecording()

        val logs = logRepository.getLogs().first()
        assertEquals(2, logs.size)

        val stopLog = logs[0]
        assertEquals(LogLevel.INFO, stopLog.level)
        assertEquals(LogCategory.SYSTEM, stopLog.category)
        assertEquals("CPU Graph recording stopped: '${targetProfile.name}'", stopLog.message)
        val details = stopLog.details
        assertNotNull(details)
        if (details != null) {
            assertTrue(details.startsWith("Duration:"))
            assertTrue(details.contains("Recorded "))
            assertTrue(details.contains("Avg CPU:"))
            assertTrue(details.contains("Max CPU:"))
        }
    }
}
