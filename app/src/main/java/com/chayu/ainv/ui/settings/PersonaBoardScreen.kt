package com.chayu.ainv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.data.persona.PersonaBonds
import com.chayu.ainv.data.persona.PersonaPrompt
import com.chayu.ainv.data.persona.PersonaRelations
import com.chayu.ainv.data.persona.PersonaStages
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsAccentSoft
import com.chayu.ainv.ui.theme.SettingsCard
import com.chayu.ainv.ui.theme.SettingsCardBorder
import com.chayu.ainv.ui.theme.SettingsDanger
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 实时看板：关系、亲密度、她的性格与成长时间线，全部只读 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonaBoardScreen(onBack: () -> Unit, vm: PersonaViewModel = viewModel()) {
    val persona by vm.profile.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis()

    Scaffold(
        containerColor = settingsPageBackground(),
        topBar = {
            TopAppBar(
                title = { Text("实时看板", color = SettingsTextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = settingsPageBackground(),
                    titleContentColor = SettingsTextPrimary
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SettingsDimen.PagePadding)
        ) {
            val neglect = PersonaPrompt.neglectAt(persona, now)
            BoardCard(title = "她现在的情绪") {
                Text(
                    PersonaPrompt.moodLabel(persona, now),
                    style = MaterialTheme.typography.titleMedium,
                    color = neglectColor(neglect),
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    absenceText(persona.lastChatAt, now),
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextSecondary
                )
                Spacer(Modifier.height(10.dp))
                BondRow("冷落度", neglect, color = neglectColor(neglect))
                Spacer(Modifier.height(6.dp))
                Text(
                    "哄她：认真道歉、说想她，别敷衍",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary
                )
            }

            BoardCard(title = "关系") {
                PersonaRelations.byId(persona.relationId)?.let { relation ->
                    Pill(relation.label, SettingsAccent, SettingsAccentSoft)
                    Spacer(Modifier.height(6.dp))
                }
                if (persona.relationText.isNotBlank()) {
                    Text(
                        persona.relationText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SettingsTextSecondary
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        PersonaStages.label(persona.stage),
                        style = MaterialTheme.typography.titleMedium,
                        color = SettingsAccent,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stageHint(persona.stage),
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary
                    )
                }
                Spacer(Modifier.height(10.dp))
                BondRow("亲近", persona.bonds.closeness)
                BondRow("信任", persona.bonds.trust)
                BondRow("心动", persona.bonds.attraction)
                BondRow("依赖", persona.bonds.dependence)
                Spacer(Modifier.height(4.dp))
                Text(
                    "关系会随着聊天自己变，吵架、冷落会往回退。",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary
                )
            }

            BoardCard(title = "她的性格") {
                Text(
                    PersonaPrompt.toneOf(persona.dims),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettingsTextSecondary
                )
                Spacer(Modifier.height(10.dp))
                BondRow("热络", persona.dims.warmth)
                BondRow("黏人", persona.dims.clingy)
                BondRow("直率", persona.dims.blunt)
                BondRow("好奇", persona.dims.curious)
                BondRow("敏感", persona.dims.sensitive)
            }

            BoardCard(title = "她记得的事") {
                val lines = buildList {
                    addAll(persona.quietHours.map { "别打扰：${it.label()}（${it.note}）" })
                    addAll(persona.knowledge.takeLast(6).map { "记得：$it" })
                    addAll(persona.likes.takeLast(3).map { "喜欢：$it" })
                    addAll(persona.dislikes.takeLast(3).map { "不喜欢：$it" })
                    addAll(persona.phrases.takeLast(2).map { "常说：$it" })
                    addAll(persona.opinions.takeLast(3).map { "看法：$it" })
                }
                if (lines.isEmpty()) {
                    Text("还没记住什么，多聊几句再看看。", style = MaterialTheme.typography.bodySmall, color = SettingsTextTertiary)
                } else {
                    lines.forEach { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            color = SettingsTextSecondary,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            }

            BoardCard(title = "成长时间线") {
                if (persona.growthLog.isEmpty()) {
                    Text(
                        "还没开始成长：每聊满 15 轮会整理一次。",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary
                    )
                } else {
                    persona.growthLog.reversed().take(12).forEach { event ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(
                                timeText(event.at),
                                style = MaterialTheme.typography.bodySmall,
                                color = SettingsTextTertiary
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                event.summary.ifBlank { "没有明显变化" },
                                style = MaterialTheme.typography.bodySmall,
                                color = SettingsTextSecondary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(40.dp).navigationBarsPadding())
        }
    }
}

@Composable
private fun BoardCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = SettingsDimen.GroupBottom)
            .clip(RoundedCornerShape(SettingsDimen.CardRadius))
            .background(SettingsCard)
            .padding(SettingsDimen.RowHorizontal)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = SettingsTextPrimary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun BondRow(label: String, value: Int, color: Color = SettingsAccent) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = SettingsTextSecondary)
            Text(valueLabel(value), style = MaterialTheme.typography.bodySmall, color = SettingsTextTertiary)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(SettingsCardBorder)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(value.coerceIn(0, 100) / 100f)
                    .fillMaxHeight()
                    .background(color)
            )
        }
    }
}

/** 45 以下正常，45-79 警告，80 以上已经生气了 */
private val NeglectWarning = Color(0xFFB25E09)

private fun neglectColor(level: Int): Color = when {
    level >= 80 -> SettingsDanger
    level >= 45 -> NeglectWarning
    else -> SettingsAccent
}

private fun absenceText(lastChatAt: Long, now: Long): String {
    if (lastChatAt <= 0L) return "还没开始聊"
    val hours = ((now - lastChatAt) / 3_600_000L).coerceAtLeast(0)
    return when {
        hours >= 24 -> "你已经 ${hours / 24} 天没好好陪她了"
        hours >= 1 -> "你已经 $hours 小时没好好陪她了"
        else -> "你们刚刚还在聊"
    }
}

private fun valueLabel(value: Int): String = "$value"

private fun stageHint(stage: String): String = when (stage) {
    PersonaStages.LOVER -> "已经在谈恋爱"
    PersonaStages.FLIRTY -> "气氛有点暧昧"
    PersonaStages.CLOSE -> "比普通朋友近"
    PersonaStages.KNOWN -> "开始熟起来了"
    else -> "还只是朋友"
}

private fun timeText(at: Long): String =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("M月d日 HH:mm"))
