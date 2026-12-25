package org.norviq.core.designsystem.component

import android.os.Build
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme

/**
 * [content] for Pro. While [locked] it is only a shape behind an upgrade button: it cannot be read, tapped, focused or
 * reached by a screen reader. A tap anywhere on it counts as one on the button.
 */
@Composable
fun ProGate(locked: Boolean, onUpgrade: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier, contentAlignment = Alignment.Center) {
        // The key makes the content anew when it locks, so that a field in it loses the keyboard.
        key(locked) {
            Column(if (locked) Modifier.lockedAway(NorviqTheme.colors.card, NorviqTheme.shapes.card) else Modifier) {
                content()
            }
        }
        if (locked) {
            TapCatcher(onUpgrade)
            UpgradePrompt(onUpgrade)
        }
    }
}

private fun Modifier.lockedAway(cover: Color, shape: Shape): Modifier = clearAndSetSemantics {}
    .focusProperties { onEnter = { cancelFocusChange() } }
    .focusGroup()
    .then(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Modifier.blur(16.dp, BlurredEdgeTreatment(shape))
        } else {
            // Older versions ignore blur, so the content is not drawn at all.
            Modifier.clip(shape).drawWithContent { drawRect(cover) }
        }
    )

/** Lies over the content and gets its touches. The page still scrolls, because it takes taps only. */
@Composable
private fun BoxScope.TapCatcher(onTap: () -> Unit) {
    val currentOnTap by rememberUpdatedState(onTap)
    Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { currentOnTap() } })
}

@Composable
private fun UpgradePrompt(onUpgrade: () -> Unit) {
    NorviqCard(Modifier.padding(NorviqTheme.spacing.sm)) {
        Column(
            modifier = Modifier.width(IntrinsicSize.Max),
            verticalArrangement = Arrangement.spacedBy(NorviqTheme.spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(painterResource(R.drawable.ds_ic_lock), contentDescription = null, tint = NorviqTheme.colors.tint)
            NorviqButton(stringResource(R.string.ds_upgrade_to_pro), onUpgrade)
        }
    }
}
