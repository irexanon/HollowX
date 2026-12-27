package com.hollow.app.isolation.feature.vpn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hollow.app.isolation.model.RegionPreset
import com.hollow.app.isolation.util.CompanionRoutingExporter
import com.hollow.app.isolation.util.CompanionRoutingExporter.RoutingFormat
import com.hollow.app.isolation.util.EnvironmentAuditEngine
import com.hollow.app.isolation.util.EnvironmentAuditEngine.AuditLevel
import com.hollow.app.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.launch

/**
 * Combined M3E modal dialog for:
 *  - Tab 0: Local IP & Environment Audit (dual-stack IPv4/IPv6, geo/ASN/proxy risk, DNS leak, TUN/proxy check)
 *  - Tab 1: Companion Routing Rules Export (Clash / Mihomo, Sing-box, v2rayNG, NekoBox)
 */
@Composable
fun IpAuditAndRoutingDialog(
    initialTab: Int = 0,
    onApplyMatchedRegion: ((RegionPreset) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var isAuditing by remember { mutableStateOf(false) }
    var auditReport by remember { mutableStateOf<EnvironmentAuditEngine.AuditReport?>(null) }
    var syncedRegionId by remember { mutableStateOf<String?>(null) }

    var selectedFormat by remember { mutableStateOf(RoutingFormat.CLASH_MIHOMO) }
    val generatedRules = remember(selectedFormat) {
        CompanionRoutingExporter.generate(selectedFormat)
    }
    val detectedClientPkg = remember(selectedFormat) {
        CompanionRoutingExporter.detectInstalledClientPackage(context, selectedFormat)
    }

    fun triggerAudit() {
        isAuditing = true
        scope.launch {
            auditReport = EnvironmentAuditEngine.runLiveAudit(context)
            isAuditing = false
        }
    }

    LaunchedEffect(Unit) {
        if (activeTab == 0) {
            triggerAudit()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 18.dp)
                .testTag("ip_audit_routing_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (activeTab == 0) "IP & Environment Audit" else "Companion Routing Rules",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Close dialog",
                            tint = scheme.onSurfaceVariant
                        )
                    }
                }

                // Sleek unified 2-segment single-line pill switcher
                Surface(
                    shape = RoundedCornerShape(50),
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val tabs = listOf("IP & DNS" to "tab_ip_audit", "Routing Rules" to "tab_routing_rules")
                        tabs.forEachIndexed { idx, (label, tag) ->
                            val selected = activeTab == idx
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) scheme.primary else Color.Transparent,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        activeTab = idx
                                        if (idx == 0 && auditReport == null && !isAuditing) triggerAudit()
                                    }
                                    .testTag(tag)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeTab == 0) {
                    // Tab 0: IP & Environment Audit
                    if (isAuditing) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                            Text(
                                text = "Probing IPv4/IPv6 exit, ASN risk, DNS & proxy exposure…",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    } else {
                        val rep = auditReport
                        if (rep != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 360.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // Overall status banner
                                val (statusText, statusColor) = when (rep.overallLevel) {
                                    AuditLevel.PASS -> "ENVIRONMENT CLEAN" to Color(0xFF2EA043)
                                    AuditLevel.WARN -> "REVIEW WARNINGS" to Color(0xFFD29922)
                                    AuditLevel.FAIL -> "LEAK / BLOCKED SIGNAL DETECTED" to scheme.error
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = statusColor.copy(alpha = 0.14f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = statusText,
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = statusColor
                                        )
                                        rep.matchedPreset?.let { preset ->
                                            Text(
                                                text = "Match: ${preset.countryIso.uppercase()} (${preset.city})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = scheme.onSurface
                                            )
                                        }
                                    }
                                }

                                rep.matchedPreset?.let { preset ->
                                    if (onApplyMatchedRegion != null) {
                                        val isSynced = syncedRegionId == preset.id
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = scheme.primaryContainer.copy(alpha = 0.55f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Public,
                                                        contentDescription = null,
                                                        tint = scheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Column {
                                                        Text(
                                                            text = "Auto-Match: ${preset.countryIso.uppercase()} • ${preset.city}",
                                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                            color = scheme.onSurface
                                                        )
                                                        Text(
                                                            text = "${preset.timezoneId} • ${preset.localeTag} • ${preset.carrierName}",
                                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                            color = scheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                FilledTonalButton(
                                                    onClick = {
                                                        onApplyMatchedRegion(preset)
                                                        syncedRegionId = preset.id
                                                    },
                                                    shape = RoundedCornerShape(50),
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("btn_sync_matched_region")
                                                ) {
                                                    if (isSynced) {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("Synced")
                                                    } else {
                                                        Text("Sync Apps")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = scheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        rep.checks.forEachIndexed { index, item ->
                                            val dotColor = when (item.level) {
                                                AuditLevel.PASS -> Color(0xFF2EA043)
                                                AuditLevel.WARN -> Color(0xFFD29922)
                                                AuditLevel.FAIL -> scheme.error
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .padding(top = 5.dp)
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(dotColor)
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = item.title,
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = scheme.onSurface
                                                    )
                                                    Text(
                                                        text = item.detail,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = scheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            if (index < rep.checks.lastIndex) {
                                                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Close")
                            }
                            Button(
                                onClick = { triggerAudit() },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rerun_audit_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Re-Audit")
                            }
                        }
                    }
                } else {
                    // Tab 1: Companion Routing Rules Export
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RoutingFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = selectedFormat == fmt,
                                onClick = { selectedFormat = fmt },
                                label = { Text(fmt.label, maxLines = 1) },
                                modifier = Modifier.testTag("routing_format_${fmt.name}")
                            )
                        }
                    }

                    if (detectedClientPkg != null) {
                        Text(
                            text = "Installed client detected: $detectedClientPkg",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = scheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 260.dp)
                    ) {
                        Text(
                            text = generatedRules,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = scheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Close")
                        }
                        Button(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Hollow Routing Rules", generatedRules))
                                Toast.makeText(context, "${selectedFormat.label} rules copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("copy_routing_rules_button")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Rules")
                        }
                    }
                }
            }
        }
    }
}
