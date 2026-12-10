package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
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
 * A window is made from three things he gives: its name, what it is for, and the shape of its symbol.
 * The creator asks for all three, so a window can never be blank.
 */
private const val CAN_CREATE_WINDOWS = true

/**
 * Settings, and the window set it controls: every window with a check that shows or hides it in the
 * drawer, and a long press on a window he made to move it to «المحذوفات».
 */
@Composable
fun SettingsScreen(
    windows: WindowPrefs,
    prefs: ReaderPrefs,
    zones: ZonePrefs,
    onMenu: () -> Unit,
    onPlugins: () -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Window?>(null) }
    var turning by remember { mutableStateOf(false) }
    var zonesOpen by remember { mutableStateOf(false) }

    if (zonesOpen) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Cream)
                .systemBarsPadding(),
        ) {
            TopBar(onMenu = onMenu, title = "التقليب اللمسي", onBack = { zonesOpen = false })
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                ZoneMap(zones.zones)
                Spacer(Modifier.height(14.dp))
                zones.zones.forEach { zone ->
                    ZoneCard(zone, zones)
                    Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(24.dp))
            }
        }
        return
    }

    if (turning) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Cream)
                .systemBarsPadding(),
        ) {
            TopBar(onMenu = onMenu, title = "التقليب ومؤشر الصفحات", onBack = { turning = false })
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
            ) {
                Spacer(Modifier.height(10.dp))
                SwitchRow(
                    title = "تقليب متحرك",
                    subtitle = "قم بعرض التقليب المتحرك عند التقليب بواسطة أزرار الصوت وباللمس",
                    checked = prefs.animatedTurns,
                    onChange = { prefs.chooseAnimatedTurns(it) },
                )
                SwitchRow(
                    title = "أزرار الصوت",
                    subtitle = "استخدم أزرار الصوت لقلب الصفحات",
                    checked = prefs.volumeKeys,
                    onChange = { prefs.chooseVolumeKeys(it) },
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .background(CreamDeep.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .clickable { zonesOpen = true }
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("التقليب اللمسي", fontSize = 16.sp, color = Charcoal, modifier = Modifier.weight(1f))
                    Text("‹", fontSize = 20.sp, color = Soft)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream)
            .systemBarsPadding(),
    ) {
        TopBar(onMenu = onMenu, title = "الإعدادات")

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
                if (CAN_CREATE_WINDOWS) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .background(CreamDeep, CircleShape)
                            .clickable { adding = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "إضافة نافذة",
                            tint = Charcoal,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(Words.WINDOWS_SUBTITLE, fontSize = 13.sp, color = Soft)
            Spacer(Modifier.height(14.dp))

            windows.windows.filterNot { it.trashed }.forEach { window ->
                WindowRow(
                    window = window,
                    checked = window.shown,
                    onCheckedChange = { windows.setShown(window.id, it) },
                    onLongPress = {
                        if (!window.builtIn && !window.home) deleting = window
                    },
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "القراءة",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Charcoal,
            )
            Spacer(Modifier.height(6.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(CreamDeep.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                // These are the page's own settings, not something changed mid-sentence; the panel
                // at the reader keeps what he changes while reading.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { turning = true }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("التقليب ومؤشر الصفحات", fontSize = 16.sp, color = Charcoal, modifier = Modifier.weight(1f))
                    Text("‹", fontSize = 20.sp, color = Soft)
                }
                Spacer(Modifier.height(6.dp))
                LayoutModeControl(prefs) {}
                Spacer(Modifier.height(10.dp))
                DirectionControl(prefs) {}
                Spacer(Modifier.height(10.dp))
                TextAlignControl(prefs) {}
                Spacer(Modifier.height(10.dp))
                MarginsControl(prefs) {}
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        "وضع ملء الشاشة",
                        fontSize = 16.sp,
                        color = Charcoal,
                        modifier = Modifier.weight(1f),
                    )
                    Checkbox(
                        checked = prefs.fullscreen,
                        onCheckedChange = { prefs.chooseFullscreen(it) },
                        colors = CheckboxDefaults.colors(
                            checkedColor = Terracotta,
                            uncheckedColor = Soft,
                            checkmarkColor = Cream,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(CreamDeep.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clickable { onPlugins() }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    "الإضافات",
                    fontSize = 17.sp,
                    color = Charcoal,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Outlined.Extension,
                    contentDescription = null,
                    tint = Charcoal,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (adding) {
        AddWindowDialog(
            onDismiss = { adding = false },
            onCreate = { name, what, icon ->
                windows.add(name, what, icon)
                adding = false
            },
        )
    }

    deleting?.let { window ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Cream,
            title = { Text(Words.deleteQuestion(window.label), color = Charcoal) },
            confirmButton = {
                TextButton(onClick = {
                    windows.trash(window.id)
                    deleting = null
                }) { Text(Words.DELETE, color = Terracotta) }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(Words.CANCEL, color = Charcoal) }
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
        Text(
            window.label,
            fontSize = 17.sp,
            color = Charcoal,
            modifier = Modifier.weight(1f),
        )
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

/**
 * The page as he has cut it: every zone drawn where it lies, with its name on it. It answers the
 * question the sliders cannot: which part of the page does this zone take?
 */
@Composable
private fun ZoneMap(zones: List<TouchZone>) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.5f)
            .background(CreamDeep.copy(alpha = 0.30f), RoundedCornerShape(14.dp)),
    ) {
        val pageWidth = maxWidth
        val pageHeight = maxHeight
        zones.forEach { zone ->
            val zoneWidth = pageWidth * (zone.widthPercent.coerceIn(5, 100) / 100f)
            val zoneHeight = pageHeight * (zone.heightPercent.coerceIn(5, 100) / 100f)
            val left = when (zone.id) {
                "left", "topLeft" -> 0.dp
                "right", "topRight" -> pageWidth - zoneWidth
                else -> (pageWidth - zoneWidth) / 2f
            }
            val top = when (zone.id) {
                "topLeft", "topRight" -> 0.dp
                else -> (pageHeight - zoneHeight) / 2f
            }
            Box(
                Modifier
                    .absoluteOffset(left, top)
                    .size(zoneWidth, zoneHeight)
                    .border(1.dp, Soft, RoundedCornerShape(8.dp))
                    .padding(6.dp),
            ) {
                Text(
                    text = zone.label,
                    fontSize = 11.sp,
                    color = if (zone.action == ZoneAction.None) Soft else Charcoal,
                    maxLines = 1,
                )
            }
        }
    }
}

/** One touch zone: what it does, and how much of the page it takes. */
@Composable
private fun ZoneCard(zone: TouchZone, zones: ZonePrefs) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(CreamDeep.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(zone.label, fontSize = 16.sp, color = Charcoal)
        Spacer(Modifier.height(6.dp))
        ZoneAction.entries.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 3.dp)) {
                row.forEach { action ->
                    Text(
                        action.label,
                        fontSize = 13.sp,
                        color = if (zone.action == action) Cream else Charcoal,
                        modifier = Modifier
                            .background(
                                if (zone.action == action) Terracotta else Cream,
                                RoundedCornerShape(9.dp),
                            )
                            .clickable { zones.setAction(zone.id, action) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("العرض: ${zone.widthPercent}٪", fontSize = 12.sp, color = Soft)
        Slider(
            value = zone.widthPercent.toFloat(),
            onValueChange = { zones.setSize(zone.id, it.toInt(), zone.heightPercent) },
            valueRange = 5f..100f,
        )
        Text("الارتفاع: ${zone.heightPercent}٪", fontSize = 12.sp, color = Soft)
        Slider(
            value = zone.heightPercent.toFloat(),
            onValueChange = { zones.setSize(zone.id, zone.widthPercent, it.toInt()) },
            valueRange = 5f..100f,
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(CreamDeep.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, color = Charcoal)
            Text(subtitle, fontSize = 12.sp, color = Soft)
        }
        Spacer(Modifier.width(10.dp))
        Checkbox(
            checked = checked,
            onCheckedChange = { onChange(it) },
            colors = CheckboxDefaults.colors(
                checkedColor = Terracotta,
                uncheckedColor = Soft,
                checkmarkColor = Cream,
            ),
        )
    }
}

/** A name he types and a symbol he picks. Provisional words: «رمز» is not his yet. */
@Composable
private fun AddWindowDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var what by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf(WindowIcons.all.first().first) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Cream,
        title = { Text(Words.ADD_WINDOW, color = Charcoal) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(Words.WINDOW_NAME) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = what,
                    onValueChange = { what = it },
                    label = { Text(Words.WINDOW_FUNCTION) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text(Words.ICON, fontSize = 13.sp, color = Soft)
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
                onClick = { onCreate(name, what, icon) },
                enabled = name.isNotBlank() && what.isNotBlank(),
            ) { Text(Words.ADD, color = if (name.isNotBlank() && what.isNotBlank()) Terracotta else Soft) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Words.CANCEL, color = Charcoal) }
        },
    )
}
