package org.norviq.core.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.component.Overline
import org.norviq.core.designsystem.theme.NorviqTheme

/** What a step of the questionnaire asks. */
@Composable
fun OnboardingQuestionHeader(eyebrow: String, title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(
        modifier.fillMaxWidth().padding(top = NorviqTheme.spacing.xl, bottom = NorviqTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Overline(eyebrow)
        Text(
            title,
            Modifier.semantics { heading() },
            style = NorviqTheme.typography.title1,
            textAlign = TextAlign.Center
        )
        if (subtitle != null) {
            Text(
                subtitle,
                color = NorviqTheme.colors.textSecondary,
                style = NorviqTheme.typography.subhead,
                textAlign = TextAlign.Center
            )
        }
    }
}
