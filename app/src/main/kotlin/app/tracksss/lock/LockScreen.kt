package app.tracksss.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.ui.MainButton

/** Asks once by itself. After a cancelled attempt the user decides when to try again. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!asked) onUnlock()
        asked = true
    }
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painterResource(R.drawable.ic_launcher_foreground),
                    null,
                    Modifier.size(112.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(stringResource(R.string.locked), style = MaterialTheme.typography.headlineSmall)
                MainButton(stringResource(R.string.unlock), onClick = onUnlock)
            }
        }
    }
}
