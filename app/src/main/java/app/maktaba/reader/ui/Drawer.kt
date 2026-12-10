package app.maktaba.reader.ui

import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.maktaba.reader.R
import androidx.compose.ui.unit.sp

/**
 * The drawer: the windows he keeps, in his order, then الإعدادات below the divider. الإضافات is not
 * here; it lives inside settings.
 * The names of the built-in windows are the ones he wrote on his design; a window he creates shows
 * the name he typed.
 */
@Composable
fun MaktabaDrawer(
    windows: List<Window>,
    currentId: String?,
    onPick: (Window) -> Unit,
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
        // The same master as the app icon and the library header: the mark, the wordmark and the
        // line under it, taken from his artwork rather than retyped.
        Image(
            painter = painterResource(R.drawable.lockup),
            // At night his artwork's own brown sits on his brown ground at 1.07:1. The same shapes
            // are drawn in beige instead; by day the artwork is untouched.
            colorFilter = if (MaktabaPalette.night) ColorFilter.tint(MarkInk) else null,
            contentDescription = "المكتبة، تطبيق القراءة",
            modifier = Modifier
                .width(150.dp)
                .padding(top = 22.dp, bottom = 18.dp, start = 6.dp),
        )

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

        HorizontalDivider(color = Border, thickness = 1.dp)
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
                if (active) RowActive else Cream,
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
            tint = if (active) Accent else Charcoal,
            modifier = Modifier.size(24.dp),
        )
    }
}
