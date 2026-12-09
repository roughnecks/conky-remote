package space.woodpeckersnest.conkyremote.ui.navigation

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import space.woodpeckersnest.conkyremote.ui.cpugraph.CpuGraphScreen
import space.woodpeckersnest.conkyremote.ui.dashboard.DashboardScreen
import space.woodpeckersnest.conkyremote.ui.logs.LogsScreen
import space.woodpeckersnest.conkyremote.ui.profiles.ProfilesScreen
import space.woodpeckersnest.conkyremote.ui.viewmodel.AppViewModelFactory
import space.woodpeckersnest.conkyremote.ui.viewmodel.CpuGraphViewModel
import space.woodpeckersnest.conkyremote.ui.viewmodel.DashboardViewModel
import space.woodpeckersnest.conkyremote.ui.viewmodel.LogsViewModel
import space.woodpeckersnest.conkyremote.ui.viewmodel.ProfilesViewModel

private const val TAG = "MainScreen"

enum class NavigationDestination(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DASHBOARD("Dashboard", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    PROFILES("Profiles", Icons.Rounded.Dns, Icons.Outlined.Dns),
    CPU_GRAPH("CPU Graph", Icons.Default.ShowChart, Icons.Outlined.ShowChart),
    LOGS("Log", Icons.AutoMirrored.Filled.ListAlt, Icons.AutoMirrored.Outlined.ListAlt)
}

@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    factory: ViewModelProvider.Factory = AppViewModelFactory.getInstance(LocalContext.current.applicationContext)
) {
    Log.d(TAG, "MainScreen composing with ViewModel factory: $factory")

    val dashboardViewModel: DashboardViewModel = viewModel(factory = factory)
    val profilesViewModel: ProfilesViewModel = viewModel(factory = factory)
    val cpuGraphViewModel: CpuGraphViewModel = viewModel(factory = factory)
    val logsViewModel: LogsViewModel = viewModel(factory = factory)

    var currentDestination by rememberSaveable { mutableStateOf(NavigationDestination.DASHBOARD) }

    BackHandler(enabled = currentDestination != NavigationDestination.DASHBOARD) {
        currentDestination = NavigationDestination.DASHBOARD
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                NavigationDestination.entries.forEach { destination ->
                    val selected = currentDestination == destination
                    NavigationBarItem(
                        selected = selected,
                        onClick = { currentDestination = destination },
                        icon = {
                            Icon(
                                imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                contentDescription = destination.title
                            )
                        },
                        label = { Text(destination.title) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (currentDestination) {
                NavigationDestination.DASHBOARD -> {
                    DashboardScreen(
                        viewModel = dashboardViewModel,
                        onNavigateToProfiles = { currentDestination = NavigationDestination.PROFILES }
                    )
                }
                NavigationDestination.PROFILES -> {
                    ProfilesScreen(
                        viewModel = profilesViewModel,
                        onNavigateToDashboard = { currentDestination = NavigationDestination.DASHBOARD }
                    )
                }
                NavigationDestination.CPU_GRAPH -> {
                    CpuGraphScreen(
                        viewModel = cpuGraphViewModel
                    )
                }
                NavigationDestination.LOGS -> {
                    LogsScreen(
                        viewModel = logsViewModel
                    )
                }
            }
        }
    }
}
