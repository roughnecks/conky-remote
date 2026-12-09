package space.woodpeckersnest.conkyremote.ui.cpugraph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import space.woodpeckersnest.conkyremote.data.model.CpuDataPoint
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import space.woodpeckersnest.conkyremote.ui.theme.ConkyAccent
import space.woodpeckersnest.conkyremote.ui.theme.ConkyRemoteTheme
import space.woodpeckersnest.conkyremote.ui.theme.StatusCritical
import space.woodpeckersnest.conkyremote.ui.theme.StatusNormal
import space.woodpeckersnest.conkyremote.ui.viewmodel.AppViewModelFactory
import space.woodpeckersnest.conkyremote.ui.viewmodel.CpuGraphViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CpuGraphScreen(
    viewModel: CpuGraphViewModel = viewModel(
        factory = AppViewModelFactory.getInstance(LocalContext.current.applicationContext)
    )
) {
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val selectedProfile by viewModel.selectedProfile.collectAsStateWithLifecycle()
    val isRecording by viewModel.isRecording.collectAsStateWithLifecycle()
    val recordingProfile by viewModel.recordingProfile.collectAsStateWithLifecycle()
    val recordingStartTime by viewModel.recordingStartTime.collectAsStateWithLifecycle()
    val dataPoints by viewModel.dataPoints.collectAsStateWithLifecycle()
    val averageCpuPercent by viewModel.averageCpuPercent.collectAsStateWithLifecycle()
    val maxCpuPercent by viewModel.maxCpuPercent.collectAsStateWithLifecycle()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(isRecording) {
        while (isRecording) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }

    val elapsedSeconds = if (isRecording && recordingStartTime != null) {
        ((now - recordingStartTime!!) / 1000L).coerceAtLeast(0L)
    } else {
        dataPoints.lastOrNull()?.elapsedSeconds ?: 0L
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ShowChart,
                            contentDescription = null,
                            tint = ConkyAccent
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "CPU Graph",
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    if (dataPoints.isNotEmpty()) {
                        IconButton(onClick = { viewModel.clearChart() }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Clear Chart",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Control Bar
            TopControlBar(
                profiles = profiles,
                selectedProfile = selectedProfile,
                isRecording = isRecording,
                onSelectProfile = { viewModel.selectProfileForRecording(it) },
                onStartRecording = { profile -> viewModel.startRecording(profile) },
                onStopRecording = { viewModel.stopRecording() }
            )

            // Canvas Line Chart Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Real-time CPU Usage (%)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        if (isRecording) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(StatusNormal)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "LIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusNormal,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        CpuCanvasChart(
                            dataPoints = dataPoints,
                            isRecording = isRecording,
                            elapsedSeconds = elapsedSeconds
                        )
                    }
                }
            }

            // Bottom Summary Stats Card
            BottomSummaryStatsCard(
                isRecording = isRecording,
                recordingProfile = recordingProfile,
                elapsedSeconds = elapsedSeconds,
                averageCpuPercent = averageCpuPercent,
                maxCpuPercent = maxCpuPercent
            )
        }
    }
}

