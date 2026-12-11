package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Core Obsidian Dark Palette
val ObsidianBlack = Color(0xFF09090F)
val CharcoalSurface = Color(0xFF11111B)
val CharcoalElevated = Color(0xFF181826)
val CharcoalCard = Color(0xFF1E1E2E)
val CharcoalBorder = Color(0xFF2D2D44)

// Signature Neon Accents
val NeonPurple = Color(0xFFA855F7)
val NeonPurpleLight = Color(0xFFC084FC)
val NeonPurpleDeep = Color(0xFF6B21A8)
val ElectricGreen = Color(0xFF22C55E)
val ElectricGreenBright = Color(0xFF4ADE80)
val ElectricGreenDeep = Color(0xFF14532D)
val CyberCyan = Color(0xFF38BDF8)
val RosePulse = Color(0xFFF43F5E)
val AmberGlow = Color(0xFFF59E0B)

// Neutrals
val TextPrimaryDark = Color(0xFFF8FAFC)
val TextSecondaryDark = Color(0xFF94A3B8)
val TextMutedDark = Color(0xFF64748B)

// Light Mode Palette
val CloudWhite = Color(0xFFF8FAFC)
val SurfaceLight = Color(0xFFFFFFFF)
val SurfaceVariantLight = Color(0xFFF1F5F9)
val BorderLight = Color(0xFFE2E8F0)
val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF475569)

object VybesGradients {
    val PrimaryNeon = Brush.linearGradient(
        colors = listOf(NeonPurple, ElectricGreen)
    )
    val StoryRing = Brush.sweepGradient(
        colors = listOf(NeonPurple, CyberCyan, ElectricGreen, NeonPurpleLight, NeonPurple)
    )
    val DarkScrim = Brush.verticalGradient(
        colors = listOf(Color.Transparent, Color(0xCC09090F), ObsidianBlack)
    )
    val TopScrim = Brush.verticalGradient(
        colors = listOf(Color(0xCC09090F), Color.Transparent)
    )
    val CardGlow = Brush.linearGradient(
        colors = listOf(Color(0x33A855F7), Color(0x2222C55E))
    )
    val VybesMusicSurface = Brush.linearGradient(
        colors = listOf(Color(0xFF132A1B), Color(0xFF12121F))
    )
}
