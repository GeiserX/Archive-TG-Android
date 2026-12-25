package io.github.geiserx.tgarchive.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// The system font (Roboto, or the device's own) on the Material 3 type scale.
// Titles are a step heavier, the way the iOS app sets its navigation titles.
// Material's body text is spaced for documents; chat text is set tighter: no
// extra tracking, and a line height that keeps a two-line message one shape. No bundled font, so the APK stays small and text follows
// the user's font and size settings.
private val Base = Typography()

internal val Typography = Typography(
    headlineLarge = Base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    bodyLarge = Base.bodyLarge.copy(lineHeight = 22.sp, letterSpacing = 0.sp),
    bodyMedium = Base.bodyMedium.copy(letterSpacing = 0.sp),
    bodySmall = Base.bodySmall.copy(letterSpacing = 0.sp),
    labelMedium = Base.labelMedium.copy(letterSpacing = 0.sp),
    labelSmall = Base.labelSmall.copy(letterSpacing = 0.sp),
)
