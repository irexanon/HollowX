package com.hollow.app.isolation.feature.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hollow.app.BuildConfig
import com.hollow.app.isolation.ui.components.HollowDynamicEmblem

data class ChangelogHighlight(
    val icon: ImageVector,
    val title: String,
    val summary: String
)

object HollowChangelogCatalog {
    val currentHighlights: List<ChangelogHighlight> = listOf(
        ChangelogHighlight(
            icon = Icons.Default.Shield,
            title = "Native Stealth Core (libhollow_core)",
            summary = "Bionic system property overrides, POSIX TZ sync, /proc/net/route & getifaddrs VPN masking with 16KB page alignment."
        ),
        ChangelogHighlight(
            icon = Icons.Default.Fingerprint,
            title = "Independent Model & Device IDs",
            summary = "Spoof Android ID, IMEI, MAC, Serial & Widevine independently without touching your real phone model—or vice versa."
        ),
        ChangelogHighlight(
            icon = Icons.Default.Public,
            title = "32-Country Region & VPN Sync",
            summary = "1-tap Region Spoof toggle matching carrier MCC/MNC, timezone, locale & GPS with your active VPN exit country."
        ),
        ChangelogHighlight(
            icon = Icons.Default.LocationOn,
            title = "Interactive Map & Pre-Launch Guard",
            summary = "Pick exact GPS coordinates on a live map with realistic micro-drift and fail-closed country/proxy guard protection."
        ),
        ChangelogHighlight(
            icon = Icons.Default.Lock,
            title = "IP & DNS Audit + Routing Rules",
            summary = "Audit WebRTC/DNS/exit country leaks and export ready-to-use routing rules inside VPN & Proxy."
        ),
        ChangelogHighlight(
            icon = Icons.Default.VisibilityOff,
            title = "Minimalist Stealth Black UI",
            summary = "Ultra-clean AMOLED black dashboard, crisp white emblem and zero-clutter progressive app configuration."
        )
    )
}

@Composable
fun ChangelogDialog(
    onDismiss: () -> Unit,
    versionName: String = BuildConfig.VERSION_NAME
) {
    val scheme = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.testTag("hollow_changelog_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                HollowDynamicEmblem(size = 34.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "What's New",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "HollowX is ready • v$versionName",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 390.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                HollowChangelogCatalog.currentHighlights.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = scheme.surfaceContainer,
                        border = BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(scheme.surfaceContainerHigh)
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("btn_dismiss_changelog")
            ) {
                Text(
                    text = "Got it",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    )
}
