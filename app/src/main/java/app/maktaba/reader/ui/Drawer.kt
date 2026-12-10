package app.maktaba.reader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The drawer: the windows he keeps, in his order, then الإضافات and الإعدادات below the divider.
 * The names of the built-in windows are the ones he wrote on his design; a window he creates shows
 * the name he typed.
 */
@Composable
fun MaktabaDrawer(
    windows: List<Window>,
    currentId: String?,
    onPick: (Window) -> Unit,
    onPlugins: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxHeight()
            .width(300.dp)
            .background(Cream)
            .padding(horizontal = 14.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 28.dp, bottom = 22.dp, start = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(56.dp)
                    .background(CreamDeep, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.MenuBook,
                    contentDescription = null,
                    tint = Terracotta,
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "المكتبة",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = Charcoal,
                )
                Text("تطبيق القراءة", fontSize = 13.sp, color = Soft)
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            windows.filter { it.shown }.forEach { window ->
                DrawerRow(window.label, WindowIcons.of(window.icon), window.id == currentId) {
                    onPick(window)
                }
            }
        }

        HorizontalDivider(color = CreamDeep, thickness = 1.dp)
        DrawerRow("الإضافات", Icons.Outlined.Extension, false, onPlugins)
        DrawerRow("الإعدادات", Icons.Outlined.Settings, false, onSettings)
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun DrawerRow(label: String, icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(
                if (active) CreamDeep else Cream,
                RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Text(
            label,
            fontSize = 17.sp,
            color = Charcoal,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Start,
        )
        Spacer(Modifier.width(14.dp))
        Icon(
            icon,
            contentDescription = null,
            tint = if (active) Terracotta else Charcoal,
            modifier = Modifier.size(24.dp),
        )
    }
}
