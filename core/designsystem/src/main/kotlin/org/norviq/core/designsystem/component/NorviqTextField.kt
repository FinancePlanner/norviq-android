package org.norviq.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import org.norviq.core.designsystem.theme.NorviqTheme

/** A field for one line of text. An [error] is shown below it and spoken with it. */
@Composable
fun NorviqTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        // Material would say "Invalid input" instead of what is wrong.
        modifier = modifier.fillMaxWidth().semantics { if (error != null) error(error) },
        label = { Text(label) },
        // The field already speaks it.
        supportingText = error?.let { { Text(it, Modifier.clearAndSetSemantics {}) } },
        isError = error != null,
        keyboardOptions = keyboardOptions,
        singleLine = true,
        shape = NorviqTheme.shapes.control
    )
}
