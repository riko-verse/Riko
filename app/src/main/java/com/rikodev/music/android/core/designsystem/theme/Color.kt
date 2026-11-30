package com.rikodev.music.android.core.designsystem.theme

import androidx.compose.ui.graphics.Color

// ─────────────────────────────────────────────────────────────────────────────
// RIKO MUSIC — LAVENDER & ROYAL PURPLE GLASS COLOR SYSTEM (v13)
// Every token keeps its original name so existing files keep compiling cleanly.
// ─────────────────────────────────────────────────────────────────────────────

// Obsidian-Violet Dark Backgrounds & Surfaces
val ColorAbyssBlack = Color(0xFF040208)      // deepest obsidian-violet base
val ColorVoidDark = Color(0xFF06040C)        // main dark background
val ColorDepthDark = Color(0xFF110B20)       // elevated dark violet surface
val ColorSurfaceDark = Color(0xFF19112E)     // card/sheet dark base
val ColorObjectMat = Color(0xFF120C22)       // album art mat / backing plate

// Pearl-Lavender Light Backgrounds, Surfaces & Text
val EmeraldLightBg = Color(0xFFF5F2FD)
val EmeraldLightSurface = Color(0xFFF8F6FF)
val EmeraldLightGlass = Color(0xC8F1ECFE)
val EmeraldLightGlassStrong = Color(0xE6FFFFFF)
val EmeraldLightGlassBorder = Color(0x457C3AED)
val EmeraldLightPrimary = Color(0xFF7C3AED)
val EmeraldLightPrimaryDeep = Color(0xFF6D28D9)
val EmeraldLightSecondary = Color(0xFF8B5CF6)
val EmeraldLightTextPrimary = Color(0xFF140D26)
val EmeraldLightTextSecondary = Color(0xFF473B66)

// Glass surface colors (Lavender-tinted frosted glass)
val GlassWhite04 = Color(0x14120B22)
val GlassWhite08 = Color(0x248B5CF6)
val GlassWhite12 = Color(0x33120B22)
val GlassWhite18 = Color(0x408B5CF6)
val GlassWhite25 = Color(0x52A78BFA)
val GlassWhite40 = Color(0x66C4B5FD)

// Glass border colors
val GlassBorderSubtle = Color(0x26C4B5FD)
val GlassBorderLight = Color(0x40A78BFA)
val GlassBorderStrong = Color(0x66C4B5FD)

// Glass specular highlight
val GlassSpecular = Color(0xE6F5F2FF)
val GlassSpecularSoft = Color(0x99DDD6FE)

// Primary Accent — Royal Violet & Lavender (#8B5CF6 / #7C3AED)
val AccentCyan = Color(0xFF8B5CF6)
val AccentCyanDim = Color(0xFF6D28D9)
val AccentCyanGlow = Color(0x338B5CF6)

// Secondary Accent — Soft Luminous Lavender (#A78BFA / #C4B5FD)
val AccentViolet = Color(0xFFA78BFA)
val AccentVioletDim = Color(0xFF7C3AED)
val AccentVioletGlow = Color(0x33A78BFA)

// Semantic badge colors
val AccentGreen = Color(0xFFA78BFA)
val AccentGreenGlow = Color(0x33A78BFA)
val AccentOrange = Color(0xFFF59E0B)
val AccentOrangeGlow = Color(0x33F59E0B)
val AccentPink = Color(0xFFC084FC)
val AccentPinkGlow = Color(0x33C084FC)

// Gradient Stops — deep obsidian-violet ambient
val GradientTop = Color(0xFF06040C)
val GradientMid = Color(0xFF0D0819)
val GradientBottom = Color(0xFF150E29)

// Legacy Aurora token names repointed to Lavender-Obsidian palette
val AuroraTop = Color(0xFF05030B)
val AuroraIndigo = Color(0xFF120B24)
val AuroraIndigoDeep = Color(0xFF0A0616)
val AuroraBase = Color(0xFF05030B)
val AuroraPurple = Color(0xFF7C3AED)
val AuroraVioletDeep = Color(0xFF6D28D9)
val AuroraViolet = Color(0xFF8B5CF6)

// Sub-Screen Sheet Accents — Unified Royal Purple & Lavender
val AccentTeal = Color(0xFFA78BFA)
val EqCurveBlue = Color(0xFFC084FC)
val EqCurveViolet = Color(0xFF8B5CF6)
val EqCardGlow = Color(0xFFA78BFA)
val GradientPinkVioletStart = Color(0xFF6D28D9)
val GradientPinkVioletEnd = Color(0xFFA78BFA)
val RingTimerStart = Color(0xFFC084FC)
val RingTimerEnd = Color(0xFF8B5CF6)
val SongInfoCardTop = Color(0xFF1B1233)
val SongInfoCardBottom = Color(0xFF0E091C)
val InfoTileTop = Color(0xFF8B5CF6)
val InfoTileBottom = Color(0xFF7C3AED)

// Text colors (crisp pearl-white on dark obsidian-violet)
val TextPrimary = Color(0xFFF5F2FF)
val TextSecondary = Color(0xB8E6DEFF)
val TextTertiary = Color(0x8AC4B5FD)
val TextDisabled = Color(0x4DC4B5FD)

// Waveform / Visualizer Colors
val WaveformPrimary = AccentCyan
val WaveformSecondary = AccentViolet
val WaveformPlayed = AccentCyan
val WaveformUnplayed = Color(0x338B5CF6)

// Equalizer Bar Colors
val EqBandColor1 = Color(0xFF6D28D9)
val EqBandColor2 = Color(0xFF7C3AED)
val EqBandColor3 = Color(0xFF8B5CF6)
val EqBandColor4 = Color(0xFFA78BFA)
val EqBandColor5 = Color(0xFFC4B5FD)

// Status Colors
val ColorFavoriteActive = Color(0xFFA78BFA)
val ColorFavoriteInactive = Color(0x66F5F2FF)
val ColorSuccess = Color(0xFFA78BFA)
val ColorError = Color(0xFFFF5A6A)
val ColorWarning = Color(0xFFFBBF24)

// Dynamic Colors (fallback defaults)
val DynamicColorDefault = Color(0xFF06040C)
val DynamicAccentDefault = AccentCyan