package app.tracksss.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** @param label the current choice, or null when this filter is off. */
@Composable
fun FilterMenu(label: String?, anyLabel: String, onClear: () -> Unit, options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected = label != null, onClick = { open = true }, label = { Text(label ?: anyLabel) })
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
