package org.norviq.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp

/** The distances between things. */
@Immutable
data class Spacing(
    val xs: Dp = SpaceTokens.space1,
    val sm: Dp = SpaceTokens.space2,
    val md: Dp = SpaceTokens.space3,
    val lg: Dp = SpaceTokens.space4,
    val xl: Dp = SpaceTokens.space6,
    val xxl: Dp = SpaceTokens.space8
)
