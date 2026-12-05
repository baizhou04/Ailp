package com.chayu.ainv.ui.plugin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.chayu.ainv.core.plugin.PluginRuntime
import com.chayu.ainv.ui.settings.Pill
import com.chayu.ainv.ui.settings.SettingsDimen
import com.chayu.ainv.ui.settings.SettingsGroup
import com.chayu.ainv.ui.settings.SettingsGroupHeader
import com.chayu.ainv.ui.settings.settingsPageBackground
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsAccentSoft
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary
import com.chayu.plugin.api.PluginPanel
import kotlinx.coroutines.delay

/**
 * 插件自带面板：数据由插件产出、这里只负责渲染，插件不直接依赖界面代码。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginPanelScreen(
    id: String,
    title: String,
    onBack: () -> Unit
) {
    var panel by remember(id) { mutableStateOf(PluginRuntime.panel(id)) }
    androidx.compose.runtime.LaunchedEffect(id) {
        while (true) {
            panel = PluginRuntime.panel(id)
            delay(2000)
        }
    }

    Scaffold(
        containerColor = settingsPageBackground(),
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleMedium, color = SettingsTextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = settingsPageBackground())
            )
        }
    ) { padding ->
        val data = panel
        if (data == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("插件没有提供面板，或插件当前未运行", color = SettingsTextTertiary)
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SettingsDimen.PagePadding, vertical = 8.dp)
        ) {
            Text(
                text = data.title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
                color = SettingsTextPrimary
            )
            if (data.subtitle.isNotBlank()) {
                Text(
                    text = data.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextSecondary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            data.sections.forEach { section ->
                SettingsGroupHeader(section.title)
                SettingsGroup {
                    Column(
                        Modifier.padding(
                            horizontal = SettingsDimen.RowHorizontal,
                            vertical = SettingsDimen.RowVertical
                        )
                    ) {
                        section.items.forEach { item ->
                            Column(Modifier.padding(vertical = 4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        item.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SettingsTextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (item.value.isNotBlank()) {
                                        if (item.highlight) {
                                            Pill(
                                                text = item.value,
                                                textColor = SettingsAccent,
                                                backgroundColor = SettingsAccentSoft
                                            )
                                        } else {
                                            Text(
                                                item.value,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = SettingsTextSecondary
                                            )
                                        }
                                    }
                                }
                                item.progress?.let { progress ->
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .background(SettingsAccentSoft, RoundedCornerShape(3.dp))
                                    ) {
                                        if (progress > 0f) {
                                            androidx.compose.foundation.layout.Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                                                    .height(6.dp)
                                                    .background(SettingsAccent, RoundedCornerShape(3.dp))
                                            )
                                        }
                                    }
                                }
                                if (item.hint.isNotBlank()) {
                                    Text(
                                        item.hint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SettingsTextTertiary,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                        if (section.note.isNotBlank()) {
                            Text(
                                section.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = SettingsTextTertiary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}
