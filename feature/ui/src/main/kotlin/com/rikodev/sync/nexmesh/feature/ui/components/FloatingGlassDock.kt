package com.rikodev.sync.nexmesh.feature.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rikodev.sync.nexmesh.feature.ui.theme.LocalNexMeshPalette
import com.rikodev.sync.nexmesh.feature.ui.theme.liquidGlassSurface

enum class NexMeshTab(val label: String, val icon: GlassIconType) {
    HOME("Home", GlassIconType.HOME),
    STORAGE("Storage", GlassIconType.FOLDER),
    DEVICES("Devices", GlassIconType.DEVICES),
    SETTINGS("Settings", GlassIconType.SETTINGS)
}

/**
 * Clean 4-Tab Floating Liquid Glass Navigation Bar (Home, Storage, Devices, Settings)
 * using the native Glassmorphism Icon Pack and proper WindowInsets padding.
 */
@Composable
fun FloatingGlassDock(
    currentTab: NexMeshTab,
    onSelectTab: (NexMeshTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalNexMeshPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .liquidGlassSurface(
                shape = RoundedCornerShape(28.dp),
                topColor = p.glassElevatedTop,
                bottomColor = p.glassElevatedBottom,
                rimTop = p.glassRimTop,
                rimBottom = p.glassRimBottom,
                shadowColor = p.glassShadow,
                elevation = 10.dp
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        NexMeshTab.entries.forEach { tab ->
            val selected = tab == currentTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .then(
                        if (selected) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    colors = listOf(p.accentPillTop, p.accentPillBottom)
                                )
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelectTab(tab) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    GlassIcon(
                        type = tab.icon,
                        size = 24.dp,
                        active = selected
                    )
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) p.inkAccent else p.inkSecondary
                    )
                }
            }
        }
    }
}
