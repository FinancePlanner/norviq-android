package org.norviq.core.ui.onboarding

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R as Ds
import org.norviq.core.designsystem.component.ButtonSpinner
import org.norviq.core.designsystem.component.loadingState
import org.norviq.core.designsystem.component.pressable
import org.norviq.core.designsystem.theme.NorviqTheme

private const val DISABLED_ALPHA = 0.45f

/** The main action of a sign-up step, as wide as its place. While [loading] it cannot be pressed again. */
@Composable
fun OnboardingPrimaryButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    showsArrow: Boolean = false
) {
    CapsuleButton(
        title,
        onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        loading = loading,
        showsArrow = showsArrow,
        disabledAlpha = DISABLED_ALPHA,
        padding = PaddingValues(horizontal = NorviqTheme.spacing.lg, vertical = 14.dp)
    )
}

/** The gold capsule of onboarding. */
@Composable
internal fun CapsuleButton(
    title: String,
    onClick: () -> Unit,
    enabled: Boolean,
    loading: Boolean,
    showsArrow: Boolean,
    disabledAlpha: Float,
    padding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val colors = NorviqTheme.colors
    val interactions = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .pressable(interactions)
                .alpha(if (enabled) 1f else disabledAlpha)
                .loadingState(loading),
        enabled = enabled && !loading,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = colors.tint,
            disabledContentColor = colors.onTint
        ),
        contentPadding = padding,
        interactionSource = interactions
    ) {
        if (loading) {
            ButtonSpinner(colors.onTint)
            Spacer(Modifier.width(NorviqTheme.spacing.sm))
        }
        Text(
            title,
            Modifier.weight(1f, fill = false),
            style = NorviqTheme.typography.body.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )
        if (showsArrow && !loading) {
            Spacer(Modifier.width(NorviqTheme.spacing.sm))
            Icon(painterResource(Ds.drawable.ds_ic_arrow_forward), contentDescription = null, Modifier.size(18.dp))
        }
    }
}
