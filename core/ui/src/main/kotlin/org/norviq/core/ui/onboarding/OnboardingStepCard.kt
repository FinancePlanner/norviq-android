package org.norviq.core.ui.onboarding

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.component.NorviqCard
import org.norviq.core.designsystem.theme.NorviqTheme

/** The large card of a step. */
@Composable
fun OnboardingStepCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    NorviqCard(modifier, shape = NorviqTheme.shapes.hero, padding = 20.dp, content = content)
}
