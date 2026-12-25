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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import org.norviq.core.designsystem.theme.NorviqTheme

/**
 * A field for one line of text. An [error] is shown below it and spoken with it.
 *
 * For a password, pass a `PasswordVisualTransformation` and a `KeyboardType.Password`, and the button that shows it as
 * [trailingIcon]. An icon that does something has to be a button with a description of its own.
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
    visualTransformation: VisualTransformation = VisualTransformation.None,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        // Material would say "Invalid input" instead of what is wrong.
        modifier = modifier.fillMaxWidth().semantics { if (error != null) error(error) },
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        // The field already speaks it.
        supportingText = error?.let { { Text(it, Modifier.clearAndSetSemantics {}) } },
        isError = error != null,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = true,
        shape = NorviqTheme.shapes.control
    )
}
