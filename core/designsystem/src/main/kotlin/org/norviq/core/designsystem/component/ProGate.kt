package org.norviq.core.designsystem.component

import android.os.Build
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import org.norviq.core.designsystem.R
import org.norviq.core.designsystem.theme.NorviqTheme

/** Hides the largest figure of the type scale; see the `pro_gate_figures` goldens before changing either. */
private val BlurRadius = 24.dp
private const val VEIL_ALPHA = 0.6f

/**
 * [content] for Pro. While [locked] it is only a shape behind an upgrade button: it cannot be read, tapped, focused,
 * copied or reached by a screen reader. A tap anywhere on it counts as one on the button.
 *
 * Locking and unlocking both make [content] anew, so what it remembers is lost: keep that outside. Do not pass
 * `locked = true` while it is not known yet whether the user has Pro, or they see a lock on what they paid for.
 */
@Composable
@Suppress("ContentSlotReused") // On purpose: anew when it locks, a field in it loses the keyboard.
fun ProGate(locked: Boolean, onUpgrade: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (locked) {
            // A selection that starts before the gate and ends after it leaves this out.
            DisableSelection {
                Column(Modifier.lockedAway()) { content() }
                // Gets the touches meant for the content.
                Box(Modifier.matchParentSize().onTap(onUpgrade))
                UpgradePrompt(onUpgrade, Modifier.onTap(onUpgrade))
            }
        } else {
            Column { content() }
        }
    }
}

@Composable
private fun Modifier.lockedAway(): Modifier {
    val cover = NorviqTheme.colors.card
    val hidden = clearAndSetSemantics {}
        .focusProperties { onEnter = { cancelFocusChange() } }
        .focusGroup()
        .clip(NorviqTheme.shapes.card)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        hidden
            .drawWithContent {
                drawContent()
                drawRect(cover, alpha = VEIL_ALPHA)
            }
            // Large text needs more of it.
            .blur(BlurRadius * LocalDensity.current.fontScale)
    } else {
        // Older versions ignore blur, so the content is not drawn at all.
        hidden.drawWithContent { drawRect(cover) }
    }
}

/** Taps only, so the page still scrolls. One that a button inside has taken does not count again. */
@Composable
private fun Modifier.onTap(action: () -> Unit): Modifier {
    val currentAction by rememberUpdatedState(action)
    return pointerInput(Unit) { detectTapGestures { currentAction() } }
}

@Composable
private fun UpgradePrompt(onUpgrade: () -> Unit, modifier: Modifier = Modifier) {
    NorviqCard(modifier.padding(NorviqTheme.spacing.sm)) {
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