@Composable
private fun TopControlBar(
    profiles: List<ServerProfile>,
    selectedProfile: ServerProfile?,
    isRecording: Boolean,
    onSelectProfile: (ServerProfile) -> Unit,
    onStartRecording: (ServerProfile) -> Unit,
    onStopRecording: () -> Unit
) {
    var dropdownExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Server Profile Dropdown
            Box {
                OutlinedButton(
                    onClick = { dropdownExpanded = true },
                    shape = RoundedCornerShape(12.dp),
                    enabled = profiles.isNotEmpty()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = selectedProfile?.name ?: if (profiles.isEmpty()) "No Server" else "Select Server",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Expand menu"
                    )
                }

                DropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false }
                ) {
                    profiles.forEach { profile ->
                        DropdownMenuItem(
                            text = { Text(profile.name) },
                            onClick = {
                                onSelectProfile(profile)
                                dropdownExpanded = false
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Dns,
                                    contentDescription = null
                                )
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Start / Stop Recording Toggle Button
            if (!isRecording) {
                Button(
                    onClick = {
                        val profileToRecord = selectedProfile ?: profiles.firstOrNull()
                        if (profileToRecord != null) {
                            onStartRecording(profileToRecord)
                        }
                    },
                    enabled = selectedProfile != null || profiles.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusNormal,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Start Recording", fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onStopRecording,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusCritical,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Stop Recording", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CpuCanvasChart(
    dataPoints: List<CpuDataPoint>,
    isRecording: Boolean,
    elapsedSeconds: Long
) {
    val textMeasurer = rememberTextMeasurer()
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val chartColor = ConkyAccent

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val leftPadding = 48.dp.toPx()
            val rightPadding = 16.dp.toPx()
            val paddingTop = 16.dp.toPx()
            val paddingBottom = 28.dp.toPx()

            val chartWidth = size.width - leftPadding - rightPadding
            val chartHeight = size.height - paddingTop - paddingBottom
            val chartBottom = size.height - paddingBottom

            if (chartWidth <= 0 || chartHeight <= 0) return@Canvas

            // 1. Draw Y-Axis Grid lines & Labels (0%, 25%, 50%, 75%, 100%)
            val ySteps = listOf(1.0f, 0.75f, 0.50f, 0.25f, 0.0f)
            ySteps.forEach { ratio ->
                val y = paddingTop + (1.0f - ratio) * chartHeight
                drawLine(
                    color = gridColor,
                    start = Offset(leftPadding, y),
                    end = Offset(size.width - rightPadding, y),
                    strokeWidth = 1.dp.toPx()
                )

                val label = "${(ratio * 100).toInt()}%"
                val textLayoutResult = textMeasurer.measure(
                    text = label,
                    style = TextStyle(color = textColor, fontSize = 10.sp)
                )
                drawText(
                    textMeasurer = textMeasurer,
                    text = label,
                    style = TextStyle(color = textColor, fontSize = 10.sp),
                    topLeft = Offset(
                        x = leftPadding - textLayoutResult.size.width - 6.dp.toPx(),
                        y = y - textLayoutResult.size.height / 2f
                    )
                )
            }

            // 2. Draw X-Axis Baseline & Labels
            drawLine(
                color = gridColor,
                start = Offset(leftPadding, chartBottom),
                end = Offset(size.width - rightPadding, chartBottom),
                strokeWidth = 1.5.dp.toPx()
            )

            val maxElapsed = dataPoints.lastOrNull()?.elapsedSeconds?.coerceAtLeast(1L) ?: elapsedSeconds.coerceAtLeast(1L)
            val startLabel = "0s"
            val endLabel = formatElapsedDuration(maxElapsed)

            drawText(
                textMeasurer = textMeasurer,
                text = startLabel,
                style = TextStyle(color = textColor, fontSize = 10.sp),
                topLeft = Offset(leftPadding, chartBottom + 6.dp.toPx())
            )

            val endLayout = textMeasurer.measure(
                text = endLabel,
                style = TextStyle(color = textColor, fontSize = 10.sp)
            )
            drawText(
                textMeasurer = textMeasurer,
                text = endLabel,
                style = TextStyle(color = textColor, fontSize = 10.sp),
                topLeft = Offset(
                    x = size.width - rightPadding - endLayout.size.width,
                    y = chartBottom + 6.dp.toPx()
                )
            )

            if (maxElapsed > 10) {
                val midLabel = formatElapsedDuration(maxElapsed / 2)
                val midLayout = textMeasurer.measure(
                    text = midLabel,
                    style = TextStyle(color = textColor, fontSize = 10.sp)
                )
                drawText(
                    textMeasurer = textMeasurer,
                    text = midLabel,
                    style = TextStyle(color = textColor, fontSize = 10.sp),
                    topLeft = Offset(
                        x = leftPadding + chartWidth / 2f - midLayout.size.width / 2f,
                        y = chartBottom + 6.dp.toPx()
                    )
                )
            }

            // 3. Render Data Points / Smooth Line Curve & Gradient
            if (dataPoints.isNotEmpty()) {
                val mappedPoints = dataPoints.map { point ->
                    val xRatio = (point.elapsedSeconds.toFloat() / maxElapsed.toFloat()).coerceIn(0f, 1f)
                    val yRatio = (point.cpuPercent.toFloat() / 100f).coerceIn(0f, 1f)

                    val x = leftPadding + xRatio * chartWidth
                    val y = chartBottom - yRatio * chartHeight
                    Offset(x, y)
                }

                if (mappedPoints.size == 1) {
                    drawCircle(
                        color = chartColor,
                        radius = 6.dp.toPx(),
                        center = mappedPoints.first()
                    )
                } else {
                    val linePath = Path()
                    val fillPath = Path()

                    val firstPoint = mappedPoints.first()
                    linePath.moveTo(firstPoint.x, firstPoint.y)
                    fillPath.moveTo(firstPoint.x, chartBottom)
                    fillPath.lineTo(firstPoint.x, firstPoint.y)

                    for (i in 0 until mappedPoints.size - 1) {
                        val p1 = mappedPoints[i]
                        val p2 = mappedPoints[i + 1]
                        val cx1 = (p1.x + p2.x) / 2f
                        val cy1 = p1.y
                        val cx2 = (p1.x + p2.x) / 2f
                        val cy2 = p2.y

                        linePath.cubicTo(cx1, cy1, cx2, cy2, p2.x, p2.y)
                        fillPath.cubicTo(cx1, cy1, cx2, cy2, p2.x, p2.y)
                    }

                    val lastPoint = mappedPoints.last()
                    fillPath.lineTo(lastPoint.x, chartBottom)
                    fillPath.close()

                    // Draw Gradient Fill
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                chartColor.copy(alpha = 0.35f),
                                chartColor.copy(alpha = 0.02f)
                            ),
                            startY = paddingTop,
                            endY = chartBottom
                        )
                    )

                    // Draw Line Curve
                    drawPath(
                        path = linePath,
                        color = chartColor,
                        style = Stroke(
                            width = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    // Draw current / latest data point dot
                    drawCircle(
                        color = chartColor,
                        radius = 5.dp.toPx(),
                        center = lastPoint
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 2.dp.toPx(),
                        center = lastPoint
                    )
                }
            }
        }

        if (dataPoints.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isRecording) {
                        "Waiting for initial CPU metrics..."
                    } else {
                        "No CPU data recorded.\nSelect a server profile and tap 'Start Recording'."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun BottomSummaryStatsCard(
    isRecording: Boolean,
    recordingProfile: ServerProfile?,
    elapsedSeconds: Long,
    averageCpuPercent: Double,
    maxCpuPercent: Double
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Active recording badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            if (isRecording) StatusNormal.copy(alpha = 0.15f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isRecording) StatusNormal else MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isRecording) {
                            "Recording: ${recordingProfile?.name ?: "Server"}"
                        } else {
                            "Idle"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isRecording) StatusNormal else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Elapsed Duration badge
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = formatElapsedDuration(elapsedSeconds),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Average CPU Usage Stat
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Average CPU",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f%%", averageCpuPercent),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Peak CPU Usage Stat
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Peak CPU",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f%%", maxCpuPercent),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatElapsedDuration(seconds: Long): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@Preview(showBackground = true)
@Composable
fun CpuGraphScreenPreview() {
    ConkyRemoteTheme {
        Surface {
            CpuGraphScreen()
        }
    }
}
