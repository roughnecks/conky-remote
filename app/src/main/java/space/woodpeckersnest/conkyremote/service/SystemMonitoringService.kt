package space.woodpeckersnest.conkyremote.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import space.woodpeckersnest.conkyremote.MainActivity
import space.woodpeckersnest.conkyremote.R
import space.woodpeckersnest.conkyremote.data.model.LogCategory
import space.woodpeckersnest.conkyremote.data.model.LogLevel
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.data.model.SystemMetrics
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepository
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepositoryImpl
import space.woodpeckersnest.conkyremote.data.repository.ServerRepository
import space.woodpeckersnest.conkyremote.data.repository.ServerRepositoryImpl
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
class SystemMonitoringService : Service() {

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    private lateinit var repository: ServerRepository
    private lateinit var logRepository: AppLogRepository
    private lateinit var notificationManager: NotificationManager
    private var isMonitoringStarted = false
    private val alertTracker = ThresholdAlertTracker()

    companion object {
        private const val TAG = "SystemMonitoringService"
        const val CHANNEL_ID = "conky_remote_service_channel"
        const val ALERT_CHANNEL_ID = "conky_remote_alert_channel"
        const val NOTIFICATION_ID = 1001
        const val NOTIFICATION_ID_CPU_ALERT = 2001
        const val NOTIFICATION_ID_RAM_ALERT = 2002
        const val NOTIFICATION_ID_DISK_ALERT = 2003

        const val ACTION_START_SERVICE = "space.woodpeckersnest.conkyremote.action.START_SERVICE"
        const val ACTION_STOP_SERVICE = "space.woodpeckersnest.conkyremote.action.STOP_SERVICE"

        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

        fun startService(context: Context) {
            val intent = Intent(context, SystemMonitoringService::class.java).apply {
                action = ACTION_START_SERVICE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopService(context: Context) {
            val intent = Intent(context, SystemMonitoringService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun formatNotificationInfo(
            profiles: List<ServerProfile>,
            activeProfileId: String?,
            metricsMap: Map<String, SystemMetrics>
        ): Triple<String, String, Boolean> {
            val enabledProfiles = profiles.filter { it.enabled }
            if (enabledProfiles.isEmpty()) {
                return Triple("Conky Remote", "No active server selected", false)
            }

            val serverCount = enabledProfiles.size
            val activeProfile = enabledProfiles.firstOrNull { it.id == activeProfileId } ?: enabledProfiles.first()
            val activeMetrics = metricsMap[activeProfile.id]

            var anyWarning = false
            val warningList = mutableListOf<String>()

            enabledProfiles.forEach { profile ->
                val m = metricsMap[profile.id]
                if (m != null && m.isConnected) {
                    val tc = profile.thresholdConfig
                    if (m.cpuUsagePercent >= tc.cpuWarningPercent) {
                        anyWarning = true
                        warningList.add("High CPU")
                    }
                    if (m.ramUsagePercent >= tc.ramWarningPercent) {
                        anyWarning = true
                        warningList.add("High RAM")
                    }
                    if (m.diskUsagePercent >= tc.diskWarningPercent) {
                        anyWarning = true
                        warningList.add("High Disk")
                    }
                }
            }

            val serverCountText = if (serverCount == 1) "1 Enabled Server Monitored" else "$serverCount Enabled Server(s) Monitored"
            val titlePrefix = if (anyWarning) "⚠️ " else ""
            val title = "${titlePrefix}Conky Remote • $serverCountText"

            val content = if (activeMetrics == null || !activeMetrics.isConnected) {
                "Connecting to server..."
            } else {
                val cpuPct = activeMetrics.cpuUsagePercent.roundToInt()
                val ramPct = activeMetrics.ramUsagePercent.roundToInt()
                val diskPct = activeMetrics.diskUsagePercent.roundToInt()

                val warningSuffix = if (warningList.isNotEmpty()) " [⚠️ ${warningList.distinct().joinToString(", ")}]" else ""

                if (serverCount > 1) {
                    "${activeProfile.name}: CPU $cpuPct% RAM $ramPct%$warningSuffix"
                } else {
                    "CPU: $cpuPct% | RAM: $ramPct% | Disk: $diskPct%$warningSuffix"
                }
            }

            return Triple(title, content, anyWarning)
        }

        fun formatNotificationInfo(
            profile: ServerProfile?,
            metrics: SystemMetrics?,
            thresholdConfig: ThresholdConfig
        ): Triple<String, String, Boolean> {
            if (profile == null || !profile.enabled) {
                return Triple("Conky Remote", "No active server selected", false)
            }
            if (metrics == null) {
                return Triple("Conky Remote • ${profile.name}", "Connecting to server...", false)
            }

            val cpuPct = metrics.cpuUsagePercent.roundToInt()
            val ramPct = metrics.ramUsagePercent.roundToInt()
            val diskPct = metrics.diskUsagePercent.roundToInt()

            val cpuWarning = metrics.cpuUsagePercent >= thresholdConfig.cpuWarningPercent
            val ramWarning = metrics.ramUsagePercent >= thresholdConfig.ramWarningPercent
            val diskWarning = metrics.diskUsagePercent >= thresholdConfig.diskWarningPercent
            val hasWarning = cpuWarning || ramWarning || diskWarning

            val title = if (hasWarning) {
                "⚠️ Conky Remote • ${profile.name}"
            } else {
                "Conky Remote • ${profile.name}"
            }

            val warningList = mutableListOf<String>()
            if (cpuWarning) warningList.add("High CPU")
            if (ramWarning) warningList.add("High RAM")
            if (diskWarning) warningList.add("High Disk")

            val warningSuffix = if (warningList.isNotEmpty()) " [⚠️ ${warningList.joinToString(", ")}]" else ""
            val content = "CPU: $cpuPct% | RAM: $ramPct% | Disk: $diskPct%$warningSuffix"

            return Triple(title, content, hasWarning)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate")
        repository = ServerRepositoryImpl.getInstance(applicationContext)
        logRepository = AppLogRepositoryImpl.getInstance(applicationContext)
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand action=${intent?.action}")
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopMonitoringService()
                return START_NOT_STICKY
            }
            ACTION_START_SERVICE, null -> {
                startForegroundWithInitialNotification()
                if (!isMonitoringStarted) {
                    startMonitoring()
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Conky Remote Monitoring",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Ongoing notification for background system monitoring"
                setShowBadge(false)
            }

            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "Conky Remote Threshold Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Real-time alert notifications for system threshold warnings"
                enableVibration(true)
                setShowBadge(true)
            }

            notificationManager.createNotificationChannel(serviceChannel)
            notificationManager.createNotificationChannel(alertChannel)
        }
    }

    private fun startForegroundWithInitialNotification() {
        val initialNotification = buildNotification(
            title = "Conky Remote",
            contentText = "Initializing background system monitoring...",
            hasWarning = false
        )
        try {
            val foregroundServiceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                initialNotification,
                foregroundServiceType
            )
            _isServiceRunning.value = true
            logRepository.logAsync(
                LogLevel.INFO,
                LogCategory.ALERT,
                "System Monitoring Service started",
                "Foreground monitoring service initialized"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error starting foreground service", e)
        }
    }

    private fun startMonitoring() {
        isMonitoringStarted = true
        _isServiceRunning.value = true

        serviceScope.launch {
            combine(
                repository.getProfiles(),
                repository.getActiveProfileId(),
                repository.getAllActiveMetricsFlow()
            ) { profiles, activeId, metricsMap ->
                Triple(profiles, activeId, metricsMap)
            }.collect { (profiles, activeId, metricsMap) ->
                updateNotification(profiles, activeId, metricsMap)

                profiles.filter { it.enabled }.forEach { profile ->
                    val metrics = metricsMap[profile.id]
                    val alerts = alertTracker.evaluate(profile, metrics, profile.thresholdConfig)
                    alerts.forEach { alert ->
                        sendAlertNotification(alert, profile.id)
                    }
                }
            }
        }
    }

    private fun updateNotification(
        profiles: List<ServerProfile>,
        activeId: String?,
        metricsMap: Map<String, SystemMetrics>
    ) {
        val (title, content, hasWarning) = formatNotificationInfo(profiles, activeId, metricsMap)
        val notification = buildNotification(title, content, hasWarning)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun sendAlertNotification(alert: AlertTrigger, profileId: String) {
        val notificationId = getAlertNotificationId(alert.type, profileId)

        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(alert.title)
            .setContentText(alert.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.message))
            .setContentIntent(createPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(notificationId, notification)

        if (alert.type == MetricType.DISCONNECTION) {
            logRepository.logAsync(
                LogLevel.ERROR,
                LogCategory.SSH,
                alert.logMessage,
                alert.logDetails
            )
        } else {
            logRepository.logAsync(
                LogLevel.WARNING,
                LogCategory.ALERT,
                "Threshold alert: ${alert.title}",
                alert.message
            )
        }
    }

    private fun getAlertNotificationId(alertType: MetricType, profileId: String): Int {
        val base = when (alertType) {
            MetricType.CPU -> 20000
            MetricType.RAM -> 30000
            MetricType.DISK -> 40000
            MetricType.DISCONNECTION -> 50000
        }
        return base + (profileId.hashCode() and 0x1FFF)
    }

    private fun buildNotification(title: String, contentText: String, hasWarning: Boolean) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setContentIntent(createPendingIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (hasWarning) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_LOW)
            .build()

    private fun createPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun stopMonitoringService() {
        Log.d(TAG, "stopMonitoringService")
        isMonitoringStarted = false
        _isServiceRunning.value = false
        alertTracker.reset()
        logRepository.logAsync(
            LogLevel.INFO,
            LogCategory.ALERT,
            "System Monitoring Service stopped",
            "Foreground monitoring service terminated"
        )
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "onDestroy")
        isMonitoringStarted = false
        _isServiceRunning.value = false
        alertTracker.reset()
        serviceJob.cancel()
    }
}
