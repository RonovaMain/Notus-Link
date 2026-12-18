package dev.ronova.notus.link.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ronova.notus.link.MainViewModel
import dev.ronova.notus.link.R

private const val REPO_URL = "https://github.com/RonovaMain/Notus-Link"
private const val AUTHOR_URL = "https://github.com/RonovaMain"
private const val DONATE_URL = "https://boosty.to/ronovamain/donate"

@Composable
private fun themeLabel(key: String): String = when (key) {
    "notus" -> stringResource(R.string.theme_notus)
    "graphite" -> stringResource(R.string.theme_graphite)
    "ash" -> stringResource(R.string.theme_ash)
    "amoled" -> stringResource(R.string.theme_amoled)
    "ocean" -> stringResource(R.string.theme_ocean)
    "forest" -> stringResource(R.string.theme_forest)
    "rose" -> stringResource(R.string.theme_rose)
    "aurora" -> stringResource(R.string.theme_aurora)
    "dark" -> stringResource(R.string.theme_dark)
    "cloud" -> stringResource(R.string.theme_cloud)
    "cream" -> stringResource(R.string.theme_cream)
    else -> stringResource(R.string.theme_light)
}

@Composable
private fun accentLabel(key: String): String = when (key) {
    "violet" -> stringResource(R.string.accent_violet)
    "cyan" -> stringResource(R.string.accent_cyan)
    "green" -> stringResource(R.string.accent_green)
    "orange" -> stringResource(R.string.accent_orange)
    "pink" -> stringResource(R.string.accent_pink)
    "coral" -> stringResource(R.string.accent_coral)
    "sky" -> stringResource(R.string.accent_sky)
    "blue" -> stringResource(R.string.accent_blue)
    "teal" -> stringResource(R.string.accent_teal)
    "amber" -> stringResource(R.string.accent_amber)
    else -> stringResource(R.string.accent_rose)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var confirmDeleteAll by remember { mutableStateOf(false) }
    val version = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.surface),
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionTitle(stringResource(R.string.appearance))
            Text(stringResource(R.string.default_theme_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleSmall)
            for (row in Palettes.themes.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (t in row) {
                        ThemeCard(t, selected = vm.themeKey == t.key, modifier = Modifier.weight(1f)) { vm.setTheme(t.key, t.accent) }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            Text(stringResource(R.string.accent), style = MaterialTheme.typography.titleSmall)
            val currentTheme = Palettes.theme(vm.themeKey)
            val names = Palettes.accents.keys.toList()
            for (row in names.chunked(6)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (name in row) {
                        val color = Palettes.accents.getValue(name)
                        val selected = Palettes.accentColor(vm.accentKey, currentTheme) == color
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.onBackground else p.border, CircleShape)
                                .clickable { vm.setAccent(name) },
                        )
                    }
                }
            }
            Text(accentLabel(vm.accentKey), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Spacer(Modifier.height(8.dp))
            SectionTitle(stringResource(R.string.voice))
            Text(stringResource(R.string.voice_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((code, label) in listOf("auto" to R.string.think_auto, "ru" to R.string.lang_ru, "en" to R.string.lang_en)) {
                    FilterChip(selected = vm.local.voiceLanguage == code, onClick = { vm.local.setLanguage(code) }, label = { Text(stringResource(label)) })
                }
            }

            Spacer(Modifier.height(8.dp))
            SectionTitle(stringResource(R.string.data))
            Text(stringResource(R.string.privacy_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { confirmDeleteAll = true }) { Text(stringResource(R.string.delete_all)) }

            Spacer(Modifier.height(8.dp))
            SectionTitle(stringResource(R.string.about))
            Row(verticalAlignment = Alignment.CenterVertically) {
                NotusLogo(56.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.version) + " " + version, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(stringResource(R.string.about_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LinkRow(stringResource(R.string.developer), "Ronova") { openUrl(context, AUTHOR_URL) }
            LinkRow(stringResource(R.string.github), stringResource(R.string.github_sub)) { openUrl(context, REPO_URL) }
            LinkRow(stringResource(R.string.support_project), stringResource(R.string.support_sub)) { openUrl(context, DONATE_URL) }
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            text = { Text(stringResource(R.string.delete_all_q)) },
            confirmButton = { TextButton(onClick = { vm.deleteAllChats(); confirmDeleteAll = false }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = LocalAccent.current.accent)
}

@Composable
private fun ThemeCard(t: NotusPalette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val accentColor = Palettes.accents[t.accent] ?: LocalAccent.current.accent
    Surface(
        color = t.bg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (selected) 3.dp else 1.dp, if (selected) LocalAccent.current.accent else t.border),
        modifier = modifier.clickable { onClick() },
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(accentColor))
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(t.surface2))
            }
            Box(Modifier.fillMaxWidth(0.7f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(t.userBubble))
            Text(themeLabel(t.key), style = MaterialTheme.typography.labelMedium, color = t.text)
        }
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Surface(
        color = p.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, p.border),
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
