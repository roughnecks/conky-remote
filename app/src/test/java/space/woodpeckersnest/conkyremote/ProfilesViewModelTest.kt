package space.woodpeckersnest.conkyremote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import space.woodpeckersnest.conkyremote.data.model.AuthType
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.repository.ServerRepository
import space.woodpeckersnest.conkyremote.data.repository.ServerRepositoryImpl
import space.woodpeckersnest.conkyremote.ui.viewmodel.ProfilesViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilesViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repository: ServerRepository
    private lateinit var viewModel: ProfilesViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = ServerRepositoryImpl(context = null)
        viewModel = ProfilesViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testAddAndUpdateProfile() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }

        val initialCount = viewModel.profiles.value.size

        val newProfile = ServerProfile(
            id = "test-server-1",
            name = "Test Server",
            host = "10.0.0.50",
            port = 22,
            username = "root",
            authType = AuthType.PASSWORD,
            passwordOrKey = "pass"
        )

        viewModel.addProfile(newProfile)

        assertEquals(initialCount + 1, viewModel.profiles.value.size)

        val updated = newProfile.copy(name = "Updated Test Server")
        viewModel.updateProfile(updated)

        val found = viewModel.profiles.value.firstOrNull { it.id == "test-server-1" }
        assertEquals("Updated Test Server", found?.name)
    }

    @Test
    fun testDeleteProfile() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }

        viewModel.deleteProfile("demo-linux-1")

        val found = viewModel.profiles.value.firstOrNull { it.id == "demo-linux-1" }
        assertNull(found)
        // The demo profile was the only default one, so the list is now empty
        assertEquals(0, viewModel.profiles.value.size)
    }

    @Test
    fun testTestConnectionSuccessForDemoHost() = runTest(testDispatcher) {
        val demoProfile = ServerProfile(
            id = "demo-test",
            name = "Demo Server",
            host = "demo",
            port = 22
        )

        val result = viewModel.testConnection(demoProfile)
        assertTrue("Demo host connection test should succeed", result.isSuccess)
    }

    @Test
    fun testTestConnectionFailureForInvalidHost() = runTest(testDispatcher) {
        val invalidProfile = ServerProfile(
            id = "invalid-test",
            name = "Invalid Host Server",
            host = "invalid.unreachable.host.test",
            port = 2222
        )

        val result = viewModel.testConnection(invalidProfile)
        assertTrue("Invalid host connection test should fail", result.isFailure)
        assertNotNull(result.exceptionOrNull()?.message)
    }

    @Test
    fun testToggleProfileEnabled() = runTest(testDispatcher) {
        backgroundScope.launch { viewModel.profiles.collect {} }

        val newProfile = ServerProfile(
            id = "toggle-test-1",
            name = "Toggle Test Server",
            host = "10.0.0.60",
            enabled = true
        )

        viewModel.addProfile(newProfile)

        val profileBefore = viewModel.profiles.value.first { it.id == "toggle-test-1" }
        assertTrue(profileBefore.enabled)

        viewModel.toggleProfileEnabled(profileBefore)

        val profileAfter = viewModel.profiles.value.first { it.id == "toggle-test-1" }
        assertFalse(profileAfter.enabled)

        viewModel.toggleProfileEnabled(profileAfter)

        val profileReEnabled = viewModel.profiles.value.first { it.id == "toggle-test-1" }
        assertTrue(profileReEnabled.enabled)
    }
}

