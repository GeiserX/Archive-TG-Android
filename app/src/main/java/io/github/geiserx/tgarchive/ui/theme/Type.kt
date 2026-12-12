package io.github.geiserx.tgarchive.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight

// The system font (Roboto, or the device's own) on the Material 3 type scale.
// Only the weights change: titles a step heavier, the way the iOS app sets its
// navigation titles. No bundled font, so the APK stays small and text follows
// the user's font and size settings.
private val Base = Typography()

internal val Typography = Typography(
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)
