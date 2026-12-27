package com.hollow.app.isolation.feature.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.feature.settings.HookDiagnosticsDialog
import com.hollow.app.isolation.feature.vpn.IpAuditAndRoutingDialog
import com.hollow.app.isolation.hook.HollowNativeBridge
import com.hollow.app.isolation.util.EnvironmentAuditEngine
import com.hollow.app.ui.theme.JetBrainsMonoFontFamily
import com.hollow.app.ui.theme.StatusActiveContainer
import com.hollow.app.ui.theme.StatusActiveGreen
import com.hollow.app.ui.theme.StatusWarningAmber
import com.hollow.app.ui.theme.StatusWarningContainer
import kotlinx.coroutines.launch
import com.hollow.app.isolation.ui.components.HollowSectionLabel
import com.hollow.app.isolation.ui.components.LsposedStatusBanner
import com.hollow.app.isolation.ui.navigation.pressScale
import com.hollow.app.isolation.ui.navigation.rememberCountUp
import com.hollow.app.isolation.ui.navigation.staggerIn
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.isolation.util.friendlyPathSummary
import com.hollow.app.ui.theme.StatusActiveContainer
import com.hollow.app.ui.theme.StatusActiveGreen
import com.hollow.app.ui.theme.StatusErrorContainer
import com.hollow.app.ui.theme.StatusErrorRed
import com.hollow.app.ui.theme.StatusWarningAmber
import com.hollow.app.ui.theme.StatusWarningContainer
import kotlinx.coroutines.delay

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onNavigateToAppHider: () -> Unit = {},
    onNavigateToDeviceSpoofer: () -> Unit = {},
    onNavigateToGpsSpoofer: () -> Unit = {},
    onNavigateToTerminal: () -> Unit,
    onNavigateToAudit: () -> Unit,
    onNavigateToVpnProxy: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    val isLsposedActive by viewModel.isLsposedActive.collectAsState()
    val isRootActive by viewModel.isRootActive.collectAsState()
    val isCheckingDiagnostics by viewModel.isCheckingDiagnostics.collectAsState()
    val hiddenOrDisguisedCount by viewModel.hiddenOrDisguisedCount.collectAsState()
    val identitySpoofedCount by viewModel.identitySpoofedCount.collectAsState()
    val locationSpoofedCount by viewModel.locationSpoofedCount.collectAsState()
    val recentLogs by viewModel.recentAuditLogs.collectAsState()
    val rootStatus by viewModel.rootStatus.collectAsState()
    val hookStatus by viewModel.hookStatus.collectAsState()
    val selinuxStatus by viewModel.selinuxStatus.collectAsState()
    val systemMounts by viewModel.systemMounts.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val allApps by viewModel.allInstalledApps.collectAsState()
    val activeServer = settings.activeServer
    val isVpnOn = settings.vpnTunnelEnabled && activeServer != null
    val routedAppsCount = remember(allApps) { allApps.count { it.vpnProxyEnabled } }

    var showDiagnosticsSheet by remember { mutableStateOf(false) }
    var showQuickAuditDialog by remember { mutableStateOf(false) }
    var showCoreDiagnosticsDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isCoreLoaded = remember { HollowNativeBridge.ensureLoaded() }
    var exitIpReport by remember { mutableStateOf<EnvironmentAuditEngine.AuditReport?>(null) }
    var isRefreshingExitIp by remember { mutableStateOf(false) }
    var maskExitIp by remember { mutableStateOf(true) }

    fun refreshExitIp() {
        if (isRefreshingExitIp) return
        isRefreshingExitIp = true
        scope.launch {
            exitIpReport = EnvironmentAuditEngine.runLiveAudit(context)
            isRefreshingExitIp = false
        }
    }

    LaunchedEffect(Unit) {
        refreshExitIp()
    }

    // Immediately re-check Root & LSPosed whenever returning to foreground
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(20_000L)
                viewModel.refreshDiagnostics()
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(top = 4.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "lsposed_banner") {
            LsposedStatusBanner(
                isLsposedActive = isLsposedActive,
                isRootActive = isRootActive,
                isChecking = isCheckingDiagnostics,
                onToggle = { showDiagnosticsSheet = true },
                onRefresh = { viewModel.refreshDiagnostics() },
                isNativeCoreLoaded = isCoreLoaded,
                onOpenCoreHealth = { showCoreDiagnosticsDialog = true },
                modifier = Modifier.staggerIn(0, listState)
            )
        }

        // Sleek Full-Width Privacy-Masked Live Exit IP Bento Card
        item(key = "live_exit_ip_card") {
            val report = exitIpReport
            val geo = report?.snapshot?.geo
            val rawIp = geo?.ip?.ifBlank { report.snapshot.ipv4 }.orEmpty()
            val displayIp = when {
                isRefreshingExitIp && rawIp.isBlank() -> "Checking exit IP..."
                rawIp.isBlank() -> "Offline / Tap refresh"
                maskExitIp -> EnvironmentAuditEngine.maskIpAddress(rawIp)
                else -> rawIp
            }
            val geoParts = listOfNotNull(
                geo?.countryCode?.takeIf { it.isNotBlank() }?.uppercase(),
                geo?.city?.takeIf { it.isNotBlank() },
                geo?.isp?.takeIf { it.isNotBlank() },
                geo?.asn?.takeIf { it.isNotBlank() }
            ).joinToString(" • ")

            val activeSpoofCountry = remember(allApps) {
                allApps.firstOrNull {
                    (it.isIdentitySpoofed || it.spoofLocationEnabled || it.preLaunchGuardEnabled) &&
                        it.spoofNetworkCountryIso.isNotBlank()
                }?.spoofNetworkCountryIso?.uppercase().orEmpty()
            }
            val exitCountry = geo?.countryCode?.uppercase().orEmpty()
            val hasMismatch = exitCountry.length == 2 &&
                activeSpoofCountry.length == 2 &&
                exitCountry != activeSpoofCountry

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = scheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, scheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .staggerIn(1, listState)
                    .testTag("dashboard_exit_ip_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Eyebrow + IP Type Pill + Refresh
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "EXIT IP",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurfaceVariant
                            )
                            if (geo != null && rawIp.isNotBlank()) {
                                val isHosting = geo.isProxyOrHosting
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (isHosting) StatusWarningContainer else StatusActiveContainer
                                ) {
                                    Text(
                                        text = if (isHosting) "VPN / DC" else "Residential",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isHosting) StatusWarningAmber else StatusActiveGreen,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { refreshExitIp() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("btn_refresh_exit_ip")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Exit IP",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Main IP + Privacy Eye Toggle + Crisp Audit Pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = displayIp,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (rawIp.isNotBlank()) {
                                IconButton(
                                    onClick = { maskExitIp = !maskExitIp },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("btn_toggle_mask_exit_ip")
                                ) {
                                    Icon(
                                        imageVector = if (maskExitIp) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (maskExitIp) "Reveal Exit IP" else "Mask Exit IP",
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        FilledTonalButton(
                            onClick = { showQuickAuditDialog = true },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_quick_ip_audit")
                        ) {
                            Text(
                                text = "IP Audit",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (geoParts.isNotBlank()) {
                        Text(
                            text = geoParts,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (hasMismatch) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StatusWarningContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Exit IP is $exitCountry while spoofing $activeSpoofCountry — tap IP Audit to review or sync.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusWarningAmber,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section Label: Modules
        item(key = "section_core_modules") {
            HollowSectionLabel(
                text = "Modules",
                modifier = Modifier.staggerIn(1, listState)
            )
        }

        // Compact HFW 2x2 Bento Row 1: Hide App & Identity
        item(key = "bento_row_1") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .staggerIn(2, listState)
            ) {
                BentoModuleTile(
                    title = "Hide App",
                    metricValue = hiddenOrDisguisedCount,
                    metricFallback = null,
                    subtitle = if (hiddenOrDisguisedCount == 0) "Launcher stealth" else "Apps disguised",
                    accentColor = scheme.primary,
                    icon = Icons.Default.VisibilityOff,
                    onClick = onNavigateToAppHider,
                    testTag = "card_hide_disguise_apps",
                    delayMillis = 40L,
                    modifier = Modifier.weight(1f)
                )

                BentoModuleTile(
                    title = "Identity",
                    metricValue = identitySpoofedCount,
                    metricFallback = null,
                    subtitle = if (identitySpoofedCount == 0) "Hardware spoof" else "Apps isolated",
                    accentColor = scheme.secondary,
                    icon = Icons.Default.Fingerprint,
                    onClick = onNavigateToDeviceSpoofer,
                    testTag = "card_device_spoofer",
                    delayMillis = 90L,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Compact HFW 2x2 Bento Row 2: Virtual GPS & VPN/Proxy
        item(key = "bento_row_2") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .staggerIn(3, listState)
            ) {
                BentoModuleTile(
                    title = "Virtual GPS",
                    metricValue = locationSpoofedCount,
                    metricFallback = null,
                    subtitle = if (locationSpoofedCount == 0) "Mock location" else "Apps teleported",
                    accentColor = scheme.secondary,
                    icon = Icons.Default.GpsFixed,
                    onClick = onNavigateToGpsSpoofer,
                    testTag = "card_gps_spoofer",
                    delayMillis = 140L,
                    modifier = Modifier.weight(1f)
                )

                BentoModuleTile(
                    title = "VPN & Proxy",
                    metricValue = if (isVpnOn) routedAppsCount else 0,
                    metricFallback = if (isVpnOn) "ON" else "OFF",
                    subtitle = when {
                        isVpnOn && activeServer != null && settings.connectWholeDevice ->
                            "[${activeServer.countryCode}] Whole Device"
                        isVpnOn && activeServer != null ->
                            "[${activeServer.countryCode}] $routedAppsCount Routed"
                        activeServer != null ->
                            "${activeServer.protocol.name} • ${activeServer.host}"
                        else ->
                            "Import VLESS / VMess"
                    },
                    accentColor = if (isVpnOn) StatusActiveGreen else scheme.primary,
                    icon = Icons.Default.Public,
                    onClick = onNavigateToVpnProxy,
                    testTag = "dashboard_vpn_card",
                    delayMillis = 190L,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Section Label: Activity
        item(key = "section_audit_logs") {
            HollowSectionLabel(
                text = "Activity",
                modifier = Modifier.staggerIn(4, listState)
            )
        }

        // Compact Logs Action Card
        item(key = "card_activity_log") {
            val interactionSource = remember { MutableInteractionSource() }
            Surface(
                onClick = onNavigateToAudit,
                interactionSource = interactionSource,
                color = scheme.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .staggerIn(5, listState)
                    .pressScale(interactionSource, pressedScale = 0.98f)
                    .testTag("dashboard_activity_log_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(scheme.primaryContainer.copy(alpha = 0.7f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Logs",
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Activity Logs",
                                style = MaterialTheme.typography.titleMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = scheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = "${recentLogs.size} events",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        val latestLog = recentLogs.firstOrNull()
                        val logPreview = remember(latestLog) {
                            if (latestLog == null) {
                                "Live security audit trail is clear"
                            } else {
                                val detail = latestLog.details.trim().ifBlank {
                                    friendlyPathSummary(latestLog.requestedPath)
                                }
                                "${latestLog.appName.ifBlank { latestLog.packageName }} • $detail"
                            }
                        }
                        Text(
                            text = logPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Open Logs",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (showQuickAuditDialog) {
        IpAuditAndRoutingDialog(
            initialTab = 0,
            onApplyMatchedRegion = { preset ->
                viewModel.applyMatchedRegionPreset(preset)
            },
            onDismiss = { showQuickAuditDialog = false }
        )
    }

    if (showCoreDiagnosticsDialog) {
        val protectedCount = remember(allApps) {
            allApps.count {
                it.isIdentitySpoofed || it.spoofLocationEnabled || it.vpnProxyEnabled || it.preLaunchGuardEnabled || it.isHiddenOrDisguised
            }
        }
        HookDiagnosticsDialog(
            configuredAppCount = protectedCount,
            onDismiss = { showCoreDiagnosticsDialog = false }
        )
    }

    if (showDiagnosticsSheet) {
        LsposedDiagnosticsBottomSheet(
            isLsposedActive = isLsposedActive,
            isRootActive = isRootActive,
            rootStatus = rootStatus,
            hookStatusSummary = hookStatus.summary,
            hookVersion = hookStatus.hookVersion,
            selinuxStatus = selinuxStatus,
            mountCount = systemMounts.size,
            onTestRoot = { viewModel.testRootAccess() },
            onRefresh = { viewModel.refreshDiagnostics() },
            onOpenMounts = onNavigateToTerminal,
            onDismiss = { showDiagnosticsSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LsposedDiagnosticsBottomSheet(
    isLsposedActive: Boolean,
    isRootActive: Boolean,
    rootStatus: String,
    hookStatusSummary: String,
    hookVersion: Int,
    selinuxStatus: String,
    mountCount: Int,
    onTestRoot: () -> Unit,
    onRefresh: () -> Unit,
    onOpenMounts: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isFullyActive = isLsposedActive && isRootActive
    val isPartialActive = isLsposedActive || isRootActive

    val headerIcon = when {
        isFullyActive -> Icons.Default.CheckCircle
        isPartialActive -> Icons.Default.Warning
        else -> Icons.Default.ErrorOutline
    }
    val headerIconTint = when {
        isFullyActive -> StatusActiveGreen
        isPartialActive -> StatusWarningAmber
        else -> StatusErrorRed
    }
    val headerIconBg = when {
        isFullyActive -> StatusActiveContainer
        isPartialActive -> StatusWarningContainer
        else -> StatusErrorContainer
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(headerIconBg)
                ) {
                    Icon(
                        imageVector = headerIcon,
                        contentDescription = null,
                        tint = headerIconTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isFullyActive -> "Root & LSPosed Active"
                            isRootActive && !isLsposedActive -> "LSPosed Module Inactive"
                            !isRootActive && isLsposedActive -> "Root Access Missing"
                            else -> "Root & LSPosed Inactive"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface
                    )
                    Text(
                        text = when {
                            isFullyActive -> "All hooks & root privileges verified"
                            isRootActive && !isLsposedActive -> "Enable Hollow in LSPosed Manager & reboot"
                            !isRootActive && isLsposedActive -> "Grant Superuser access in Magisk / KernelSU"
                            else -> "Activate Root & enable Hollow in LSPosed"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = headerIconTint
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Diagnostics",
                        tint = scheme.onSurfaceVariant
                    )
                }
            }

            // Diagnostic Card 1: Root & SU
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isRootActive) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (isRootActive) StatusActiveGreen else StatusErrorRed,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isRootActive) "ROOT ACTIVE" else "ROOT NOT ACTIVE",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isRootActive) StatusActiveGreen else StatusErrorRed
                            )
                        }
                        Button(
                            onClick = onTestRoot,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = "Request Root",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = rootStatus,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface
                    )
                    if (!isRootActive) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Tap 'Request Root' or enable Superuser for Hollow in Magisk / KernelSU / APatch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Diagnostic Card 2: LSPosed Module Status
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isLsposedActive) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = if (isLsposedActive) StatusActiveGreen else StatusErrorRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isLsposedActive) "LSPOSED MODULE ACTIVE" else "LSPOSED MODULE NOT ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isLsposedActive) StatusActiveGreen else StatusErrorRed
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = hookStatusSummary,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isLsposedActive) {
                            "Module Spec v$hookVersion • IPC & SharedPreferences Bridge Active"
                        } else {
                            "How to activate: Open LSPosed Manager → Modules → Enable 'Hollow' → Select System Framework & target apps → Reboot."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }

            // Diagnostic Card 3: SELinux & Mounts
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SYSTEM NAMESPACES",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "SELinux: $selinuxStatus • $mountCount Mounts",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onOpenMounts()
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = scheme.surfaceContainerHigh,
                                contentColor = scheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = "Inspect",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * HFW-inspired compact Bento Stat Tile:
 * Compact height, crisp corner watermark icon, smooth animated count-up primary metric, and 1-line subtitle.
 */
@Composable
private fun BentoModuleTile(
    title: String,
    metricValue: Int,
    metricFallback: String?,
    subtitle: String,
    accentColor: Color,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String,
    delayMillis: Long = 0L,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val counted = rememberCountUp(target = metricValue, animateFromZero = true, startDelayMillis = delayMillis)

    Surface(
        onClick = onClick,
        interactionSource = source,
        shape = RoundedCornerShape(22.dp),
        color = scheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .pressScale(source, pressedScale = 0.96f)
            .testTag(testTag)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            // Subtle HFW watermark icon tucked into top-right corner
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor.copy(alpha = 0.08f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 12.dp, y = 14.dp)
                    .size(70.dp)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(accentColor.copy(alpha = 0.14f))
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (metricFallback != null) {
                    AnimatedContent(
                        targetState = metricFallback,
                        transitionSpec = {
                            (fadeIn() + scaleIn(initialScale = 0.9f)).togetherWith(fadeOut())
                        },
                        label = "vpn_metric_$testTag"
                    ) { label ->
                        Text(
                            text = label,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            maxLines = 1
                        )
                    }
                } else {
                    Text(
                        text = counted.toString(),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        maxLines = 1
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
