// Written by tools/tokens/generate_tokens.py from core/designsystem/tokens/tokens.json. Do not edit.
package org.norviq.core.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal object ColorTokens {
    val cadenceX4 = TokenColor(light = Color(0xFF855100), dark = Color(0xFFC4962B))
    val cadenceX3 = TokenColor(light = Color(0xFFB78A16), dark = Color(0xFF966300))
    val cadenceX2 = TokenColor(light = Color(0xFF125289), dark = Color(0xFF3475C4))
    val cadenceSteady = TokenColor(light = Color(0xFF787E84), dark = Color(0xFF959DA8))
    val cadenceExtended = TokenColor(light = Color(0xFF9E7CF1), dark = Color(0xFF765BB6))
    val cadenceVeryExtended = TokenColor(light = Color(0xFF8239BF), dark = Color(0xFFB57FE2))
    val surfacePage = TokenColor(light = Color(0xFFF7F4EE), dark = Color(0xFF0A101A))
    val surfaceCard = TokenColor(light = Color(0xFFFFFFFF), dark = Color(0xFF111B2B))
    val surfaceRaised = TokenColor(light = Color(0xFFEFEBE3), dark = Color(0xFF1B2940))
    val surfaceChrome = TokenColor(light = Color(0xFFFBF9F5), dark = Color(0xFF0E1624))
    val surfaceSidebar = TokenColor(light = Color(0xFFF1EDE4), dark = Color(0xFF0E1624))
    val surfaceFill = TokenColor(light = Color(0xFFEFEBE3), dark = Color(0xFF202A36))
    val surfaceScrim = TokenColor(light = Color(0x730A101A), dark = Color(0xB8000000))
    val surfaceTertiaryFill = TokenColor(light = Color(0x0D000000), dark = Color(0x14FFFFFF))
    val textPrimary = TokenColor(light = Color(0xFF111B2B), dark = Color(0xFFE9E9E5))
    val textSecondary = TokenColor(light = Color(0xFF4A5568), dark = Color(0xFF9DA9B8))
    val textTertiary = TokenColor(light = Color(0xFF5F6B78), dark = Color(0xFF7F8A9B))
    val textOnAccent = TokenColor(light = Color(0xFFFFFFFF), dark = Color(0xFF0A101A))
    val textOnGold = TokenColor(light = Color(0xFF111B2B), dark = Color(0xFF0A101A))
    val textDisabled = TokenColor(light = Color(0xFFA39E94), dark = Color(0xFF626A75))
    val accentAction = TokenColor(light = Color(0xFF80612A), dark = Color(0xFFD8B477))
    val accentWash = TokenColor(light = Color(0x1780612A), dark = Color(0x1AD8B477))
    val accentWashIos = TokenColor(light = Color(0x1A80612A), dark = Color(0x1FD8B477))
    val accentSidebarWash = TokenColor(light = Color(0x1A80612A), dark = Color(0x1AD8B477))
    val accentFocus = TokenColor(light = Color(0xFF80612A), dark = Color(0xFFF0CA8A))
    val accentSecondary = TokenColor(light = Color(0xFFA07C3E), dark = Color(0xFFF0CA8A))
    val accentGold = TokenColor(light = Color(0xFFD8B477), dark = Color(0xFFD8B477))
    val accentAmber = TokenColor(light = Color(0xFFE6AE63), dark = Color(0xFFE6AE63))
    val accentSplashRing = TokenColor(light = Color(0x3DD8B477), dark = Color(0x4DD8B477))
    val accentSplashCore = TokenColor(light = Color(0xB3D8B477), dark = Color(0xB3F0CA8A))
    val borderHairline = TokenColor(light = Color(0x1F352D1C), dark = Color(0x1FAEBFD8))
    val borderDefault = TokenColor(light = Color(0xFFE2DCD0), dark = Color(0x29AEBFD8))
    val borderSeparator = TokenColor(light = Color(0xFFE2DCD0), dark = Color(0xFF344258))
    val borderControl = TokenColor(light = Color(0xFF8E8676), dark = Color(0xFF6A7891))
    val dataGain = TokenColor(light = Color(0xFF1B6E51), dark = Color(0xFF42B894))
    val dataLoss = TokenColor(light = Color(0xFFAB3640), dark = Color(0xFFE16D75))
    val dataFlat = TokenColor(light = Color(0xFF57626E), dark = Color(0xFFA6AFBA))
    val dataWarning = TokenColor(light = Color(0xFF885613), dark = Color(0xFFE6AE63))
    val dataInfo = TokenColor(light = Color(0xFF2B6594), dark = Color(0xFF6BA7D6))
    val chartAxis = TokenColor(light = Color(0xFF4A5568), dark = Color(0xFF9DA9B8))
    val chartGrid = TokenColor(light = Color(0xFFE6E1D7), dark = Color(0xB3344258))
    val chartLine = TokenColor(light = Color(0xFF111B2B), dark = Color(0xFFE9E9E5))
    val chartLineAlt = TokenColor(light = Color(0xFF4A5568), dark = Color(0xFF9DA9B8))
    val chartTooltipBg = TokenColor(light = Color(0xFFFFFFFF), dark = Color(0xFF1B2940))
    val chartTooltipBorder = TokenColor(light = Color(0xFFE2DCD0), dark = Color(0xFF344258))
    val chartTooltipText = TokenColor(light = Color(0xFF111B2B), dark = Color(0xFFE9E9E5))
    val chartPointer = TokenColor(light = Color(0xFF5F6B78), dark = Color(0xFF9DA9B8))
    val pillarFundamentals = TokenColor(light = Color(0xFF80612A), dark = Color(0xFFD8B477))
    val pillarFutureYou = TokenColor(light = Color(0xFF6353C5), dark = Color(0xFF9D99ED))
    val pillarFun = TokenColor(light = Color(0xFF4A79A0), dark = Color(0xFF83B4DE))
    val pillarCustom1 = TokenColor(light = Color(0xFF008F7D), dark = Color(0xFF71CBB9))
    val pillarCustom2 = TokenColor(light = Color(0xFF0096B8), dark = Color(0xFF77CCE6))
    val pillarCustom3 = TokenColor(light = Color(0xFF279EA4), dark = Color(0xFF71D0D5))
    val pillarCustom4 = TokenColor(light = Color(0xFFCB7300), dark = Color(0xFFE1B767))
    val pillarCustom5 = TokenColor(light = Color(0xFFD14E95), dark = Color(0xFFEA91BC))
    val pillarCustom6 = TokenColor(light = Color(0xFF8F5C2F), dark = Color(0xFFD19F77))
    val pillarCustom7 = TokenColor(light = Color(0xFF4369C5), dark = Color(0xFF89A9F1))
    val categoryVariable = TokenColor(light = Color(0xFF9F6122), dark = Color(0xFFE5A659))
    val categoryLeisure = TokenColor(light = Color(0xFF6F59A6), dark = Color(0xFFA996E2))
}

internal object SpaceTokens {
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space6 = 24.dp
    val space8 = 32.dp
    val spaceCardPad = 16.dp
    val spaceStackGap = 20.dp
}

internal object RadiusTokens {
    val sm = 8.dp
    val control = 12.dp
    val card = 16.dp
    val hero = 20.dp
    val pill = 999.dp
}

internal object TypeTokens {
    val caption2 = TokenType(size = 11, lineHeight = 14)
    val caption = TokenType(size = 12, lineHeight = 16)
    val footnote = TokenType(size = 13, lineHeight = 18)
    val subhead = TokenType(size = 15, lineHeight = 20)
    val body = TokenType(size = 17, lineHeight = 22)
    val title3 = TokenType(size = 20, lineHeight = 24)
    val title2 = TokenType(size = 24, lineHeight = 28)
    val title1 = TokenType(size = 32, lineHeight = 38)
    val display = TokenType(size = 40, lineHeight = 44)
}

internal object MotionTokens {
    const val FAST_MILLIS = 140
    const val MED_MILLIS = 240
    const val SLOW_MILLIS = 320
    val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1.1f)
    val decelerate = CubicBezierEasing(0f, 0f, 0.2f, 1f)
    val expo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
}
