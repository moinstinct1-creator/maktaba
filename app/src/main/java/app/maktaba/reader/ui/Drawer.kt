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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The drawer's destinations, in his own words and his own order. Nothing is invented here: the
 * names are the ones written on his design, and a destination without a screen behind it opens an
 * empty page carrying its name until he says what it should do.
 */
enum class Destination(val label: String, val icon: ImageVector) {
    Reading("يُقرأ", Icons.Outlined.MenuBook),
    Favorites("المفضلة", Icons.Outlined.StarBorder),
    ReadLater("لاحقًا", Icons.Outlined.Schedule),
    Finished("المقروء", Icons.Outlined.DoneAll),
    Authors("المؤلفون", Icons.Outlined.PersonOutline),
    Collections("المجموعات", Icons.Outlined.LibraryBooks),
    Formats("الصيغ", Icons.Outlined.Layers),
    Folders("المجلدات", Icons.Outlined.FolderOpen),
    Trash("المحذوفات", Icons.Outlined.DeleteOutline),
    Plugins("الإضافات", Icons.Outlined.Extension),
    Settings("الإعدادات", Icons.Outlined.Settings);

    /** Windows he can add to or remove from the drawer from settings. */
    val isWindow: Boolean get() = this != Plugins && this != Settings

    /** The window the app opens on; it is always in the drawer. */
    val isHome: Boolean get() = this == Reading
}

@Composable
fun MaktabaDrawer(
    current: Destination,
    shown: List<Destination>,
    onPick: (Destination) -> Unit,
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

        shown.filter { it.isWindow }.forEach { destination ->
            DrawerRow(destination, destination == current) { onPick(destination) }
        }

        Spacer(Modifier.weight(1f))
        HorizontalDivider(color = CreamDeep, thickness = 1.dp)
        DrawerRow(Destination.Plugins, current == Destination.Plugins) {
            onPick(Destination.Plugins)
        }
        DrawerRow(Destination.Settings, current == Destination.Settings) {
            onPick(Destination.Settings)
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun DrawerRow(destination: Destination, active: Boolean, onClick: () -> Unit) {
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
            destination.label,
            fontSize = 17.sp,
            color = Charcoal,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Start,
        )
        Spacer(Modifier.width(14.dp))
        Icon(
            destination.icon,
            contentDescription = null,
            tint = if (active) Terracotta else Charcoal,
            modifier = Modifier.size(24.dp),
        )
    }
}
