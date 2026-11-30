package com.rikodev.music.android.core.designsystem.riko.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.rikodev.music.android.core.designsystem.riko.theme.RikoCornerRadius
import com.rikodev.music.android.core.designsystem.theme.LocalIsLightTheme

@Composable
fun RikoGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(RikoCornerRadius.LG),
    strong: Boolean = false,
    borderActive: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val isLight = LocalIsLightTheme.current
    val fillColor = when {
        isLight && strong -> Color(0xE6FFFFFF)
        isLight -> Color(0xC8F1ECFE)
        strong -> Color(0xC21A1130)
        else -> Color(0x9E120B22)
    }
    val borderColor = when {
        isLight && borderActive -> Color(0x887C3AED)
        isLight -> Color(0x457C3AED)
        borderActive -> Color(0x78C4B5FD)
        else -> Color(0x40A78BFA)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(fillColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = shape
            )
    ) {
        content()
    }
}