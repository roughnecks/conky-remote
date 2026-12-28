package space.woodpeckersnest.conkyremote.ui.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import space.woodpeckersnest.conkyremote.data.model.AuthType
import space.woodpeckersnest.conkyremote.data.model.ServerProfile
import java.util.UUID

@Composable
fun ServerProfileDialog(
    initialProfile: ServerProfile? = null,
    onDismiss: () -> Unit,
    onTestConnection: (suspend (ServerProfile) -> Result<Unit>)? = null,
    onSave: (ServerProfile) -> Unit
) {
    val isEditing = initialProfile != null
    val coroutineScope = rememberCoroutineScope()

    var name by remember { mutableStateOf(initialProfile?.name ?: "") }
    var host by remember { mutableStateOf(initialProfile?.host ?: "") }
    var portText by remember { mutableStateOf(initialProfile?.port?.toString() ?: "22") }
    var username by remember { mutableStateOf(initialProfile?.username ?: "root") }
    var authType by remember { mutableStateOf(initialProfile?.authType ?: AuthType.PASSWORD) }
    var passwordOrKey by remember { mutableStateOf(initialProfile?.passwordOrKey ?: "") }
    var pollingIntervalText by remember { mutableStateOf(initialProfile?.pollingIntervalSeconds?.toString() ?: "2") }
    var enabled by remember { mutableStateOf(initialProfile?.enabled ?: true) }

    var isPasswordVisible by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var nameError by remember { mutableStateOf<String?>(null) }
    var hostError by remember { mutableStateOf<String?>(null) }
    var portError by remember { mutableStateOf<String?>(null) }
    var pollingError by remember { mutableStateOf<String?>(null) }

    fun validateAndSave() {
        var isValid = true

        if (name.isBlank()) {
            nameError = "Profile name required"
            isValid = false
        } else {
            nameError = null
        }

        if (host.isBlank()) {
            hostError = "Host / IP required"
            isValid = false
        } else {
            hostError = null
        }

        val portVal = portText.toIntOrNull()
        if (portVal == null || portVal <= 0 || portVal > 65535) {
            portError = "Invalid port (1-65535)"
            isValid = false
        } else {
            portError = null
        }

        val pollingVal = pollingIntervalText.toIntOrNull()
        if (pollingVal == null || pollingVal < 1) {
            pollingError = "Min 1 sec"
            isValid = false
        } else {
            pollingError = null
        }

        if (isValid) {
            val profile = ServerProfile(
                id = initialProfile?.id ?: UUID.randomUUID().toString(),
                name = name.trim(),
                host = host.trim(),
                port = portVal!!,
                username = username.trim(),
                authType = authType,
                passwordOrKey = passwordOrKey,
                pollingIntervalSeconds = pollingVal!!,
                thresholdConfig = initialProfile?.thresholdConfig ?: space.woodpeckersnest.conkyremote.data.model.ThresholdConfig(),
                enabled = enabled
            )

            if (onTestConnection != null) {
                isTesting = true
                errorMessage = null
                coroutineScope.launch {
                    val result = onTestConnection(profile)
                    isTesting = false
                    if (result.isSuccess) {
                        onSave(profile)
                    } else {
                        val msg = result.exceptionOrNull()?.message ?: "Connessione fallita"
                        errorMessage = msg
                    }
                }
            } else {
                onSave(profile)
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isTesting) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = if (isEditing) "Edit Server Profile" else "Add New Server Profile",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (errorMessage != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "❌ Errore di connessione: $errorMessage",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (isTesting) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Testing server connection...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Profile Name
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    placeholder = { Text("e.g. Production Web Server") },
                    isError = nameError != null,
                    supportingText = nameError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Host & Port Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host / IP Address") },
                        placeholder = { Text("192.168.1.100") },
                        isError = hostError != null,
                        supportingText = hostError?.let { { Text(it) } },
                        singleLine = true,
                        modifier = Modifier.weight(1.8f)
                    )

                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = portError != null,
                        supportingText = portError?.let { { Text(it) } },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Username
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("SSH Username") },
                    placeholder = { Text("root") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Auth Type Selector
                Text(
                    text = "Authentication Method",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = authType == AuthType.PASSWORD,
                        onClick = { authType = AuthType.PASSWORD },
                        label = { Text("Password") }
                    )
                    FilterChip(
                        selected = authType == AuthType.KEY,
                        onClick = { authType = AuthType.KEY },
                        label = { Text("SSH Private Key") }
                    )
                }

                // Password or Private Key field
                OutlinedTextField(
                    value = passwordOrKey,
                    onValueChange = { passwordOrKey = it },
                    label = { Text(if (authType == AuthType.PASSWORD) "Password" else "SSH Private Key Content") },
                    placeholder = { Text(if (authType == AuthType.PASSWORD) "••••••••" else "-----BEGIN OPENSSH PRIVATE KEY-----") },
                    visualTransformation = if (!isPasswordVisible) PasswordVisualTransformation() else VisualTransformation.None,
                    trailingIcon = {
                        IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                            Icon(
                                imageVector = if (isPasswordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (isPasswordVisible) "Hide sensitive content" else "Show sensitive content"
                            )
                        }
                    },
                    maxLines = if (authType == AuthType.KEY && isPasswordVisible) 4 else 1,
                    singleLine = authType == AuthType.PASSWORD || !isPasswordVisible,
                    modifier = Modifier.fillMaxWidth()
                )

                // Polling Interval
                OutlinedTextField(
                    value = pollingIntervalText,
                    onValueChange = { pollingIntervalText = it },
                    label = { Text("Polling Interval (seconds)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = pollingError != null,
                    supportingText = pollingError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Background Monitoring Toggle Switch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Background Monitoring for this Server",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Poll metrics and monitor thresholds for this server",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { validateAndSave() },
                enabled = !isTesting
            ) {
                if (isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text("Test & Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isTesting
            ) {
                Text("Cancel")
            }
        }
    )
}

