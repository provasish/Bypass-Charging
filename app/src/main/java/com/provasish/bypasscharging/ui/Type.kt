// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 provasish. Additional terms (attribution) in NOTICE.

package com.provasish.bypasscharging.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.provasish.bypasscharging.R

/** Source Serif 4 (SIL OFL 1.1), used for all text in the app. */
val AppFont = FontFamily(
    Font(R.font.source_serif_regular, FontWeight.Normal),
    Font(R.font.source_serif_italic, FontWeight.Normal, FontStyle.Italic),
    // No Medium cut exists; Semibold reads closest for labels.
    Font(R.font.source_serif_semibold, FontWeight.Medium),
    Font(R.font.source_serif_semibold, FontWeight.SemiBold),
    Font(R.font.source_serif_bold, FontWeight.Bold),
)

private fun TextStyle.serif() = copy(fontFamily = AppFont)

/** Material 3 type scale with every style switched to [AppFont]. */
val AppTypography: Typography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.serif(),
        displayMedium = t.displayMedium.serif(),
        displaySmall = t.displaySmall.serif(),
        headlineLarge = t.headlineLarge.serif(),
        headlineMedium = t.headlineMedium.serif(),
        headlineSmall = t.headlineSmall.serif(),
        titleLarge = t.titleLarge.serif(),
        titleMedium = t.titleMedium.serif(),
        titleSmall = t.titleSmall.serif(),
        bodyLarge = t.bodyLarge.serif(),
        bodyMedium = t.bodyMedium.serif(),
        bodySmall = t.bodySmall.serif(),
        labelLarge = t.labelLarge.serif(),
        labelMedium = t.labelMedium.serif(),
        labelSmall = t.labelSmall.serif(),
    )
}
