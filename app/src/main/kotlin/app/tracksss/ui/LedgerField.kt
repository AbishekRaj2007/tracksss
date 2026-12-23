package app.tracksss.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp

/** Keep Material's floating label and cutout while using the same thin outline in both focus states. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors()
) {
    val source = remember { MutableInteractionSource() }
    val palette = MaterialTheme.colorScheme
    val width = edge
    val top = with(LocalDensity.current) { (if (label == null) 0.sp else 8.sp).toDp() }
    val message = androidx.compose.ui.res.stringResource(app.tracksss.R.string.invalid_entry)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.semantics(mergeDescendants = true) { if (isError) error(message) }
            .padding(top = top)
            .defaultMinSize(OutlinedTextFieldDefaults.MinWidth, OutlinedTextFieldDefaults.MinHeight),
        singleLine = true,
        textStyle = textStyle.copy(color = palette.onSurface),
        cursorBrush = SolidColor(if (isError) palette.error else palette.primary),
        interactionSource = source,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        decorationBox = { inner ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = value,
                innerTextField = inner,
                enabled = true,
                singleLine = true,
                visualTransformation = VisualTransformation.None,
                interactionSource = source,
                isError = isError,
                label = label,
                placeholder = placeholder,
                leadingIcon = leadingIcon,
                colors = colors,
                container = {
                    OutlinedTextFieldDefaults.Container(
                        enabled = true,
                        isError = isError,
                        interactionSource = source,
                        colors = colors,
                        shape = MaterialTheme.shapes.small,
                        focusedBorderThickness = width,
                        unfocusedBorderThickness = width
                    )
                }
            )
        }
    )
}
