package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * «المحذوفات»: what he deleted from settings, and the one place a window can be lost for good.
 * A tap brings it back; a long press is the permanent one, and only that one carries the warning.
 * The words here are provisional until he names them.
 */
@Composable
fun TrashScreen(
    windows: WindowPrefs,
    onMenu: () -> Unit,
    onPlugins: () -> Unit,
) {
    var pending by remember { mutableStateOf<Window?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .systemBarsPadding(),
    ) {
        TopBar(onMenu = onMenu, onPlugins = onPlugins, title = "المحذوفات")

        val trashed = windows.trashed
        if (trashed.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(Words.TRASH_EMPTY, fontSize = 15.sp, color = Soft)
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                trashed.forEach { window ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(CreamDeep.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .combinedClickable(
                                onClick = { windows.restore(window.id) },
                                onLongClick = { pending = window },
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(window.label, fontSize = 17.sp, color = Charcoal)
                            Text(Words.RESTORE, fontSize = 12.sp, color = Terracotta)
                        }
                        Spacer(Modifier.width(12.dp))
                        Icon(
                            WindowIcons.of(window.icon),
                            contentDescription = null,
                            tint = Soft,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    pending?.let { window ->
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = Cream,
            title = { Text(Words.deleteQuestion(window.label), color = Charcoal) },
            text = {
                Text(Words.GONE_FOREVER, fontSize = 14.sp, color = Charcoal)
            },
            confirmButton = {
                TextButton(onClick = {
                    windows.deletePermanently(window.id)
                    pending = null
                }) { Text(Words.DELETE, color = Terracotta) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(Words.CANCEL, color = Charcoal) }
            },
        )
    }
}
