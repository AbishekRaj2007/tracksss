package app.tracksss.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.tracksss.core.Money
import app.tracksss.core.categorise.Category

/** One colour for every bar: length shows the amount, and the name is always written out. */
@Composable
fun CategoryBar(category: Category?, amount: Money, largest: Money, note: String? = null, onClick: () -> Unit) {
    val share = if (largest.paise > 0) (amount.paise.toFloat() / largest.paise).coerceIn(0f, 1f) else 0f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(categoryLabel(category), modifier = Modifier.weight(1f))
            Text(amount.rupees(), style = MaterialTheme.typography.titleMedium)
        }
        val track = MaterialTheme.shapes.small
        Box(Modifier.fillMaxWidth().height(6.dp).clip(track).background(MaterialTheme.colorScheme.outlineVariant)) {
            if (share >
                0f
            ) {
                Box(Modifier.fillMaxWidth(share).height(6.dp).background(MaterialTheme.colorScheme.primary, track))
            }
        }
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
