package com.hollow.app.isolation.feature.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hollow.app.BuildConfig
import com.hollow.app.isolation.ui.components.HollowDynamicEmblem
import com.hollow.app.isolation.util.ChangelogHighlightItem
import com.hollow.app.isolation.util.ChangelogIconKind
import com.hollow.app.isolation.util.DynamicChangelogState
import com.hollow.app.isolation.util.GithubReleaseChangelog

data class ChangelogHighlight(
    val icon: ImageVector,
    val title: String,
    val summary: String
)

internal fun ChangelogIconKind.toImageVector(): ImageVector = when (this) {
    ChangelogIconKind.IDENTITY -> Icons.Default.Fingerprint
    ChangelogIconKind.REGION -> Icons.Default.Public
    ChangelogIconKind.LOCATION -> Icons.Default.LocationOn
    ChangelogIconKind.SHIELD -> Icons.Default.Shield
    ChangelogIconKind.LOCK -> Icons.Default.Lock
    ChangelogIconKind.INFO -> Icons.Default.Info
}

object HollowChangelogCatalog {
    val defaultHighlights: List<ChangelogHighlightItem> = listOf(
        ChangelogHighlightItem(
            iconKind = ChangelogIconKind.IDENTITY,
            title = "Independent Identity & Native Engine",
            summary = "Spoof Device IDs separately from your phone model, powered by our C++17 native hook core."
        ),
        ChangelogHighlightItem(
            iconKind = ChangelogIconKind.REGION,
            title = "Region Spoof & 1-Tap VPN Sync",
            summary = "Match carrier, timezone, language, and GPS to your active VPN exit country cleanly."
        ),
        ChangelogHighlightItem(
            iconKind = ChangelogIconKind.LOCK,
            title = "9-Surface Stealth & Launch Guard",
            summary = "Expanded HideScope, Android 14+ icon overlays, fail-closed IP leak protection, and ZIP backup."
        ),
        ChangelogHighlightItem(
            iconKind = ChangelogIconKind.LOCATION,
            title = "Live Map Picker & DNS Audit",
            summary = "Search cities, add natural GPS drift, and run local IP/DNS parity audits."
        ),
        ChangelogHighlightItem(
            iconKind = ChangelogIconKind.SHIELD,
            title = "Minimalist AMOLED & Live Changelog",
            summary = "Matte-black OLED surfaces, clean dashboard cards, and dynamic GitHub release highlights."
        )
    )

    val currentHighlights: List<ChangelogHighlight> = defaultHighlights.map {
        ChangelogHighlight(
            icon = it.iconKind.toImageVector(),
            title = it.title,
            summary = it.summary
        )
    }

    fun defaultChangelog(versionName: String = BuildConfig.VERSION_NAME): GithubReleaseChangelog =
        GithubReleaseChangelog(
            versionTag = "v$versionName",
            releaseTitle = "",
            publishedAt = "",
            highlights = defaultHighlights,
            isFromGithub = false
        )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogDialog(
    onDismiss: () -> Unit,
    state: DynamicChangelogState = DynamicChangelogState.Ready(HollowChangelogCatalog.defaultChangelog()),
    versionName: String = BuildConfig.VERSION_NAME
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val readyState = state as DynamicChangelogState.Ready
    val changelog = readyState.changelog
    val versionBadge = changelog.versionTag.ifBlank { "v$versionName" }
    val subtitleText = buildString {
        if (changelog.releaseTitle.isNotBlank()) {
            append(changelog.releaseTitle)
            if (changelog.publishedAt.isNotBlank()) {
                append(" • ")
                append(changelog.publishedAt)
            }
        } else if (changelog.publishedAt.isNotBlank()) {
            append("Released ")
            append(changelog.publishedAt)
        } else {
            append("Key highlights in this release.")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(scheme.outlineVariant)
            )
        },
        modifier = Modifier.testTag("hollow_changelog_dialog")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(top = 10.dp, bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HollowDynamicEmblem(size = 28.dp)
                Surface(
                    shape = RoundedCornerShape(50),
                    color = scheme.surfaceContainerHigh
                ) {
                    Text(
                        text = versionBadge,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (readyState.isSyncing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 1.5.dp,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Syncing notes",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                } else if (changelog.isFromGithub) {
                    Text(
                        text = "GitHub Release",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.78f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "What's New in HollowX",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp
                ),
                color = scheme.onSurface
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(20.dp))

            HorizontalDivider(
                thickness = 0.5.dp,
                color = scheme.outlineVariant.copy(alpha = 0.5f)
            )

            Spacer(modifier = Modifier.height(20.dp))

            AnimatedContent(
                targetState = changelog.highlights,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "changelog_highlights_transition",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) { highlights ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    highlights.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(scheme.surfaceContainerHigh)
                            ) {
                                Icon(
                                    imageVector = item.iconKind.toImageVector(),
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = item.summary,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary
                ),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("btn_dismiss_changelog")
            ) {
                Text(
                    text = "Continue",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}
