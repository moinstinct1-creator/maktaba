package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.systemBarsPadding

/**
 * Settings, and the one thing it controls for now: which windows the drawer shows.
 * Turning a window off takes it out of the drawer; turning it back on puts it back. The window the
 * app opens on stays, so the app can never start with nothing to show.
 */
@Composable
fun SettingsScreen(
    windows: WindowPrefs,
    onMenu: () -> Unit,
    onPlugins: () -> Unit,
) {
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
            Text("النوافذ", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Charcoal)
            Spacer(Modifier.height(4.dp))
            Text("اختر ما يظهر في القائمة", fontSize = 13.sp, color = Soft)
            Spacer(Modifier.height(14.dp))

            Destination.entries.filter { it.isWindow }.forEach { destination ->
                WindowRow(
                    destination = destination,
                    checked = windows.isShown(destination),
                    fixed = destination.isHome,
                    onCheckedChange = { windows.toggle(destination) },
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun WindowRow(
    destination: Destination,
    checked: Boolean,
    fixed: Boolean,
    onCheckedChange: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(CreamDeep.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Column(Modifier.weight(1f)) {
            Text(destination.label, fontSize = 17.sp, color = Charcoal)
            if (fixed) {
                Text("نافذة البداية", fontSize = 12.sp, color = Soft)
            }
        }
        Icon(
            destination.icon,
            contentDescription = null,
            tint = if (checked) Terracotta else Soft,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Switch(
            checked = checked,
            onCheckedChange = { onCheckedChange() },
            enabled = !fixed,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Cream,
                checkedTrackColor = Terracotta,
                uncheckedThumbColor = Soft,
                uncheckedTrackColor = CreamDeep,
            ),
        )
    }
}
