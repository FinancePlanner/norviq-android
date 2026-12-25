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
 * A [masked] value shows as dots, cannot be copied or cut, and gets a password keyboard. For a value that the user can
 * show, start masked, let a button in [trailingIcon] toggle it, and pass `KeyboardType.Password` or `NumberPassword`:
 * the field cannot know that a value in clear is a secret, and the keyboard would learn it.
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
    masked: Boolean = false,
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
            // Compose sets this once, for how the field was at first.
            if (masked) password()
        },
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        // The field already speaks it.
        supportingText = error?.let { { Text(it, Modifier.clearAndSetSemantics {}) } },
        isError = error != null,
        visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions.keepingSecrets(masked),
        keyboardActions = keyboardActions,
        singleLine = true,
        shape = NorviqTheme.shapes.control
    )
}

/** Compose does not do this for a masked field: its keyboard would get the text in clear, and correct and learn it. */
private fun KeyboardOptions.keepingSecrets(masked: Boolean): KeyboardOptions = when {
    keyboardType == KeyboardType.Password || keyboardType == KeyboardType.NumberPassword ->
        copy(autoCorrectEnabled = false)

    masked -> copy(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)

    else -> this
}
