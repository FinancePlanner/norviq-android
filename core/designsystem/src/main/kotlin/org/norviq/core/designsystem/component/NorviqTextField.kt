package org.norviq.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import org.norviq.core.designsystem.theme.NorviqTheme

/**
 * A field for one line of text. An [error] is shown below it and spoken with it.
 *
 * For a password, a key or a PIN, give [masked]: true hides the value, false shows it. A button in [trailingIcon] can
 * switch between them. Hidden or shown, the keyboard is told not to learn it, and a screen reader calls it a password.
 * With a number keyboard it is a PIN. A hidden value cannot be copied or cut.
 *
 * Start hidden if you can: when a value that was shown at first is hidden, Compose goes on listing Copy and Cut to a
 * screen reader. They do nothing.
 *
 * An icon that does something has to be a button with a description of its own.
 */
@Composable
@Suppress("DEPRECATION") // VisualTransformation: a field that takes a String has nothing else to mask it.
fun NorviqTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    masked: Boolean? = null,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        // Material would say "Invalid input" instead of what is wrong.
        modifier = modifier.fillMaxWidth().semantics {
            if (error != null) error(error)
            // Compose decides this once, by whether the value is hidden at first.
            if (masked != null) password()
        },
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        // The field already speaks it.
        supportingText = error?.let { { Text(it, Modifier.clearAndSetSemantics {}) } },
        isError = error != null,
        visualTransformation = if (masked == true) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (masked == null) keyboardOptions else keyboardOptions.forASecret(),
        keyboardActions = keyboardActions,
        singleLine = true,
        shape = NorviqTheme.shapes.control
    )
}

private fun KeyboardOptions.forASecret() = copy(
    keyboardType = when (keyboardType) {
        KeyboardType.Number, KeyboardType.NumberPassword -> KeyboardType.NumberPassword
        else -> KeyboardType.Password
    },
    autoCorrectEnabled = false
)
