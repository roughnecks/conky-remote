package space.woodpeckersnest.conkyremote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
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
import space.woodpeckersnest.conkyremote.data.model.AuthType
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import space.woodpeckersnest.conkyremote.data.repository.ServerRepository
import space.woodpeckersnest.conkyremote.data.repository.ServerRepositoryImpl

@OptIn(ExperimentalCoroutinesApi::class)
class ServerRepositoryTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repository: ServerRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = ServerRepositoryImpl(context = null)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testServerProfileDataModel() {
        val profile = ServerProfile(
            id = "test-1",
            name = "Production Server",
            host = "10.0.0.1",
            port = 2222,
            username = "admin",
            authType = AuthType.KEY,
            passwordOrKey = "ssh-rsa-key",
            pollingIntervalSeconds = 5
        )

        assertEquals("test-1", profile.id)
        assertEquals("Production Server", profile.name)
        assertEquals("10.0.0.1", profile.host)
        assertEquals(2222, profile.port)
        assertEquals("admin", profile.username)
        assertEquals(AuthType.KEY, profile.authType)
        assertEquals("ssh-rsa-key", profile.passwordOrKey)
        assertEquals(5, profile.pollingIntervalSeconds)
    }

    @Test
    fun testSystemMetricsCalculatedProperties() {
        val metrics = SystemMetrics(
            timestamp = 1000L,
            cpuUsagePercent = 45.0f,
            ramTotalMb = 16000L,
            ramUsedMb = 8000L,
            swapTotalMb = 4000L,
            swapUsedMb = 1000L,
            diskTotalGb = 100.0,
            diskUsedGb = 50.0,
            loadAverage1m = 1.2,
            loadAverage5m = 1.0,
            loadAverage15m = 0.8,
            networkRxKbps = 500.0,
            networkTxKbps = 200.0,
            uptimeSeconds = 86400L
        )

        assertEquals(50.0f, metrics.ramUsagePercent, 0.01f)
        assertEquals(25.0f, metrics.swapUsagePercent, 0.01f)
        assertEquals(50.0f, metrics.diskUsagePercent, 0.01f)
    }

    @Test
    fun testThresholdConfigDataModel() {
        val config = ThresholdConfig(
            cpuWarningPercent = 75.0f,
            ramWarningPercent = 80.0f,
            diskWarningPercent = 85.0f
        )

        assertEquals(75.0f, config.cpuWarningPercent, 0.01f)
        assertEquals(80.0f, config.ramWarningPercent, 0.01f)
        assertEquals(85.0f, config.diskWarningPercent, 0.01f)
    }

    @Test
    fun testDefaultProfilesLoaded() = runTest {
        val profiles = repository.getProfiles().first()
        assertTrue("Repository should have default profiles", profiles.isNotEmpty())
        assertEquals(1, profiles.size)
        assertEquals("demo-linux-1", profiles[0].id)
    }

    @Test
    fun testProfileCRUDOperations() = runTest {
        // 1. Add Profile
        val newProfile = ServerProfile(
            id = "custom-server-99",
            name = "Custom Server",
            host = "192.168.1.200",
            port = 22,
            username = "ubuntu",
            authType = AuthType.PASSWORD,
            passwordOrKey = "secret",
            pollingIntervalSeconds = 1
        )
        repository.addProfile(newProfile)

        // Verify added
        val fetched = repository.getProfileById("custom-server-99")
        assertNotNull(fetched)
        assertEquals("Custom Server", fetched?.name)

        // 2. Update Profile
        val updatedProfile = newProfile.copy(name = "Updated Custom Server", port = 2222)
        repository.updateProfile(updatedProfile)

        val fetchedUpdated = repository.getProfileById("custom-server-99")
        assertEquals("Updated Custom Server", fetchedUpdated?.name)
        assertEquals(2222, fetchedUpdated?.port)

        // 3. Delete Profile
        repository.deleteProfile("custom-server-99")
        val fetchedDeleted = repository.getProfileById("custom-server-99")
        assertNull(fetchedDeleted)
    }

    @Test
    fun testMetricsFlowEmissionForDemoProfile() = runTest {
        val testProfile = ServerProfile(
            id = "demo-polling-server",
            name = "Demo Polling Server",
            host = "demo",
            pollingIntervalSeconds = 1
        )

        val metricsList = repository.getMetricsFlow(testProfile)
            .take(1)
            .toList()

        assertEquals(1, metricsList.size)
        val metrics = metricsList[0]
        assertTrue("Demo metrics should be connected", metrics.isConnected)
        assertNull("Demo metrics error message should be null", metrics.errorMessage)
        assertTrue("CPU usage should be positive for demo host", metrics.cpuUsagePercent > 0)
        assertTrue("RAM total should be positive for demo host", metrics.ramTotalMb > 0)
        assertTrue("Uptime should be positive for demo host", metrics.uptimeSeconds > 0)
        assertEquals("mysqld", metrics.topCpuProcessName)
        assertEquals("root", metrics.topCpuProcessUser)
        assertEquals(14.5, metrics.topCpuProcessPercent, 0.01)
        assertEquals("java", metrics.topRamProcessName)
        assertEquals("www-data", metrics.topRamProcessUser)
        assertEquals(18.2, metrics.topRamProcessPercent, 0.01)
    }

    @Test
    fun testMetricsFlowEmissionForOfflineHostNoFakeMetrics() = runTest {
        val offlineProfile = ServerProfile(
            id = "offline-polling-server",
            name = "Offline Polling Server",
            host = "192.0.2.1",
            pollingIntervalSeconds = 1
        )

        val metricsList = repository.getMetricsFlow(offlineProfile)
            .take(2)
            .toList()

        // First emission is CONNECTING, second is ERROR emission
        val errorMetrics = metricsList.last()
        assertTrue("Offline server metrics should have isConnected = false", !errorMetrics.isConnected)
        assertNotNull("Offline server metrics should have errorMessage", errorMetrics.errorMessage)
        assertTrue(
            "ErrorMessage should start with 'Impossibile connettersi a 192.0.2.1:'",
            errorMetrics.errorMessage?.startsWith("Impossibile connettersi a 192.0.2.1:") == true
        )
        // Verify NO fake metrics are generated on failure: all values are zero/empty
        assertEquals(0f, errorMetrics.cpuUsagePercent, 0.01f)
        assertEquals(0L, errorMetrics.ramTotalMb)
        assertEquals(0L, errorMetrics.ramUsedMb)
        assertEquals(0.0, errorMetrics.diskTotalGb, 0.01)
        assertEquals(0.0, errorMetrics.loadAverage1m, 0.01)
        assertEquals(0L, errorMetrics.uptimeSeconds)
    }

    @Test
    fun testThresholdConfigUpdate() = runTest {
        val initialThresholds = repository.getThresholdConfig().first()
        assertEquals(80.0f, initialThresholds.cpuWarningPercent, 0.01f)

        val newThresholds = ThresholdConfig(cpuWarningPercent = 90.0f, ramWarningPercent = 92.0f, diskWarningPercent = 95.0f)
        repository.updateThresholdConfig(newThresholds)

        val updatedThresholds = repository.getThresholdConfig().first()
        assertEquals(90.0f, updatedThresholds.cpuWarningPercent, 0.01f)
        assertEquals(92.0f, updatedThresholds.ramWarningPercent, 0.01f)
        assertEquals(95.0f, updatedThresholds.diskWarningPercent, 0.01f)
    }

    @Test
    fun testParseSshOutput() {
        val repoImpl = ServerRepositoryImpl(context = null)
        val profile = ServerProfile(
            id = "real-ssh-test",
            name = "Test SSH Server",
            host = "192.168.1.100"
        )

        val rawOutput1 = """
            0.45 0.32 0.28 2/180 12345
            ---
                           total        used        free      shared  buff/cache   available
            Mem:           16384        8192        4096         256        4096        8192
            Swap:           4096        1024        3072
            ---
            /dev/sda1        500G    250G    250G   50% /
            ---
            123456.78 987654.32
            ---
            Inter-|   Receive                                                |  Transmit
             face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed
                lo: 1000000       0    0    0    0     0          0         0  1000000       0    0    0    0     0       0          0
              eth0: 204800000    1000    0    0    0     0          0         0 102400000    1000    0    0    0     0       0          0
            ---
            cpu  10000 100 2000 80000 500 100 200 0
            ---
             Intel(R) Core(TM) i7-10700K CPU @ 3.80GHz
            ---
            16
            ---
            SSHD 999
            42 root
            999 root
            ===STAT===
            42 1000 500 mysqld
            999 100 600 sshd
            ---
            java www-data 18.2
        """.trimIndent()

        val metrics1 = repoImpl.parseSshOutput(rawOutput1, profile)

        assertEquals(0.45, metrics1.loadAverage1m, 0.001)
        assertEquals(0.32, metrics1.loadAverage5m, 0.001)
        assertEquals(0.28, metrics1.loadAverage15m, 0.001)
        assertEquals(16384L, metrics1.ramTotalMb)
        assertEquals(8192L, metrics1.ramUsedMb)
        assertEquals(4096L, metrics1.swapTotalMb)
        assertEquals(1024L, metrics1.swapUsedMb)
        assertEquals(500.0, metrics1.diskTotalGb, 0.01)
        assertEquals(250.0, metrics1.diskUsedGb, 0.01)
        assertEquals(123456L, metrics1.uptimeSeconds)
        assertEquals("Intel Core i7-10700K 3.8 GHz", metrics1.cpuModelName)
        assertEquals(16, metrics1.cpuCoresCount)
        // No previous sample yet: neither total CPU nor top process can be computed
        assertEquals(false, metrics1.hasCpuSample)
        assertEquals("", metrics1.topCpuProcessName)
        assertEquals("java", metrics1.topRamProcessName)
        assertEquals("www-data", metrics1.topRamProcessUser)
        assertEquals(18.2, metrics1.topRamProcessPercent, 0.01)

        val rawOutput2 = """
            0.50 0.35 0.30 2/180 12346
            ---
                           total        used        free      shared  buff/cache   available
            Mem:           16384        8192        4096         256        4096        8192
            Swap:           4096        1024        3072
            ---
            /dev/sda1        500G    250G    250G   50% /
            ---
            123458.00 987654.32
            ---
            Inter-|   Receive                                                |  Transmit
             face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed
                lo: 1000000       0    0    0    0     0          0         0  1000000       0    0    0    0     0       0          0
              eth0: 204800000    1000    0    0    0     0          0         0 102400000    1000    0    0    0     0       0          0
            ---
            cpu  11000 100 2000 80900 600 100 200 0
            ---
             Intel(R) Core(TM) i7-10700K CPU @ 3.80GHz
            ---
            16
            ---
            SSHD 999
            42 root
            999 root
            ===STAT===
            42 1850 500 mysqld
            999 1100 600 sshd
            ---
            java www-data 18.2
        """.trimIndent()

        val metrics2 = repoImpl.parseSshOutput(rawOutput2, profile)
        assertEquals(50.0f, metrics2.cpuUsagePercent, 0.1f)
        assertEquals("mysqld", metrics2.topCpuProcessName)
        assertEquals("root", metrics2.topCpuProcessUser)
        assertEquals(42.5, metrics2.topCpuProcessPercent, 0.01)
        assertEquals("java", metrics2.topRamProcessName)
        assertEquals("www-data", metrics2.topRamProcessUser)
        assertEquals(18.2, metrics2.topRamProcessPercent, 0.01)
    }

    @Test
    fun testParseTopProcess() {
        val repoImpl = ServerRepositoryImpl(context = null)

        val (name1, user1, percent1) = repoImpl.parseTopProcess("mysqld root 42.5")
        assertEquals("mysqld", name1)
        assertEquals("root", user1)
        assertEquals(42.5, percent1, 0.01)

        val (name2, user2, percent2) = repoImpl.parseTopProcess("java www-data 18.2")
        assertEquals("java", name2)
        assertEquals("www-data", user2)
        assertEquals(18.2, percent2, 0.01)

        val (nameFallback, userFallback, percentFallback) = repoImpl.parseTopProcess("N/A N/A 0")
        assertEquals("N/A", nameFallback)
        assertEquals("N/A", userFallback)
        assertEquals(0.0, percentFallback, 0.01)

        val (nameEmpty, userEmpty, percentEmpty) = repoImpl.parseTopProcess("")
        assertEquals("", nameEmpty)
        assertEquals("", userEmpty)
        assertEquals(0.0, percentEmpty, 0.01)
    }

    @Test
    fun testParseTopProcessSkipsHeaderAndDiagnostics() {
        val repoImpl = ServerRepositoryImpl(context = null)
        val sectionWithDiagnostics = """
            COMMAND USER %CPU
            ps root 0.1
            top root 0.5
            /usr/bin/grep root 0.0
            sed root 0.0
            cat root 0.0
            bash root 0.2
            sh root 0.0
            sshd root 0.1
            nginx www-data 25.5
            mysqld root 10.0
        """.trimIndent()

        val (name, user, percent) = repoImpl.parseTopProcess(sectionWithDiagnostics)
        assertEquals("nginx", name)
        assertEquals("www-data", user)
        assertEquals(25.5, percent, 0.01)
    }

    @Test
    fun testProcStatCpuDeltaAndModelNameParsing() {
        val repoImpl = ServerRepositoryImpl(context = null)
        val profile = ServerProfile(
            id = "stat-delta-test",
            name = "Stat Test Server",
            host = "192.168.1.101"
        )

        val sample1 = """
            0.10 0.10 0.10
            ---
            Mem: 8000 4000
            ---
            /dev/sda1 100G 50G 50% /
            ---
            100.0
            ---
            eth0: 0 0
            ---
            cpu 2000 0 1000 7000 0 0 0 0
            ---
            AMD Ryzen 7 5800X 8-Core Processor
            ---
            8
        """.trimIndent()

        val sample2 = """
            0.10 0.10 0.10
            ---
            Mem: 8000 4000
            ---
            /dev/sda1 100G 50G 50% /
            ---
            102.0
            ---
            eth0: 0 0
            ---
            cpu 2800 0 1200 7600 400 0 0 0
            ---
            AMD Ryzen 7 5800X 8-Core Processor
            ---
            8
        """.trimIndent()

        val m1 = repoImpl.parseSshOutput(sample1, profile)
        assertEquals(0.0f, m1.cpuUsagePercent, 0.01f)
        assertEquals("AMD Ryzen 7 5800X", m1.cpuModelName)
        assertEquals(8, m1.cpuCoresCount)

        val m2 = repoImpl.parseSshOutput(sample2, profile)
        assertEquals(50.0f, m2.cpuUsagePercent, 0.01f)
        assertEquals("AMD Ryzen 7 5800X", m2.cpuModelName)
        assertEquals(8, m2.cpuCoresCount)
    }

    @Test
    fun testCpuStatInitialTickReturnsNull() {
        val repoImpl = ServerRepositoryImpl(context = null)
        val section = "cpu  12345 678 910 80000 500 100 200 0"
        val cpuUsage = repoImpl.parseCpuStat(section, profileId = "initial-tick-test")
        assertEquals(null, cpuUsage)
    }

    @Test
    fun testCpuStatDoubleSpaceLineParsing() {
        val repoImpl = ServerRepositoryImpl(context = null)
        val profileId = "double-space-test"

        // Double space after cpu: "cpu  user nice system idle iowait irq softirq steal"
        val line1 = "cpu  10000 100 2000 80000 500 100 200 0"
        val line2 = "cpu  11000 100 2000 80900 600 100 200 0"

        val usage1 = repoImpl.parseCpuStat(line1, profileId)
        assertEquals(null, usage1) // First tick has nothing to compare against

        val usage2 = repoImpl.parseCpuStat(line2, profileId)
        // deltaTotal = 94900 - 92900 = 2000, deltaIdle = 81500 - 80500 = 1000 => 50%
        assertEquals(50.0f, usage2!!, 0.1f)
    }

    @Test
    fun testCleanCpuModelName() {
        val repoImpl = ServerRepositoryImpl(context = null)

        // Intel with embedded GHz and (R)/(TM)
        assertEquals(
            "Intel Core i7-10700K 3.8 GHz",
            repoImpl.cleanCpuModelName("Intel(R) Core(TM) i7-10700K CPU @ 3.80GHz")
        )

        // AMD with (with IBPB), Processor, and separate frequency (2800 MHz -> 2.8 GHz)
        assertEquals(
            "AMD EPYC 2.8 GHz",
            repoImpl.cleanCpuModelName("AMD EPYC Processor (with IBPB)", "2800.000")
        )

        // AMD Ryzen with 8-Core Processor
        assertEquals(
            "AMD Ryzen 7 5800X 3.8 GHz",
            repoImpl.cleanCpuModelName("AMD Ryzen 7 5800X 8-Core Processor", "3800.000")
        )
    }

    @Test
    fun testDisconnectActiveSessionDoesNotThrow() {
        val repoImpl = ServerRepositoryImpl(context = null)
        // Should not throw even when no active session is connected
        repoImpl.disconnectActiveSession()
    }

    @Test
    fun testActiveSessionDisconnectionOnProfileStateChanges() = runTest {
        val repoImpl = ServerRepositoryImpl(context = null)

        val profile = ServerProfile(
            id = "ssh-profile-1",
            name = "SSH Server 1",
            host = "192.168.1.50"
        )

        repoImpl.addProfile(profile)
        repoImpl.setActiveProfileId("ssh-profile-1")

        // Changing active profile ID triggers disconnectActiveSession
        repoImpl.setActiveProfileId("demo-linux-1")

        // Updating or deleting active profile triggers disconnectActiveSession
        repoImpl.updateProfile(profile.copy(name = "Updated SSH Server 1"))
        repoImpl.deleteProfile("ssh-profile-1")
    }

    @Test
    fun testProfileLogMessagesIncludeProfileName() = runTest {
        val testLogRepo = space.woodpeckersnest.conkyremote.data.repository.AppLogRepositoryImpl.getInstanceForTest()
        val repoImpl = ServerRepositoryImpl(context = null, logRepository = testLogRepo)

        val profile = ServerProfile(
            id = "pandora-profile-1",
            name = "Pandora",
            host = "192.168.1.50"
        )

        // 1. Creation log
        repoImpl.addProfile(profile)
        var logs = testLogRepo.getLogs().first()
        val createLog = logs.firstOrNull { it.message.contains("Profile created") }
        assertNotNull(createLog)
        assertTrue("Create log should contain profile name 'Pandora'", createLog?.message?.contains("Pandora") == true)

        // 2. Switch active profile log
        repoImpl.setActiveProfileId("pandora-profile-1")
        logs = testLogRepo.getLogs().first()
        val switchLog = logs.firstOrNull { it.message.contains("Active profile switched") }
        assertNotNull(switchLog)
        assertEquals("Active profile switched to 'Pandora'", switchLog?.message)

        // 3. Update profile log
        val updatedProfile = profile.copy(name = "Pandora Server v2")
        repoImpl.updateProfile(updatedProfile)
        logs = testLogRepo.getLogs().first()
        val updateLog = logs.firstOrNull { it.message.contains("Profile updated") }
        assertNotNull(updateLog)
        assertTrue("Update log should contain profile name", updateLog?.message?.contains("Pandora Server v2") == true)

        // 4. Delete profile log
        repoImpl.deleteProfile("pandora-profile-1")
        logs = testLogRepo.getLogs().first()
        val deleteLog = logs.firstOrNull { it.message.contains("Profile deleted") }
        assertNotNull(deleteLog)
        assertEquals("Profile deleted: 'Pandora Server v2'", deleteLog?.message)
    }

    @Test
    fun testSecureCredentialStorageSaveGetDelete() = runTest {
        val profileId = "secure-test-server-1"
        val rawSecret = "my-super-secret-ssh-key-or-password"

        val profile = ServerProfile(
            id = profileId,
            name = "Secure Test Server",
            host = "10.0.0.100",
            username = "root",
            passwordOrKey = rawSecret
        )

        repository.addProfile(profile)

        // Verify stored in SecureCredentialStorage
        assertEquals(rawSecret, repository.getCredential(profileId))

        // Verify profile list exposes masked passwordOrKey
        val fetched = repository.getProfileById(profileId)
        assertNotNull(fetched)
        assertEquals(space.woodpeckersnest.conkyremote.data.storage.SecureCredentialStorage.MASKED_CREDENTIAL, fetched?.passwordOrKey)

        // Verify export json masks passwordOrKey
        val jsonExport = repository.exportProfilesJson()
        assertTrue("JSON export should contain masked credential", jsonExport.contains(space.woodpeckersnest.conkyremote.data.storage.SecureCredentialStorage.MASKED_CREDENTIAL))
        assertTrue("JSON export should NOT contain raw secret", !jsonExport.contains(rawSecret))

        // Delete profile and verify credential is deleted
        repository.deleteProfile(profileId)
        assertNull(repository.getCredential(profileId))
    }

    @Test
    fun testTestConnectionSuccessForDemoHost() = runTest {
        val demoProfile = ServerProfile(
            id = "demo-1",
            name = "Demo Server",
            host = "demo",
            port = 22
        )

        assertTrue(repository.testConnection(demoProfile).isSuccess)
    }

    @Test
    fun testTestConnectionFailureForUnreachableSSHHost() = runTest {
        val unreachableProfile = ServerProfile(
            id = "unreachable-ssh",
            name = "Unreachable Server",
            host = "192.0.2.254", // Documentation IP address block (non-routable/unreachable)
            port = 2222,
            username = "root"
        )

        val result = repository.testConnection(unreachableProfile)
        assertTrue("Unreachable SSH host should return failure", result.isFailure)
        val ex = result.exceptionOrNull()
        assertNotNull(ex)
        assertTrue("Error message should be descriptive", ex?.message?.isNotBlank() == true)
    }

    @Test
    fun testBouncyCastleProviderRegistered() {
        ServerRepositoryImpl.setupBouncyCastle()
        val provider = java.security.Security.getProvider("BC")
        assertNotNull("BouncyCastle provider should be registered under 'BC'", provider)
        assertTrue(
            "Provider 'BC' should be BouncyCastleProvider",
            provider is org.bouncycastle.jce.provider.BouncyCastleProvider
        )
    }

    @Test
    fun testEd25519KeyPairGeneratorWithBouncyCastle() {
        ServerRepositoryImpl.setupBouncyCastle()
        val kpg = java.security.KeyPairGenerator.getInstance("Ed25519", "BC")
        val kp = kpg.generateKeyPair()
        assertNotNull(kp.private)
        assertNotNull(kp.public)
        assertEquals("Ed25519", kp.private.algorithm)
    }

    @Test
    fun testEd25519PrivateKeyWithWindowsNewlinesNormalization() = runTest {
        val validEd25519Key = createValidOpenSshEd25519KeyString()

        // Convert newlines to Windows CRLF (\r\n) to test normalization
        val keyWithCrlf = validEd25519Key.replace("\n", "\r\n")

        val keyProfile = ServerProfile(
            id = "ed25519-crlf-test",
            name = "ED25519 Server",
            host = "192.0.2.254",
            port = 22,
            username = "root",
            authType = AuthType.KEY,
            passwordOrKey = keyWithCrlf
        )

        val repoImpl = ServerRepositoryImpl(context = null)
        try {
            repoImpl.getOrConnectSession(keyProfile, passphrase = null)
        } catch (e: Exception) {
            assertTrue(
                "Exception should not be Invalid SSH key syntax error: ${e.message}",
                e !is IllegalArgumentException || e.message?.contains("Invalid SSH key") == false
            )
        }
    }

    private fun createValidOpenSshEd25519KeyString(): String {
        val bos = java.io.ByteArrayOutputStream()
        val dos = java.io.DataOutputStream(bos)

        fun writeString(str: String) {
            val bytes = str.toByteArray(Charsets.UTF_8)
            dos.writeInt(bytes.size)
            dos.write(bytes)
        }

        fun writeBytes(bytes: ByteArray) {
            dos.writeInt(bytes.size)
            dos.write(bytes)
        }

        bos.write("openssh-key-v1\u0000".toByteArray(Charsets.ISO_8859_1))
        writeString("none")
        writeString("none")
        writeBytes(ByteArray(0))
        dos.writeInt(1)

        val pubBos = java.io.ByteArrayOutputStream()
        val pubDos = java.io.DataOutputStream(pubBos)
        val pubKeyType = "ssh-ed25519".toByteArray(Charsets.UTF_8)
        pubDos.writeInt(pubKeyType.size)
        pubDos.write(pubKeyType)
        val pubKeyBytes = ByteArray(32) { 1 }
        pubDos.writeInt(pubKeyBytes.size)
        pubDos.write(pubKeyBytes)
        writeBytes(pubBos.toByteArray())

        val privBos = java.io.ByteArrayOutputStream()
        val privDos = java.io.DataOutputStream(privBos)
        val checkInt = 0x12345678
        privDos.writeInt(checkInt)
        privDos.writeInt(checkInt)
        privDos.writeInt(pubKeyType.size)
        privDos.write(pubKeyType)
        privDos.writeInt(pubKeyBytes.size)
        privDos.write(pubKeyBytes)
        val privKeyBytes = ByteArray(64) { 2 }
        privDos.writeInt(privKeyBytes.size)
        privDos.write(privKeyBytes)
        val comment = "".toByteArray(Charsets.UTF_8)
        privDos.writeInt(comment.size)
        privDos.write(comment)

        var pad = 1
        while (privBos.size() % 8 != 0) {
            privBos.write(pad++)
        }

        writeBytes(privBos.toByteArray())

        val fullBytes = bos.toByteArray()
        val base64 = java.util.Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(fullBytes)
        return "-----BEGIN OPENSSH PRIVATE KEY-----\n$base64\n-----END OPENSSH PRIVATE KEY-----\n"
    }

    @Test
    fun testMultiServerSessionPoolingAndConcurrentMetrics() = runTest {
        val p1 = ServerProfile(id = "multi-1", name = "Multi Server 1", host = "demo", pollingIntervalSeconds = 1)
        val p2 = ServerProfile(id = "multi-2", name = "Multi Server 2", host = "demo", pollingIntervalSeconds = 1)

        repository.addProfile(p1)
        repository.addProfile(p2)

        val metricsMap = repository.getAllActiveMetricsFlow().first { map -> map.containsKey("multi-1") && map.containsKey("multi-2") }

        assertNotNull("Metrics for multi-1 should exist", metricsMap["multi-1"])
        assertNotNull("Metrics for multi-2 should exist", metricsMap["multi-2"])
        assertTrue("Metrics for multi-1 should be connected", metricsMap["multi-1"]?.isConnected == true)
        assertTrue("Metrics for multi-2 should be connected", metricsMap["multi-2"]?.isConnected == true)
    }

    @Test
    fun testPerProfileThresholdConfig() = runTest {
        val profileA = ServerProfile(
            id = "server-A",
            name = "Server A",
            host = "demo",
            thresholdConfig = ThresholdConfig(cpuWarningPercent = 70.0f)
        )
        val profileB = ServerProfile(
            id = "server-B",
            name = "Server B",
            host = "demo",
            thresholdConfig = ThresholdConfig(cpuWarningPercent = 90.0f)
        )

        repository.addProfile(profileA)
        repository.addProfile(profileB)

        assertEquals(70.0f, repository.getProfileById("server-A")?.thresholdConfig?.cpuWarningPercent)
        assertEquals(90.0f, repository.getProfileById("server-B")?.thresholdConfig?.cpuWarningPercent)

        // Update threshold for profile A
        val newConfigA = ThresholdConfig(cpuWarningPercent = 65.0f, ramWarningPercent = 80.0f)
        repository.updateThresholdConfig("server-A", newConfigA)

        assertEquals(65.0f, repository.getProfileById("server-A")?.thresholdConfig?.cpuWarningPercent)
        // Profile B remains unchanged
        assertEquals(90.0f, repository.getProfileById("server-B")?.thresholdConfig?.cpuWarningPercent)
    }

    @Test
    fun testInstantProfileSwitching() = runTest {
        val p1 = ServerProfile(id = "server-1", name = "Server 1", host = "demo")
        val p2 = ServerProfile(id = "server-2", name = "Server 2", host = "demo")

        repository.addProfile(p1)
        repository.addProfile(p2)

        repository.setActiveProfileId("server-1")
        assertEquals("server-1", repository.getActiveProfileId().first())

        // Switch to server-2 instantly
        repository.setActiveProfileId("server-2")
        assertEquals("server-2", repository.getActiveProfileId().first())
    }

    @Test
    fun testServerProfileEnabledDefaultTrue() {
        val profile = ServerProfile(
            id = "default-enabled-test",
            name = "Default Enabled Server",
            host = "10.0.0.1"
        )
        assertTrue("ServerProfile enabled should default to true", profile.enabled)
    }

    @Test
    fun testDisablingProfileDisconnectsSessionAndStopsPolling() = runTest {
        val profile = ServerProfile(
            id = "disable-test-1",
            name = "Disable Test Server",
            host = "demo",
            enabled = true
        )
        repository.addProfile(profile)

        val fetchedBefore = repository.getProfileById("disable-test-1")
        assertNotNull(fetchedBefore)
        assertTrue(fetchedBefore!!.enabled)

        // Disable profile
        val disabledProfile = fetchedBefore.copy(enabled = false)
        repository.updateProfile(disabledProfile)

        val fetchedAfter = repository.getProfileById("disable-test-1")
        assertNotNull(fetchedAfter)
        assertFalse("Profile enabled should be false after update", fetchedAfter!!.enabled)

        // Verify getMetricsFlow for disabled profile emits no metrics
        val metricsList = repository.getMetricsFlow(disabledProfile)
            .take(1)
            .toList()
        assertTrue("Metrics flow should be empty for disabled profile", metricsList.isEmpty())
    }

    @Test
    fun testGetAllActiveMetricsFlowFiltersDisabledProfiles() = runTest {
        val enabledProfile = ServerProfile(
            id = "enabled-server-1",
            name = "Enabled Server",
            host = "demo",
            enabled = true
        )
        val disabledProfile = ServerProfile(
            id = "disabled-server-1",
            name = "Disabled Server",
            host = "demo",
            enabled = false
        )

        repository.addProfile(enabledProfile)
        repository.addProfile(disabledProfile)

        val activeMetricsMap = repository.getAllActiveMetricsFlow().first { map ->
            map.containsKey("enabled-server-1")
        }

        assertTrue("Active metrics map should contain enabled profile", activeMetricsMap.containsKey("enabled-server-1"))
        assertFalse("Active metrics map should NOT contain disabled profile", activeMetricsMap.containsKey("disabled-server-1"))

        // Now enable disabledProfile
        repository.updateProfile(disabledProfile.copy(enabled = true))

        val updatedMetricsMap = repository.getAllActiveMetricsFlow().first { map ->
            map.containsKey("disabled-server-1")
        }

        assertTrue("Active metrics map should now contain enabled profile 1", updatedMetricsMap.containsKey("enabled-server-1"))
        assertTrue("Active metrics map should now contain re-enabled profile 2", updatedMetricsMap.containsKey("disabled-server-1"))
    }
}

