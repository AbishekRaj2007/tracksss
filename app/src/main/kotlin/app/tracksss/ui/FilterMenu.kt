package app.tracksss.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.tracksss.R

/** @param label the current choice, or null when this filter is off. */
@Composable
fun FilterMenu(
    label: String?,
    anyLabel: String,
    onClear: () -> Unit,
    options: List<Pair<String, () -> Unit>>,
    prompt: String = anyLabel
) {
    var open by remember { mutableStateOf(false) }
    Box {
        ChoiceChip(
            selected = label != null,
            onClick = {
                open = true
            },
            label = { Text(label ?: prompt) },
            trailingIcon = {
                Icon(painterResource(R.drawable.ic_next), null, Modifier.size(16.dp).rotate(if (open) -90f else 90f))
            }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf(anyLabel to onClear) + options).forEach { (text, choose) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        open = false
                        choose()
                    }
                )
            }
        }
    }
}
