package app.maktaba.reader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.maktaba.reader.data.Dictionaries

/**
 * The root a card stands on: the one the app reached the entry through, and nothing when it
 * reached it another way — a word found as itself has no root to show, and saying so would be
 * guessing. When it is empty, he can write it himself.
 */
internal fun shownRoot(found: Dictionaries.Meaning?): String? =
    if (found?.match == Dictionaries.Match.ROOT) found.looked else null

/**
 * «الجذر: عون» with «تعديل» beside it, or an empty line with «اكتب الجذر», and the field it opens.
 *
 * The root he writes is searched for as it stands: a root that is a head word of the pack is found
 * as one, and one that is only the beginning of a head word is offered as those entries. A root
 * the packs do not know leaves the field open with a sentence that says so, so he can change it
 * without starting again.
 */
@Composable
internal fun RootLine(
    root: String?,
    editing: Boolean,
    typed: String,
    note: String?,
    onEdit: () -> Unit,
    onTyped: (String) -> Unit,
    onSearch: () -> Unit,
    onClose: () -> Unit,
) {
    if (!editing) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(
                if (root.isNullOrBlank()) "الجذر: " else "الجذر: $root",
                fontSize = 12.sp,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onEdit) {
                Text(
                    if (root.isNullOrBlank()) "اكتب الجذر" else "تعديل",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = typed,
            onValueChange = onTyped,
            singleLine = true,
            label = { Text("الجذر", fontSize = 12.sp) },
            textStyle = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Rtl),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onClose) { Text("إلغاء", fontSize = 12.sp) }
            TextButton(onClick = onSearch) {
                Text("ابحث بالجذر", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        note?.let {
            Text(
                it,
                fontSize = 11.sp,
                color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
    }
}
