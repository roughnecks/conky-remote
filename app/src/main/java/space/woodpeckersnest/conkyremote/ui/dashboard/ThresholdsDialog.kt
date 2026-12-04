package space.woodpeckersnest.conkyremote.ui.dashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import space.woodpeckersnest.conkyremote.data.model.ThresholdConfig

@Composable
fun ThresholdsDialog(
    initialConfig: ThresholdConfig,
    profileName: String? = null,
    onDismiss: () -> Unit,
    onSave: (ThresholdConfig) -> Unit
) {
    var cpuThreshold by remember { mutableFloatStateOf(initialConfig.cpuWarningPercent) }
    var ramThreshold by remember { mutableFloatStateOf(initialConfig.ramWarningPercent) }
    var diskThreshold by remember { mutableFloatStateOf(initialConfig.diskWarningPercent) }

    val titleText = if (!profileName.isNullOrBlank()) {
        "Threshold Settings • $profileName"
    } else {
        "Threshold Warning Settings"
    }

    val descriptionText = if (!profileName.isNullOrBlank()) {
        "Set system metric usage percentages for '$profileName' that trigger warning indicators on the dashboard and send Android notification alerts."
    } else {
        "Set system metric usage percentages that trigger warning indicators on the dashboard and send Android notification alerts."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    text = descriptionText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                // CPU Threshold
                ThresholdSliderItem(
                    label = "CPU Warning Threshold",
                    value = cpuThreshold,
                    onValueChange = { cpuThreshold = it }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // RAM Threshold
                ThresholdSliderItem(
                    label = "RAM Warning Threshold",
                    value = ramThreshold,
                    onValueChange = { ramThreshold = it }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Disk Threshold
                ThresholdSliderItem(
                    label = "Disk Warning Threshold",
                    value = diskThreshold,
                    onValueChange = { diskThreshold = it }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        ThresholdConfig(
                            cpuWarningPercent = cpuThreshold,
                            ramWarningPercent = ramThreshold,
                            diskWarningPercent = diskThreshold
                        )
                    )
                }
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                OutlinedButton(
                    onClick = {
                        cpuThreshold = 80.0f
                        ramThreshold = 75.0f
                        diskThreshold = 75.0f
                    }
                ) {
                    Text("Reset")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
private fun ThresholdSliderItem(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${value.toInt()}%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 50f..95f,
            steps = 44
        )
    }
}
