package com.filestech.agenda_tech.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

internal val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * The corners of the logo wherever the app draws it — top bar, lock screen, About. `app_logo` is
 * already rounded at 23 % of its side, the rounding of every icon of the Files Tech set; the clip
 * follows the same curve, so a touch target or a ripple drawn with this shape matches the picture.
 */
internal val LogoShape = RoundedCornerShape(percent = 23)
