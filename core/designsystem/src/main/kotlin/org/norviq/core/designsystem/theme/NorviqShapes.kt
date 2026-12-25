package org.norviq.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable

@Immutable
data class NorviqShapes(
    val small: RoundedCornerShape = RoundedCornerShape(RadiusTokens.sm),
    /** Buttons in a row, fields, tiles, pickers. */
    val control: RoundedCornerShape = RoundedCornerShape(RadiusTokens.control),
    val card: RoundedCornerShape = RoundedCornerShape(RadiusTokens.card),
    /** The one large card at the top of a screen. */
    val hero: RoundedCornerShape = RoundedCornerShape(RadiusTokens.hero)
)

internal fun NorviqShapes.toMaterial() = Shapes(
    extraSmall = small,
    small = small,
    medium = control,
    large = card,
    extraLarge = hero
)
