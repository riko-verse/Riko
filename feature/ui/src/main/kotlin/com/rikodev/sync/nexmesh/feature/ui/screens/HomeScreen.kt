package com.rikodev.sync.nexmesh.feature.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rikodev.sync.nexmesh.feature.ui.components.GlassCard
import com.rikodev.sync.nexmesh.feature.ui.components.GlassIcon
import com.rikodev.sync.nexmesh.feature.ui.components.GlassIconType
import com.rikodev.sync.nexmesh.feature.ui.theme.LocalNexMeshPalette
import com.rikodev.sync.nexmesh.feature.ui.theme.liquidGlassSurface

@Composable
fun HomeScreen(
    connectedStoragePhoneName: String?,
    connectedStorageCount: Int,
    remoteAvailableBytes: Long,
    localSharedFolderCount: Int,
    localSharedFileCount: Int,
    isStorageProviderActive: Boolean,
    recentActivity: List<String>,
    onOpenSystemFiles: () -> Unit,
    onConnectDeviceClick: () -> Unit,
    onManageStorageClick: () -> Unit,
    headerContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalNexMeshPalette.current
    val remoteGb = remoteAvailableBytes / (1024.0 * 1024.0 * 1024.0)
    val isActingAsMain = connectedStoragePhoneName != null
    val isActingAsStorage = (localSharedFolderCount + localSharedFileCount) > 0 && isStorageProviderActive
    val isLive = isActingAsMain || isActingAsStorage

    val detectedRoleLabel = when {
        isActingAsMain && isActingAsStorage -> "Main & Storage Phone"
        isActingAsMain -> "Available Remote Storage"
        isActingAsStorage -> "Storage Sharing Status"
        else -> "Live Virtual Storage"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        headerContent()

        // Slim Frosted Info Pill Banner (matches edited-image.png)
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { if (isActingAsMain) onManageStorageClick() else onConnectDeviceClick() },
            cornerRadius = 22.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(p.accentPillTop),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = p.inkAccent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = when {
                        isActingAsMain -> "Connected to $connectedStoragePhoneName — stream files live without local copies."
                        isActingAsStorage -> "Sharing selected folders from this phone so your Main Phone can stream them live."
                        else -> "Pair a phone via QR or Link, or pick folders in Storage to share automatically."
                    },
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    color = p.inkSecondary,
                    modifier = Modifier.weight(1f)
                )
                CircularGlassChevron()
            }
        }

        // Hero Frosted Glass Card (matches edited-image.png proportions + CTA pill with icon & chevron)
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 26.dp,
            elevated = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassIcon(
                            type = if (isActingAsMain) GlassIconType.CLOUD else GlassIconType.SERVER,
                            size = 26.dp
                        )
                        Text(
                            text = detectedRoleLabel,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.inkSecondary
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (isLive) p.statusOnline.copy(alpha = 0.14f)
                                else p.inkSecondary.copy(alpha = 0.12f)
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isLive) p.statusOnline else p.inkSecondary)
                        )
                        Text(
                            text = when {
                                isActingAsMain -> "Connected"
                                isActingAsStorage -> "Live"
                                else -> "Standby"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isLive) p.statusOnline else p.inkSecondary
                        )
                    }
                }

                Text(
                    text = when {
                        isActingAsMain -> String.format("%.1f GB Free", remoteGb)
                        isActingAsStorage -> "$localSharedFolderCount Folders Shared"
                        else -> "Ready to Connect"
                    },
                    fontSize = 29.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.inkPrimary
                )

                Text(
                    text = when {
                        isActingAsMain ->
                            "Streaming live from $connectedStoragePhoneName • Zero permanent file duplication."
                        isActingAsStorage ->
                            "Selected folders and files remain on this device and stream on demand."
                        else ->
                            "No manual mode switch needed — NexMesh detects Main and Storage roles automatically."
                    },
                    fontSize = 12.sp,
                    color = p.inkSecondary
                )

                // Full-width Glass Pill CTA with GlassIcon + circular chevron (matches edited-image.png)
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            when {
                                isActingAsMain -> onOpenSystemFiles()
                                isActingAsStorage -> onManageStorageClick()
                                else -> onConnectDeviceClick()
                            }
                        },
                    cornerRadius = 24.dp,
                    elevated = false,
                    topColor = p.accentPillTop,
                    bottomColor = p.accentPillBottom
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassIcon(
                                type = if (isActingAsMain || isActingAsStorage) GlassIconType.FOLDER else GlassIconType.QR,
                                size = 24.dp
                            )
                            Text(
                                text = when {
                                    isActingAsMain -> "Open in Files App"
                                    isActingAsStorage -> "Manage Shared Folders"
                                    else -> "Connect a Phone"
                                },
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.inkAccent
                            )
                        }
                        CircularGlassChevron()
                    }
                }
            }
        }

        // Balanced Asymmetric Metric Cards with Glassmorphism Icons & circular '>' buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassCard(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onConnectDeviceClick() },
                cornerRadius = 22.dp
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassIcon(type = GlassIconType.DEVICES, size = 24.dp)
                        Text("Storage Phones", fontSize = 12.sp, color = p.inkSecondary)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$connectedStorageCount Connected",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.inkPrimary
                        )
                        CircularGlassChevron()
                    }
                }
            }

            GlassCard(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onManageStorageClick() },
                cornerRadius = 22.dp
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassIcon(type = GlassIconType.SHARE, size = 24.dp)
                        Text("Shared Here", fontSize = 12.sp, color = p.inkSecondary)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$localSharedFolderCount Folders • $localSharedFileCount Files",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.inkPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        CircularGlassChevron()
                    }
                }
            }
        }

        // Recent Activity Card with circular '>' button
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onManageStorageClick() },
            cornerRadius = 22.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassIcon(type = GlassIconType.SUCCESS, size = 22.dp)
                        Text(
                            text = "Recent Activity",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.inkPrimary
                        )
                    }
                    CircularGlassChevron()
                }
                if (recentActivity.isEmpty()) {
                    Text(
                        text = "No storage activity yet. Connect a phone or share a folder to get started.",
                        fontSize = 12.sp,
                        color = p.inkSecondary
                    )
                } else {
                    recentActivity.take(5).forEach { event ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(p.statusOnline)
                            )
                            Text(
                                text = event,
                                fontSize = 12.sp,
                                color = p.inkSecondary
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(98.dp).navigationBarsPadding())
    }
}

@Composable
private fun CircularGlassChevron() {
    val p = LocalNexMeshPalette.current
    Box(
        modifier = Modifier
            .size(26.dp)
            .liquidGlassSurface(
                shape = CircleShape,
                topColor = p.glassElevatedTop,
                bottomColor = p.accentPillTop.copy(alpha = 0.55f),
                rimTop = p.glassRimTop,
                rimBottom = p.glassRimBottom,
                shadowColor = p.glassShadow,
                elevation = 2.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = p.inkAccent,
            modifier = Modifier.size(16.dp)
        )
    }
}
