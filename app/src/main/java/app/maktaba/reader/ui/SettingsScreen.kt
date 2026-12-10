package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
 * Settings, and the window set it controls: every window with a check that shows or hides it in the
 * drawer, a plus that creates a new one, and a long press on a window he created to delete it.
 * Hiding is reversible; deleting a window he created is not, so it asks first.
 */
@Composable
fun SettingsScreen(
    windows: WindowPrefs,
    onMenu: () -> Unit,
    onPlugins: () -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Window?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .systemBarsPadding(),
    ) {
        TopBar(onMenu = onMenu, onPlugins = onPlugins, title = "الإعدادات")

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "النوافذ",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = Charcoal,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .size(38.dp)
                        .background(CreamDeep, CircleShape)
                        .clickable { adding = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "أضف نافذة",
                        tint = Charcoal,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("اختر ما يظهر في القائمة", fontSize = 13.sp, color = Soft)
            Spacer(Modifier.height(14.dp))

            windows.windows.forEach { window ->
                WindowRow(
                    window = window,
                    checked = window.shown,
                    onCheckedChange = { windows.setShown(window.id, it) },
                    onLongPress = { if (!window.builtIn) deleting = window },
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (adding) {
        AddWindowDialog(
            onDismiss = { adding = false },
            onCreate = { name, icon ->
                windows.add(name, icon)
                adding = false
            },
        )
    }

    deleting?.let { window ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Cream,
            title = { Text("حذف «${window.label}»؟", color = Charcoal) },
            text = { Text("تُحذف هذه النافذة من القائمة نهائيًا.", color = Charcoal) },
            confirmButton = {
                TextButton(onClick = {
                    windows.delete(window.id)
                    deleting = null
                }) { Text("حذف", color = Terracotta) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("إلغاء", color = Charcoal) }
            },
        )
    }
}

@Composable
private fun WindowRow(
    window: Window,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onLongPress: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(CreamDeep.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .combinedClickable(onClick = { onCheckedChange(!checked) }, onLongClick = onLongPress)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Column(Modifier.weight(1f)) {
            Text(window.label, fontSize = 17.sp, color = Charcoal)
            if (window.home) {
                Text("نافذة البداية", fontSize = 12.sp, color = Soft)
            }
        }
        Icon(
            WindowIcons.of(window.icon),
            contentDescription = null,
            tint = if (checked) Terracotta else Soft,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Checkbox(
            checked = checked,
            onCheckedChange = { onCheckedChange(it) },
            enabled = !window.home,
            colors = CheckboxDefaults.colors(
                checkedColor = Terracotta,
                uncheckedColor = Soft,
                checkmarkColor = Cream,
            ),
        )
    }
}

/** A name he types and an icon he picks; nothing is created until both are there. */
@Composable
private fun AddWindowDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(WindowIcons.all.first().first) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Cream,
        title = { Text("نافذة جديدة", color = Charcoal) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم النافذة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text("الأيقونة", fontSize = 13.sp, color = Soft)
                Spacer(Modifier.height(8.dp))
                WindowIcons.all.chunked(5).forEach { row ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { (key, vector) ->
                            val chosen = key == icon
                            Box(
                                Modifier
                                    .size(44.dp)
                                    .background(
                                        if (chosen) Terracotta else CreamDeep,
                                        RoundedCornerShape(12.dp),
                                    )
                                    .clickable { icon = key },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    vector,
                                    contentDescription = null,
                                    tint = if (chosen) Cream else Charcoal,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name, icon) },
                enabled = name.isNotBlank(),
            ) { Text("إضافة", color = if (name.isNotBlank()) Terracotta else Soft) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء", color = Charcoal) }
        },
    )
}
