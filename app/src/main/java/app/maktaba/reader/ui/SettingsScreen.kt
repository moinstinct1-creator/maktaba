package app.maktaba.reader.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.safeDrawingPadding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import app.maktaba.reader.data.Library
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Settings, and the window set it controls: every window with a check that shows or hides it in the
 * drawer, and a long press on a window he made to move it to «المحذوفات».
 */
@Composable
fun SettingsScreen(
    library: Library,
    prefs: ReaderPrefs,
    zones: ZonePrefs,
    onMenu: () -> Unit,
    onPlugins: () -> Unit,
) {
    var turning by remember { mutableStateOf(false) }
    var zonesOpen by remember { mutableStateOf(false) }
    var fontsOpen by remember { mutableStateOf(false) }
    var coloursOpen by remember { mutableStateOf(false) }
    var uiColoursOpen by remember { mutableStateOf(false) }
    var storageOpen by remember { mutableStateOf(false) }
    var scanOpen by remember { mutableStateOf(false) }
    var dictOpen by remember { mutableStateOf(false) }
    var ocrOpen by remember { mutableStateOf(false) }
    // The total sits on the settings row itself; it is re-measured after anything is cleared.
    var storageTotal by remember { mutableStateOf<Long?>(null) }
    var storageVersion by remember { mutableStateOf(0) }
    LaunchedEffect(storageVersion) { storageTotal = library.storageReport().totalBytes }

    if (coloursOpen) {
        CustomColoursScreen(prefs = prefs, onBack = { coloursOpen = false })
        return
    }

    if (uiColoursOpen) {
        InterfaceColoursScreen(onBack = { uiColoursOpen = false })
        return
    }

    if (storageOpen) {
        StorageScreen(
            library = library,
            onBack = { storageOpen = false },
            onCleared = { storageVersion++ },
        )
        return
    }

    if (scanOpen) {
        ScanScreen(library = library, onMenu = onMenu, onBack = { scanOpen = false })
        return
    }

    if (dictOpen) {
        DictionariesScreen(onMenu = onMenu, onBack = { dictOpen = false })
        return
    }

    if (ocrOpen) {
        OcrScreen(onMenu = onMenu, onBack = { ocrOpen = false })
        return
    }

    if (fontsOpen) {
        FontsScreen(prefs = prefs, onMenu = onMenu, onBack = { fontsOpen = false })
        return
    }

    if (zonesOpen) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Cream)
                .safeDrawingPadding(),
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
                .safeDrawingPadding(),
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
                    // His own line, in his own words.
                    subtitle = "قلِّب الصفحة باللمس أو أزرار الصوت",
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
                        .background(Panel, RoundedCornerShape(14.dp))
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
            .safeDrawingPadding(),
    ) {
        TopBar(onMenu = onMenu, title = "الإعدادات")

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Text(
                "المظهر",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Charcoal,
            )
            Spacer(Modifier.height(6.dp))
            AppearanceRow(prefs.appNight) { prefs.chooseAppNight(it) }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
                    .clickable { uiColoursOpen = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("ألوان الواجهة", fontSize = 17.sp, color = Charcoal, modifier = Modifier.weight(1f))
                Text("‹", fontSize = 20.sp, color = Soft)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
                    .clickable { storageOpen = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("المساحة", fontSize = 17.sp, color = Charcoal, modifier = Modifier.weight(1f))
                Text(
                    storageTotal?.let { humanSize(it) } ?: "…",
                    fontSize = 13.sp,
                    color = Soft,
                )
                Spacer(Modifier.width(8.dp))
                Text("‹", fontSize = 20.sp, color = Soft)
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "المكتبة",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Charcoal,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
                    .clickable { scanOpen = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("البحث عن ملفات", fontSize = 17.sp, color = Charcoal)
                    Text(
                        "يقرأ مجلداتك وملفات الجهاز، ويضيف ما يجده من كتب.",
                        fontSize = 12.sp,
                        color = Soft,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text("‹", fontSize = 20.sp, color = Soft)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
                    .clickable { dictOpen = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("القواميس", fontSize = 17.sp, color = Charcoal)
                    Text(
                        "قاموس يُنزَّل مرة واحدة، ثم يُقرأ من الهاتف بلا شبكة.",
                        fontSize = 12.sp,
                        color = Soft,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text("‹", fontSize = 20.sp, color = Soft)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
                    .clickable { ocrOpen = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("النصّاص", fontSize = 17.sp, color = Charcoal)
                    Text(
                        "يقرأ صفحات الملفات الممسوحة، فتصير كلماتها تُحدَّد وتُعلَّم.",
                        fontSize = 12.sp,
                        color = Soft,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text("‹", fontSize = 20.sp, color = Soft)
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
                    .background(Panel, RoundedCornerShape(14.dp))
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
                // The reader's own panel carries these three groups; they are here as well, reading
                // and writing the same saved values, so a value can never disagree with itself.
                Spacer(Modifier.height(14.dp))
                ReaderGroup("الخط")
                FontSizeControl(prefs, null) {}
                FontWeightControl(prefs) {}
                FontFamilyControl(prefs) {}
                ReaderGroup("الصفحة")
                LineSpacingControl(prefs) {}
                ReaderGroup("المظهر")
                ThemeControl(prefs) {}
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clickable { coloursOpen = true }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("ألوان القراءة", fontSize = 15.sp, color = Charcoal, modifier = Modifier.weight(1f))
                    Text("‹", fontSize = 18.sp, color = Soft)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
                    .clickable { fontsOpen = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("الخطوط", fontSize = 17.sp, color = Charcoal, modifier = Modifier.weight(1f))
                Text("‹", fontSize = 20.sp, color = Soft)
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(14.dp))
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
}

/**
 * The page as he has cut it: every zone drawn where it lies, tinted, with its name on it. It is
 * drawn on a canvas in plain pixel coordinates, so the drawing never depends on the reading
 * direction: laying the zones out as views put the left zone at the right edge and pushed the right
 * one off the screen once the whole screen was right-to-left.
 */
@Composable
private fun ZoneMap(zones: List<TouchZone>) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 10.sp, color = Charcoal)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(MAP_HEIGHT)
            .clip(RoundedCornerShape(14.dp)),
    ) {
        val width = size.width
        val height = size.height
        val page = CornerRadius(10.dp.toPx(), 10.dp.toPx())
        drawRoundRect(color = Cream, size = size, cornerRadius = page)
        drawRoundRect(
            color = Soft.copy(alpha = 0.45f),
            size = size,
            cornerRadius = page,
            style = Stroke(width = 1.dp.toPx()),
        )

        zones.forEach { zone ->
            val zoneWidth = width * (zone.widthPercent.coerceIn(5, 100) / 100f)
            val zoneHeight = height * (zone.heightPercent.coerceIn(5, 100) / 100f)
            val left = when (zone.id) {
                "left", "topLeft" -> 0f
                "right", "topRight" -> width - zoneWidth
                else -> (width - zoneWidth) / 2f
            }
            val top = when (zone.id) {
                "topLeft", "topRight" -> 0f
                else -> (height - zoneHeight) / 2f
            }
            val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            val quiet = zone.action == ZoneAction.None
            drawRoundRect(
                color = if (quiet) Soft.copy(alpha = 0.10f) else terracottaWash(0.20f),
                topLeft = Offset(left, top),
                size = Size(zoneWidth, zoneHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = if (quiet) Soft.copy(alpha = 0.35f) else terracottaWash(0.65f),
                topLeft = Offset(left, top),
                size = Size(zoneWidth, zoneHeight),
                cornerRadius = corner,
                style = Stroke(width = 1.dp.toPx()),
            )
            val label = measurer.measure(zone.label, labelStyle)
            drawText(
                textLayoutResult = label,
                topLeft = Offset(
                    left + ((zoneWidth - label.size.width) / 2f).coerceAtLeast(2.dp.toPx()),
                    top + ((zoneHeight - label.size.height) / 2f).coerceAtLeast(2.dp.toPx()),
                ),
            )
        }
    }
}

private val MAP_HEIGHT = 150.dp

/** One touch zone: what it does, and how much of the page it takes. */
@Composable
private fun ZoneCard(zone: TouchZone, zones: ZonePrefs) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(14.dp))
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
                                if (zone.action == action) Accent else Panel,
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
            colors = maktabaSliderColors(),
            value = zone.widthPercent.toFloat(),
            onValueChange = { zones.setSize(zone.id, it.toInt(), zone.heightPercent) },
            valueRange = 5f..100f,
        )
        Text("الارتفاع: ${zone.heightPercent}٪", fontSize = 12.sp, color = Soft)
        Slider(
            colors = maktabaSliderColors(),
            value = zone.heightPercent.toFloat(),
            onValueChange = { zones.setSize(zone.id, zone.widthPercent, it.toInt()) },
            valueRange = 5f..100f,
        )
    }
}

/**
 * The app's appearance, in his three words. "تلقائي" follows the phone's own setting, so the app is
 * dark in the phone's dark hours without him opening this page; the other two hold one palette
 * whatever the phone does.
 */
@Composable
private fun AppearanceRow(value: String, onPick: (String) -> Unit) {
    val options = listOf("auto" to "تلقائي", "day" to "نهاري", "night" to "ليلي")
    Row(
        Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("وضع العرض", fontSize = 16.sp, color = Charcoal, modifier = Modifier.weight(1f))
        options.forEach { (key, label) ->
            val chosen = key == value
            Text(
                label,
                fontSize = 14.sp,
                // The chosen cell is his terracotta with the ground's colour on it, which stays
                // readable in both palettes because both of those colours turn together.
                color = if (chosen) Cream else Soft,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (chosen) Accent else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onPick(key) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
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
            .background(Panel, RoundedCornerShape(14.dp))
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
