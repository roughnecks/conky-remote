package space.woodpeckersnest.conkyremote.ui.dashboard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import space.woodpeckersnest.conkyremote.service.SystemMonitoringService
import space.woodpeckersnest.conkyremote.ui.components.GaugeMetricCard
import space.woodpeckersnest.conkyremote.ui.components.LoadAverageCard
import space.woodpeckersnest.conkyremote.ui.components.NetworkThroughputCard
import space.woodpeckersnest.conkyremote.ui.components.SystemUptimeCard
import space.woodpeckersnest.conkyremote.ui.components.formatRam
import space.woodpeckersnest.conkyremote.ui.theme.ConkyAccent
import space.woodpeckersnest.conkyremote.ui.theme.ConkyRemoteTheme
import space.woodpeckersnest.conkyremote.ui.theme.StatusNormal
import space.woodpeckersnest.conkyremote.ui.viewmodel.AppViewModelFactory
import space.woodpeckersnest.conkyremote.ui.viewmodel.DashboardViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = viewModel(
        factory = AppViewModelFactory.getInstance(LocalContext.current.applicationContext)
    ),
    onNavigateToProfiles: () -> Unit = {}
) {
    val context = LocalContext.current
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()
    val metrics by viewModel.systemMetrics.collectAsStateWithLifecycle()
    val allMetrics by viewModel.allMetrics.collectAsStateWithLifecycle()
    val thresholdConfig by viewModel.thresholdConfig.collectAsStateWithLifecycle()
    val isServiceRunning by viewModel.isMonitoringServiceRunning.collectAsStateWithLifecycle()

    var showThresholdDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            SystemMonitoringService.startService(context)
        }
    }

    val toggleMonitoringService: () -> Unit = {
        if (isServiceRunning) {
            SystemMonitoringService.stopService(context)
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                SystemMonitoringService.startService(context)
            }
        }
    }

    val isOffline = activeProfile?.enabled == true && (metrics?.isConnected == false || metrics?.errorMessage != null || metrics?.connectionState == space.woodpeckersnest.conkyremote.data.model.ConnectionState.ERROR)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        DashboardTopBar(
            activeProfile = activeProfile,
            profiles = profiles,
            metrics = metrics,
            allMetrics = allMetrics,
            isServiceRunning = isServiceRunning,
            isOffline = isOffline,
            onToggleService = toggleMonitoringService,
            onSelectProfile = { viewModel.selectProfile(it.id) },
            onOpenThresholds = { showThresholdDialog = true }
        )

        DashboardContent(
            activeProfile = activeProfile,
            metrics = metrics,
            thresholdConfig = thresholdConfig,
            isServiceRunning = isServiceRunning,
            onToggleService = toggleMonitoringService,
            onNavigateToProfiles = onNavigateToProfiles,
            onRetryConnection = { viewModel.retryConnection() }
        )
    }

    if (showThresholdDialog) {
        ThresholdsDialog(
            initialConfig = thresholdConfig,
            profileName = activeProfile?.name,
            onDismiss = { showThresholdDialog = false },
            onSave = { newConfig ->
                viewModel.updateThresholds(newConfig)
                showThresholdDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardTopBar(
    activeProfile: ServerProfile?,
    profiles: List<ServerProfile>,
    metrics: SystemMetrics?,
    allMetrics: Map<String, SystemMetrics>,
    isServiceRunning: Boolean,
    isOffline: Boolean,
    onToggleService: () -> Unit,
    onSelectProfile: (ServerProfile) -> Unit,
    onOpenThresholds: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val activeStatusColor = when {
        activeProfile == null -> androidx.compose.ui.graphics.Color(0xFF9E9E9E)
        !activeProfile.enabled -> androidx.compose.ui.graphics.Color(0xFF9E9E9E)
        isOffline -> androidx.compose.ui.graphics.Color(0xFFE53935)
        else -> androidx.compose.ui.graphics.Color(0xFF4CAF50)
    }

    TopAppBar(
        title = {
            Column {
                Text(
                    text = "Conky Remote Dashboard",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (activeProfile != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { menuExpanded = true }
                            .padding(end = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(activeStatusColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${activeProfile.name} (${activeProfile.host})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = "Select Server",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        profiles.forEach { profile ->
                            val profileMetrics = if (profile.id == activeProfile.id) metrics else allMetrics[profile.id]
                            val isProfileConnected = profile.enabled && (profileMetrics?.isConnected == true)
                            val statusDotColor = when {
                                !profile.enabled -> androidx.compose.ui.graphics.Color(0xFF9E9E9E)
                                isProfileConnected -> androidx.compose.ui.graphics.Color(0xFF4CAF50)
                                else -> androidx.compose.ui.graphics.Color(0xFFE53935)
                            }
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(statusDotColor)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = profile.name,
                                                fontWeight = if (profile.id == activeProfile.id) FontWeight.Bold else FontWeight.Normal
                                            )
                                            Text(
                                                text = profile.host,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    onSelectProfile(profile)
                                    menuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        },
        actions = {
            IconButton(onClick = onToggleService) {
                Icon(
                    imageVector = if (isServiceRunning) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                    contentDescription = if (isServiceRunning) "Disable Background Monitoring" else "Enable Background Monitoring",
                    tint = if (isServiceRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onOpenThresholds) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Threshold Settings",
                    tint = ConkyAccent
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    )
}

@Composable
fun DashboardContent(
    activeProfile: ServerProfile?,
    metrics: SystemMetrics?,
    thresholdConfig: ThresholdConfig,
    onNavigateToProfiles: () -> Unit,
    modifier: Modifier = Modifier,
    isServiceRunning: Boolean = false,
    onToggleService: () -> Unit = {},
    onRetryConnection: () -> Unit = {}
) {
    if (activeProfile == null) {
        EmptyServerState(onNavigateToProfiles = onNavigateToProfiles, modifier = modifier)
    } else {
        val isDisabled = !activeProfile.enabled
        val isConnecting = !isDisabled && (metrics == null || metrics.connectionState == space.woodpeckersnest.conkyremote.data.model.ConnectionState.CONNECTING)

        if (isConnecting) {
            Box(
                modifier = modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Connecting to ${activeProfile.name}...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            val isOffline = isDisabled || metrics == null || !metrics.isConnected || metrics.errorMessage != null || metrics.connectionState == space.woodpeckersnest.conkyremote.data.model.ConnectionState.ERROR

            AnimatedVisibility(
                visible = true,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                LazyColumn(
                    modifier = modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp, start = 16.dp, end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isDisabled) {
                        item {
                            DisabledBannerCard(
                                onNavigateToProfiles = onNavigateToProfiles
                            )
                        }
                    } else if (isOffline) {
                        item {
                            OfflineBannerCard(
                                host = activeProfile.host,
                                errorMessage = metrics?.errorMessage ?: "Impossibile connettersi all'host ${activeProfile.host}",
                                onRetry = onRetryConnection
                            )
                        }
                    }

                    // Background System Monitoring Toggle Card
                    item {
                        BackgroundMonitoringCard(
                            isServiceRunning = isServiceRunning,
                            onToggleService = onToggleService
                        )
                    }

                    // CPU Usage
                    item {
                        val safeMetrics = if (isDisabled || metrics == null) SystemMetrics() else metrics
                        val cpuSubtitle = formatCpuInfo(safeMetrics.cpuModelName, safeMetrics.cpuCoresCount)
                        val topCpuDetail = if (isOffline) "Top CPU: --" else formatTopCpuProcess(safeMetrics)
                        GaugeMetricCard(
                            title = "CPU Usage",
                            percentage = if (isOffline) 0f else safeMetrics.cpuUsagePercent,
                            subtitle = cpuSubtitle.takeIf { it.isNotBlank() },
                            primaryText = if (isOffline) "-- % utilized" else "${"%.1f".format(safeMetrics.cpuUsagePercent)}% utilized",
                            secondaryText = "Warning limit: ${thresholdConfig.cpuWarningPercent.toInt()}%",
                            bottomDetailText = topCpuDetail,
                            warningThresholdPercent = thresholdConfig.cpuWarningPercent,
                            icon = Icons.Rounded.Memory,
                            isOffline = isOffline
                        )
                    }

                    // RAM Usage
                    item {
                        val safeMetrics = if (isDisabled || metrics == null) SystemMetrics() else metrics
                        val topRamDetail = if (isOffline) "Top RAM: --" else formatTopRamProcess(safeMetrics)
                        GaugeMetricCard(
                            title = "RAM Usage",
                            percentage = if (isOffline) 0f else safeMetrics.ramUsagePercent,
                            primaryText = if (isOffline) "-- / --" else "${formatRam(safeMetrics.ramUsedMb)} / ${formatRam(safeMetrics.ramTotalMb)}",
                            secondaryText = if (isOffline) "Free: --" else "Free: ${formatRam(safeMetrics.ramTotalMb - safeMetrics.ramUsedMb)}",
                            bottomDetailText = topRamDetail,
                            warningThresholdPercent = thresholdConfig.ramWarningPercent,
                            icon = Icons.Rounded.DeveloperBoard,
                            isOffline = isOffline
                        )
                    }

                    // SWAP Usage
                    item {
                        val safeMetrics = if (isDisabled || metrics == null) SystemMetrics() else metrics
                        GaugeMetricCard(
                            title = "SWAP Memory",
                            percentage = if (isOffline) 0f else safeMetrics.swapUsagePercent,
                            primaryText = if (isOffline) "-- / --" else "${formatRam(safeMetrics.swapUsedMb)} / ${formatRam(safeMetrics.swapTotalMb)}",
                            secondaryText = if (isOffline) "Free: --" else "Free: ${formatRam(safeMetrics.swapTotalMb - safeMetrics.swapUsedMb)}",
                            warningThresholdPercent = 90f,
                            icon = Icons.Rounded.DeveloperBoard,
                            isOffline = isOffline
                        )
                    }

                    // Disk Storage
                    item {
                        val safeMetrics = if (isDisabled || metrics == null) SystemMetrics() else metrics
                        GaugeMetricCard(
                            title = "Disk Storage",
                            percentage = if (isOffline) 0f else safeMetrics.diskUsagePercent,
                            primaryText = if (isOffline) "-- GB / -- GB" else "${"%.1f".format(safeMetrics.diskUsedGb)} GB / ${"%.1f".format(safeMetrics.diskTotalGb)} GB",
                            secondaryText = if (isOffline) "Free: -- GB" else "Free: ${"%.1f".format(safeMetrics.diskTotalGb - safeMetrics.diskUsedGb)} GB",
                            warningThresholdPercent = thresholdConfig.diskWarningPercent,
                            icon = Icons.Rounded.Storage,
                            isOffline = isOffline
                        )
                    }

                    // System Load Average
                    item {
                        LoadAverageCard(
                            metrics = if (isDisabled || metrics == null) SystemMetrics() else metrics,
                            isOffline = isOffline
                        )
                    }

                    // Network Throughput
                    item {
                        val safeMetrics = if (isDisabled || metrics == null) SystemMetrics() else metrics
                        NetworkThroughputCard(
                            rxKbps = safeMetrics.networkRxKbps,
                            txKbps = safeMetrics.networkTxKbps,
                            isOffline = isOffline
                        )
                    }

                    // System Uptime & Connection Details
                    item {
                        SystemUptimeCard(
                            uptimeSeconds = if (isDisabled || metrics == null) 0L else metrics.uptimeSeconds,
                            profile = activeProfile,
                            isOffline = isOffline
                        )
                    }

                    item {
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun DisabledBannerCard(
    onNavigateToProfiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⏸️ Profile Disabled: Enable monitoring for this server in the Profiles tab to view statistics.",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onNavigateToProfiles,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Go to Profiles")
            }
        }
    }
}

@Composable
fun OfflineBannerCard(
    host: String,
    errorMessage: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = "Offline",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "⚠️ Server Offline: Impossibile connettersi all'host $host",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onRetry,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Riprova")
            }
        }
    }
}

@Composable
fun BackgroundMonitoringCard(
    isServiceRunning: Boolean,
    onToggleService: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isServiceRunning)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            else
                MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (isServiceRunning) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                    contentDescription = null,
                    tint = if (isServiceRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Background System Monitoring",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isServiceRunning)
                            "Active • Ongoing notification in status bar"
                        else
                            "Disabled • Tap switch to enable background service",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = isServiceRunning,
                onCheckedChange = { onToggleService() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.primary,
                    checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    }
}

@Composable
private fun EmptyServerState(
    onNavigateToProfiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.Dns,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "No Active Server Selected",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Please add or select a Linux server profile to view real-time system metrics.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(20.dp))
                Button(onClick = onNavigateToProfiles) {
                    Text("Manage Server Profiles")
                }
            }
        }
    }
}

private fun formatCpuInfo(modelName: String, coresCount: Int): String {
    val cleanModel = modelName.trim()
    val coresText = if (coresCount > 0) "$coresCount ${if (coresCount == 1) "Core" else "Cores"}" else ""
    return when {
        cleanModel.isNotEmpty() && coresText.isNotEmpty() -> "$cleanModel • $coresText"
        cleanModel.isNotEmpty() -> cleanModel
        coresText.isNotEmpty() -> coresText
        else -> ""
    }
}

private fun formatTopCpuProcess(metrics: SystemMetrics): String {
    if (metrics.topCpuProcessName.isBlank()) return "Top CPU: --"
    val userPart = if (metrics.topCpuProcessUser.isNotBlank()) " (${metrics.topCpuProcessUser})" else ""
    return "Top CPU: ${metrics.topCpuProcessName}$userPart • ${"%.1f".format(metrics.topCpuProcessPercent)}%"
}

private fun formatTopRamProcess(metrics: SystemMetrics): String {
    if (metrics.topRamProcessName.isBlank()) return "Top RAM: --"
    val userPart = if (metrics.topRamProcessUser.isNotBlank()) " (${metrics.topRamProcessUser})" else ""
    return "Top RAM: ${metrics.topRamProcessName}$userPart • ${"%.1f".format(metrics.topRamProcessPercent)}%"
}

@Preview(showBackground = true)
@Composable
fun DashboardScreenPreview() {
    ConkyRemoteTheme {
        Surface {
            DashboardContent(
                activeProfile = ServerProfile(
                    id = "preview-1",
                    name = "Demo Production Server",
                    host = "192.168.1.100"
                ),
                metrics = SystemMetrics(
                    cpuUsagePercent = 45.5f,
                    cpuModelName = "Intel Core i7-10700K 3.8 GHz",
                    cpuCoresCount = 16,
                    ramTotalMb = 16384L,
                    ramUsedMb = 7120L,
                    swapTotalMb = 4096L,
                    swapUsedMb = 512L,
                    diskTotalGb = 500.0,
                    diskUsedGb = 210.0,
                    loadAverage1m = 1.15,
                    loadAverage5m = 0.95,
                    loadAverage15m = 0.80,
                    networkRxKbps = 450.2,
                    networkTxKbps = 120.5,
                    uptimeSeconds = 259200L,
                    topCpuProcessName = "mysqld",
                    topCpuProcessUser = "root",
                    topCpuProcessPercent = 42.5,
                    topRamProcessName = "java",
                    topRamProcessUser = "www-data",
                    topRamProcessPercent = 18.2
                ),
                thresholdConfig = ThresholdConfig(),
                isServiceRunning = true,
                onToggleService = {},
                onNavigateToProfiles = {}
            )
        }
    }
}

