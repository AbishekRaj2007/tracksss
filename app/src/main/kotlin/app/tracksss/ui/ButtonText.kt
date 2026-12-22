package app.tracksss.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.tracksss.R

/** For several buttons with the same word on one screen: a screen reader also says what each one is for. */
@Composable
fun ButtonText(label: Int, subject: String) {
    val description = stringResource(R.string.button_for, stringResource(label), subject)
    Text(stringResource(label), Modifier.semantics { contentDescription = description })
}
