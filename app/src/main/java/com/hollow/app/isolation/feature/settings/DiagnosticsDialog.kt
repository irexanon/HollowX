package com.hollow.app.isolation.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hollow.app.isolation.util.HookHealthDiagnostics
import com.hollow.app.isolation.util.HookHealthDiagnostics.FrameworkRuntimeInfo
import com.hollow.app.isolation.util.HookHealthDiagnostics.GroupHealthState
import com.hollow.app.isolation.util.HookHealthDiagnostics.GroupTelemetry
import com.hollow.app.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Modal diagnostics inspector showing LSPosed / libxposed framework health,
 * updater signing-cert pinning status, per-group hook telemetry, and 1-tap
 * Zero-PII diagnostic bundle export.
 */
@Composable
fun HookDiagnosticsDialog(
    configuredAppCount: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var isLoading by remember { mutableStateOf(true) }
    var runtimeInfo by remember { mutableStateOf<FrameworkRuntimeInfo?>(null) }
    var groups by remember { mutableStateOf<List<GroupTelemetry>>(emptyList()) }
    var copiedReport by remember { mutableStateOf(false) }

    fun refreshDiagnostics() {
        scope.launch {
            isLoading = true
            val info = withContext(Dispatchers.IO) {
                HookHealthDiagnostics.collectRuntimeInfo(context)
            }
            runtimeInfo = info
            groups = HookHealthDiagnostics.snapshotGroups(info.isHookActive)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        refreshDiagnostics()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .testTag("hook_diagnostics_dialog")
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hook Health & Diagnostics",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "Runtime bridge, updater pinning & Zero-PII export",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = { refreshDiagnostics() },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_refresh_diagnostics")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Diagnostics",
                            tint = scheme.primary
                        )
                    }
                }

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                if (isLoading || runtimeInfo == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    val info = runtimeInfo!!
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Framework & Security Overview Card
                        Card(
                            colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Framework & Updater Integrity",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.primary
                                )
                                DiagnosticKeyValueRow("Bridge Status", info.statusSummary)
                                DiagnosticKeyValueRow(
                                    "Framework API",
                                    if (info.libxposedApiDetected) {
                                        "Modern libxposed (API 100+)"
                                    } else {
                                        "LSPosed / Xposed API ${info.xposedBridgeVersion.takeIf { it > 0 } ?: 82}"
                                    }
                                )
                                DiagnosticKeyValueRow(
                                    "Updater Signing Pin",
                                    if (info.updaterCertPinningReady) "Active (SHA-256 self-match + multi-mirror)" else "Unavailable"
                                )
                                DiagnosticKeyValueRow(
                                    "Native C++ Engine",
                                    if (info.nativeEngineLoaded) "libhollow_native.so loaded (ABI v${info.nativeEngineAbiVersion})" else "Standby (Java/Kotlin hooks active)"
                                )
                                DiagnosticKeyValueRow(
                                    "Root & Provider IPC",
                                    "Root: ${if (info.rootAvailable) "Yes" else "No"} • IPC: ${if (info.isProviderAlive) "Alive" else "Standby"}"
                                )
                                DiagnosticKeyValueRow("Protected Apps", "$configuredAppCount configured")
                            }
                        }

                        // Per-Group Hook Health List
                        Text(
                            text = "Hook Groups",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        groups.forEach { g ->
                            val (badgeColor, icon) = when (g.state) {
                                GroupHealthState.HEALTHY -> scheme.primary to Icons.Default.CheckCircle
                                GroupHealthState.PARTIAL -> scheme.tertiary to Icons.Default.Warning
                                GroupHealthState.DEGRADED -> scheme.error to Icons.Default.Warning
                                GroupHealthState.STANDBY -> scheme.onSurfaceVariant to Icons.Default.Info
                            }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(badgeColor.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = g.state.name,
                                            tint = badgeColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = g.group.displayName,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = scheme.onSurface
                                            )
                                            Text(
                                                text = g.state.name,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = badgeColor
                                            )
                                        }
                                        Text(
                                            text = g.group.scopeSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                        if (g.appliedCount > 0 || g.failedCount > 0) {
                                            Text(
                                                text = "Applied: ${g.appliedCount} • Failed: ${g.failedCount}" +
                                                    if (g.lastError.isNotBlank()) " • ${g.lastError}" else "",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                color = scheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("btn_close_diagnostics")
                    ) {
                        Text("Close")
                    }
                    Button(
                        onClick = {
                            val info = runtimeInfo ?: return@Button
                            val report = HookHealthDiagnostics.buildZeroPiiDiagnosticReport(
                                runtime = info,
                                groups = groups,
                                configuredAppCount = configuredAppCount
                            )
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("HollowX Zero-PII Diagnostics", report))
                            copiedReport = true
                            Toast.makeText(
                                context,
                                "Zero-PII diagnostic report copied",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        enabled = runtimeInfo != null,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1.4f)
                            .minimumInteractiveComponentSize()
                            .testTag("btn_copy_zero_pii_diagnostics")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (copiedReport) "Copied!" else "Copy Zero-PII Report")
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticKeyValueRow(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = scheme.onSurface
        )
    }
}
