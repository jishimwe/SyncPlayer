package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

/** The bold Undo of the message and of the Merged artists list. [label] is what TalkBack says. */
@Composable
internal fun UndoButton(
    onClick: () -> Unit,
    label: String = stringResource(R.string.snackbar_undo),
) {
    TextButton(
        onClick = onClick,
        colors =
            ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.heightIn(min = TouchTarget),
    ) {
        Text(
            text = stringResource(R.string.snackbar_undo),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}
