package space.woodpeckersnest.conkyremote

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import space.woodpeckersnest.conkyremote.data.model.AppLogEntry
import space.woodpeckersnest.conkyremote.data.model.LogCategory
import space.woodpeckersnest.conkyremote.data.model.LogLevel
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepository
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepositoryImpl

class AppLogRepositoryTest {

    private lateinit var repository: AppLogRepository

    @Before
    fun setUp() {
        repository = AppLogRepositoryImpl.getInstanceForTest()
    }

    @Test
    fun testAppLogEntryDataModel() {
        val entry = AppLogEntry(
            id = "log-100",
            timestamp = "2025-02-17 10:00:00",
            level = LogLevel.ERROR,
            category = LogCategory.SSH,
            message = "SSH authentication failed",
            details = "Invalid key format"
        )

        assertEquals("log-100", entry.id)
        assertEquals("2025-02-17 10:00:00", entry.timestamp)
        assertEquals(LogLevel.ERROR, entry.level)
        assertEquals(LogCategory.SSH, entry.category)
        assertEquals("SSH authentication failed", entry.message)
        assertEquals("Invalid key format", entry.details)
    }

    @Test
    fun testAddAndRetrieveLogs() = runTest {
        repository.log(
            level = LogLevel.INFO,
            category = LogCategory.PROFILE,
            message = "Profile created: Server Alpha",
            details = "ID: alpha-1"
        )

        val logs = repository.getLogs().first()
        assertEquals(1, logs.size)

        val entry = logs[0]
        assertEquals(LogLevel.INFO, entry.level)
        assertEquals(LogCategory.PROFILE, entry.category)
        assertEquals("Profile created: Server Alpha", entry.message)
        assertEquals("ID: alpha-1", entry.details)
        assertNotNull(entry.timestamp)
    }

    @Test
    fun testMaxLogLimitOf300() = runTest {
        // Add 350 log entries
        for (i in 1..350) {
            repository.log(
                level = LogLevel.INFO,
                category = LogCategory.SYSTEM,
                message = "System event #$i"
            )
        }

        val logs = repository.getLogs().first()
        // Should cap at 300 entries
        assertEquals(300, logs.size)

        // Newest entry (#350) should be at index 0
        assertEquals("System event #350", logs[0].message)

        // Oldest retained entry should be #51
        assertEquals("System event #51", logs[299].message)
    }

    @Test
    fun testClearLogs() = runTest {
        repository.log(LogLevel.WARNING, LogCategory.ALERT, "CPU threshold warning")
        repository.log(LogLevel.SUCCESS, LogCategory.SSH, "SSH Session established")

        var logs = repository.getLogs().first()
        assertEquals(2, logs.size)

        repository.clearLogs()

        logs = repository.getLogs().first()
        assertTrue("Logs should be empty after clearLogs()", logs.isEmpty())
    }

    @Test
    fun testLogAsyncMethod() = runTest {
        repository.logAsync(
            level = LogLevel.SUCCESS,
            category = LogCategory.SSH,
            message = "Async SSH Connected",
            details = "demo-server"
        )

        // Give async scope time to complete on test dispatcher
        val logs = repository.getLogs().first()
        assertTrue("Log entry should be recorded", logs.isNotEmpty())
        assertEquals("Async SSH Connected", logs[0].message)
    }
}
