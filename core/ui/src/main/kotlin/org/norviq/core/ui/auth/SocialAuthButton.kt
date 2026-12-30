package org.norviq.core.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R as Ds
import org.norviq.core.designsystem.theme.NorviqTheme
import org.norviq.core.model.auth.OAuthProvider
import org.norviq.core.ui.R

// Not colours of our design system: Apple, Google and X say that their buttons are black or white, in both themes.
private val BrandBlack = Color.Black
private val BrandWhite = Color.White

/** The line around Google's white button. */
private val GoogleBorder = BrandBlack.copy(alpha = 0.12f)

private const val DISABLED_ALPHA = 0.5f

private class Brand(val text: Int, val logo: Int, val background: Color, val content: Color, val logoTint: Color)

/** "Continue with" a provider, in the look that the provider asks for. */
@Composable
fun SocialAuthButton(
    provider: OAuthProvider,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val brand = brandOf(provider, isDark = NorviqTheme.isDark)
    Button(
        onClick = onClick,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .testTag("socialAuth.${provider.wire}"),
        enabled = enabled,
        shape = NorviqTheme.shapes.control,
        colors = ButtonDefaults.buttonColors(
            containerColor = brand.background,
            contentColor = brand.content,
            disabledContainerColor = brand.background,
            disabledContentColor = brand.content
        ),
        border = if (provider == OAuthProvider.GOOGLE) BorderStroke(1.dp, GoogleBorder) else null,
        contentPadding = PaddingValues(horizontal = NorviqTheme.spacing.lg, vertical = NorviqTheme.spacing.md)
    ) {
        Icon(painterResource(brand.logo), contentDescription = null, Modifier.size(20.dp), tint = brand.logoTint)
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(brand.text),
            Modifier.weight(1f, fill = false),
            style = NorviqTheme.typography.subhead.copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center
        )
    }
}

/** Apple and X are black on a light screen and white on a dark one. Google is white on both. */
private fun brandOf(provider: OAuthProvider, isDark: Boolean): Brand {
    val standOut = if (isDark) BrandWhite else BrandBlack
    val onIt = if (isDark) BrandBlack else BrandWhite
    return when (provider) {
        OAuthProvider.APPLE ->
            Brand(R.string.continue_with_apple, Ds.drawable.ds_ic_apple_logo, standOut, onIt, logoTint = onIt)

        // The G keeps its own colours.
        OAuthProvider.GOOGLE -> Brand(
            R.string.continue_with_google,
            Ds.drawable.ds_ic_google_logo,
            BrandWhite,
            BrandBlack,
            logoTint = Color.Unspecified
        )

        OAuthProvider.X -> Brand(R.string.continue_with_x, Ds.drawable.ds_ic_x_logo, standOut, onIt, logoTint = onIt)
    }
}
