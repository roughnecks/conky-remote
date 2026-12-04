package space.woodpeckersnest.conkyremote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import space.woodpeckersnest.conkyremote.data.model.LogCategory
import space.woodpeckersnest.conkyremote.data.model.LogLevel
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepository
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepositoryImpl
import space.woodpeckersnest.conkyremote.ui.viewmodel.LogFilter
import space.woodpeckersnest.conkyremote.ui.viewmodel.LogsViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class LogsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var logRepository: AppLogRepository
    private lateinit var viewModel: LogsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        logRepository = AppLogRepositoryImpl.getInstanceForTest()
        viewModel = LogsViewModel(logRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialState() = runTest {
        backgroundScope.launch { viewModel.filteredLogs.collect {} }
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(LogFilter.ALL, viewModel.selectedFilter.value)
        assertEquals("", viewModel.searchQuery.value)
        assertTrue(viewModel.rawLogs.value.isEmpty())
        assertTrue(viewModel.filteredLogs.value.isEmpty())
    }

    @Test
    fun testChipFiltering() = runTest {
        backgroundScope.launch { viewModel.filteredLogs.collect {} }

        logRepository.log(LogLevel.SUCCESS, LogCategory.SSH, "SSH Session connected", "demo-server")
        logRepository.log(LogLevel.WARNING, LogCategory.ALERT, "High RAM usage detected", "RAM 88%")
        logRepository.log(LogLevel.INFO, LogCategory.PROFILE, "Profile created: Pi Server", "ID: pi-1")
        logRepository.log(LogLevel.ERROR, LogCategory.SYSTEM, "Disk read error", "Device /dev/sda1")
        testDispatcher.scheduler.advanceUntilIdle()

        // 1. ALL Filter
        viewModel.setFilter(LogFilter.ALL)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(4, viewModel.filteredLogs.value.size)

        // 2. SSH Filter
        viewModel.setFilter(LogFilter.SSH)
        testDispatcher.scheduler.advanceUntilIdle()
        val sshLogs = viewModel.filteredLogs.value
        assertEquals(1, sshLogs.size)
        assertEquals(LogCategory.SSH, sshLogs[0].category)

        // 3. ALERT Filter
        viewModel.setFilter(LogFilter.ALERT)
        testDispatcher.scheduler.advanceUntilIdle()
        val alertLogs = viewModel.filteredLogs.value
        assertEquals(1, alertLogs.size)
        assertEquals(LogCategory.ALERT, alertLogs[0].category)

        // 4. PROFILE Filter
        viewModel.setFilter(LogFilter.PROFILE)
        testDispatcher.scheduler.advanceUntilIdle()
        val profileLogs = viewModel.filteredLogs.value
        assertEquals(1, profileLogs.size)
        assertEquals(LogCategory.PROFILE, profileLogs[0].category)

        // 5. ERROR Filter
        viewModel.setFilter(LogFilter.ERROR)
        testDispatcher.scheduler.advanceUntilIdle()
        val errorLogs = viewModel.filteredLogs.value
        assertEquals(1, errorLogs.size)
        assertEquals(LogLevel.ERROR, errorLogs[0].level)
    }

    @Test
    fun testSearchQueryFiltering() = runTest {
        backgroundScope.launch { viewModel.filteredLogs.collect {} }

        logRepository.log(LogLevel.INFO, LogCategory.SSH, "SSH connection established to production-1", "user admin")
        logRepository.log(LogLevel.ERROR, LogCategory.SSH, "SSH auth failed for staging-1", "bad key")
        logRepository.log(LogLevel.INFO, LogCategory.PROFILE, "Profile added: Backup Server", "host 10.0.0.5")
        testDispatcher.scheduler.advanceUntilIdle()

        // Search for "staging"
        viewModel.setSearchQuery("staging")
        testDispatcher.scheduler.advanceUntilIdle()
        val results = viewModel.filteredLogs.value
        assertEquals(1, results.size)
        assertTrue(results[0].message.contains("staging-1"))

        // Search for "SSH"
        viewModel.setSearchQuery("SSH")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, viewModel.filteredLogs.value.size)
    }

    @Test
    fun testCombineFilterAndSearchQuery() = runTest {
        backgroundScope.launch { viewModel.filteredLogs.collect {} }

        logRepository.log(LogLevel.INFO, LogCategory.SSH, "Connected to server A")
        logRepository.log(LogLevel.ERROR, LogCategory.SSH, "Auth failed on server B")
        logRepository.log(LogLevel.ERROR, LogCategory.SYSTEM, "System crash on server B")
        testDispatcher.scheduler.advanceUntilIdle()

        // Filter ERROR + Search "server B"
        viewModel.setFilter(LogFilter.ERROR)
        viewModel.setSearchQuery("server B")
        testDispatcher.scheduler.advanceUntilIdle()

        val results = viewModel.filteredLogs.value
        assertEquals(2, results.size)
    }

    @Test
    fun testClearLogsAction() = runTest {
        backgroundScope.launch { viewModel.filteredLogs.collect {} }

        logRepository.log(LogLevel.INFO, LogCategory.SSH, "Log entry 1")
        logRepository.log(LogLevel.INFO, LogCategory.ALERT, "Log entry 2")
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(2, viewModel.filteredLogs.value.size)

        viewModel.clearLogs()
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.filteredLogs.value.isEmpty())
    }

    @Test
    fun testGetFormattedLogsText() = runTest {
        backgroundScope.launch { viewModel.filteredLogs.collect {} }

        logRepository.log(LogLevel.SUCCESS, LogCategory.SSH, "SSH Connected", "user@host")
        testDispatcher.scheduler.advanceUntilIdle()

        val formatted = viewModel.getFormattedLogsText()
        assertTrue(formatted.contains("[SUCCESS]"))
        assertTrue(formatted.contains("[SSH]"))
        assertTrue(formatted.contains("SSH Connected"))
        assertTrue(formatted.contains("user@host"))
    }
}
