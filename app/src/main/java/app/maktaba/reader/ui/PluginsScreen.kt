package app.maktaba.reader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.maktaba.reader.data.Library
import app.maktaba.reader.data.Plugin
import kotlinx.coroutines.launch

@Composable
fun PluginsScreen(library: Library, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val plugins by library.plugins.collectAsState(initial = emptyList())
    var message by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = library.installPlugin(uri)
                message = result.fold(
                    onSuccess = { "تمّت إضافة ${it.name}" },
                    onFailure = { it.message ?: "تعذّرت إضافة الإضافة" },
                )
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Paper)
            .systemBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Ink)
            }
            Text(
                "الإضافات",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Ink,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("أضف إضافة") }
        }

        Text(
            "الإضافة ملف واحد بتنزّله من برّه وتفتحه من هنا. كل إضافة بتقول إيه اللي عايزة توصله، " +
                "وإنت اللي بتشغّلها أو تقفلها. مفيش إضافة بتشوف كتبك غير بالصلاحيات اللي بتوافق عليها.",
            Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
        )

        message?.let {
            Text(
                it,
                Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Leather,
            )
        }

        if (plugins.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("مفيش إضافات مركّبة", style = MaterialTheme.typography.titleMedium, color = Ink)
                Spacer(Modifier.height(6.dp))
                Text("لمّا تنزّل إضافة، اضغط «أضف إضافة» واختار الملف", color = Muted)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                items(plugins, key = { it.id }) { plugin ->
                    PluginRow(
                        plugin = plugin,
                        onToggle = { enabled ->
                            scope.launch { library.setPluginEnabled(plugin.id, enabled) }
                        },
                        onRemove = {
                            scope.launch {
                                library.removePlugin(plugin.id)
                                message = "اتشالت ${plugin.name}"
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginRow(plugin: Plugin, onToggle: (Boolean) -> Unit, onRemove: () -> Unit) {
    Surface(
        color = PaperDeep,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(plugin.name, style = MaterialTheme.typography.titleSmall, color = Ink)
                    Text(
                        "نسخة ${plugin.version}" + if (plugin.description.isNotBlank()) " · ${plugin.description}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted,
                    )
                }
                Switch(checked = plugin.enabled, onCheckedChange = onToggle)
            }
            if (plugin.capabilities.isNotBlank()) {
                Text(
                    "الصلاحيات: " + plugin.capabilities.split(",").joinToString("، "),
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted,
                )
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onRemove) { Text("شيلها", color = Color0) }
            }
        }
    }
}

private val Color0 = androidx.compose.ui.graphics.Color(0xFF8B3A3A)
