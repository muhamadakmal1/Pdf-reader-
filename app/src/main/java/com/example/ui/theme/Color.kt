package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// =========================================================================
// BookFlow — Warm Literary Editorial Palette
// Inspired by fine linen hardcovers, warm ivory paper, espresso & muted gold
// =========================================================================

// Light Mode — Warm Ivory, Cream, Soft Beige, Warm Saddle Brown & Muted Gold
val WarmBrownPrimaryLight = Color(0xFF7A4B2A)       // Rich saddle-leather brown
val OnWarmBrownPrimaryLight = Color(0xFFFFFBF5)
val WarmBrownContainerLight = Color(0xFFF3E2CE)     // Soft parchment gold-beige
val OnWarmBrownContainerLight = Color(0xFF2D1606)

val MutedGoldSecondaryLight = Color(0xFF8C6B32)     // Antique brass / muted gold
val OnMutedGoldSecondaryLight = Color(0xFFFFFCF7)
val MutedGoldContainerLight = Color(0xFFF3E9D2)
val OnMutedGoldSecondaryContainerLight = Color(0xFF2F2107)

val SageOliveTertiaryLight = Color(0xFF566B57)      // Classic bookcloth sage accent
val OnSageOliveTertiaryLight = Color(0xFFFFFFFF)
val SageOliveContainerLight = Color(0xFFDCE7DC)
val OnSageOliveContainerLight = Color(0xFF152517)

val BackgroundLight = Color(0xFFFAF7F2)             // Warm Ivory
val OnBackgroundLight = Color(0xFF211B16)           // Deep Espresso Charcoal
val SurfaceLight = Color(0xFFFAF7F2)                // Warm Ivory
val OnSurfaceLight = Color(0xFF211B16)
val SurfaceVariantLight = Color(0xFFEDE5D8)         // Soft Beige
val OnSurfaceVariantLight = Color(0xFF64584C)       // Warm Umber Gray
val SurfaceContainerLowestLight = Color(0xFFFFFDF9) // Pure Paper White
val SurfaceContainerLowLight = Color(0xFFF5EFE5)    // Warm Cream
val SurfaceContainerLight = Color(0xFFEFE7DA)       // Soft Linen Beige
val SurfaceContainerHighLight = Color(0xFFE6DCCB)   // Pressed Parchment
val OutlineLight = Color(0xFFCBBFA9)
val OutlineVariantLight = Color(0xFFE2D8C7)

val ErrorLight = Color(0xFFB33A3A)
val OnErrorLight = Color(0xFFFFFFFF)
val ErrorContainerLight = Color(0xFFFCE2E0)
val OnErrorContainerLight = Color(0xFF410E0B)

// Dark Mode — Deep Charcoal, Smoked Espresso, Luminous Champagne Gold
val WarmBrownPrimaryDark = Color(0xFFD8B078)        // Luminous Champagne Gold
val OnWarmBrownPrimaryDark = Color(0xFF2D1C09)
val WarmBrownContainerDark = Color(0xFF53371B)
val OnWarmBrownContainerDark = Color(0xFFF7E5C8)

val MutedGoldSecondaryDark = Color(0xFFC9A66B)      // Brushed Antique Gold
val OnMutedGoldSecondaryDark = Color(0xFF2B1E08)
val MutedGoldContainerDark = Color(0xFF423217)
val OnMutedGoldSecondaryContainerDark = Color(0xFFF0DFBC)

val SageOliveTertiaryDark = Color(0xFFA7C4A8)       // Soft Library Sage
val OnSageOliveTertiaryDark = Color(0xFF182C1A)
val SageOliveContainerDark = Color(0xFF2E4330)
val OnSageOliveContainerDark = Color(0xFFD5EBD6)

val BackgroundDark = Color(0xFF13110F)              // Deep Espresso Charcoal
val OnBackgroundDark = Color(0xFFF2EBE0)            // Warm Parchment Ink
val SurfaceDark = Color(0xFF13110F)
val OnSurfaceDark = Color(0xFFF2EBE0)
val SurfaceVariantDark = Color(0xFF26211C)
val OnSurfaceVariantDark = Color(0xFFB3A695)
val SurfaceContainerLowestDark = Color(0xFF0E0C0A)
val SurfaceContainerLowDark = Color(0xFF1B1714)     // Smoked Espresso Card
val SurfaceContainerDark = Color(0xFF221D19)        // Warm Leather Surface
val SurfaceContainerHighDark = Color(0xFF2C2620)
val OutlineDark = Color(0xFF4A4036)
val OutlineVariantDark = Color(0xFF332C25)

val ErrorDark = Color(0xFFF2B8B5)
val OnErrorDark = Color(0xFF601410)
val ErrorContainerDark = Color(0xFF8C1D18)
val OnErrorContainerDark = Color(0xFFF9DEDC)

// Editorial Semantic Accents
val AntiqueGold = Color(0xFFC59A4B)
val CrimsonRibbon = Color(0xFFA83232)
val ForestComplete = Color(0xFF3F7D58)
val WarmPaperTone = Color(0xFFF8F1E3)
val CreamPaperTone = Color(0xFFF4EBDA)
val SepiaPaperTone = Color(0xFFEBDEC5)
val NightCanvasTone = Color(0xFF100F0E)
val DarkCanvasTone = Color(0xFF1D1A17)
val HighContrastCanvasTone = Color(0xFF000000)

// Backward-compatible aliases so existing utilities stay compiling cleanly
val StarGold = AntiqueGold
val CrimsonBookmark = CrimsonRibbon
val SuccessGreen = ForestComplete
val SepiaBackground = SepiaPaperTone
