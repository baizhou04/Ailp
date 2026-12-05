package com.chayu.ainv.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chayu.ainv.core.llm.groupModelsByBrand
import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.data.model.label
import com.chayu.ainv.ui.theme.TeaGreen
import com.chayu.ainv.ui.theme.TeaGreenLight
import com.chayu.ainv.ui.theme.TextTertiary
import com.chayu.ainv.ui.theme.WarmBackground

/**
 * 会话内模型切换弹层：按供应商分组，只展示启用且有 Key 的实例。
 * 选中即写回当前会话的 providerId / model，消息历史不动。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    providers: List<AIProvider>,
    selectedProviderId: String,
    selectedModel: String,
    onSelect: (providerId: String, model: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WarmBackground
    ) {
        Text(
            "选择模型",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        )
        if (providers.isEmpty()) {
            Text(
                "没有可用的供应商，请先到「设置 → AI 供应商」添加并填好 Key",
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary,
                modifier = Modifier.padding(20.dp)
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                providers.forEach { provider ->
                    item(key = provider.id + "-header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .background(TeaGreenLight, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    provider.name.take(1).uppercase().ifBlank { "?" },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TeaGreen
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(provider.name.ifBlank { "未命名供应商" }, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    provider.type.label(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextTertiary
                                )
                            }
                        }
                    }
                    val models = provider.models.ifEmpty {
                        listOf(provider.effectiveModel).filter { it.isNotBlank() }
                    }
                    if (models.isEmpty()) {
                        item(key = provider.id + "-empty") {
                            Text(
                                "暂无模型，请到 AI 供应商里拉取",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary,
                                modifier = Modifier.padding(horizontal = 58.dp, vertical = 6.dp)
                            )
                        }
                    }
                    groupModelsByBrand(models).forEach { group ->
                        item(key = provider.id + "-g-" + group.title) {
                            Text(
                                text = "${group.title}（${group.models.size}）",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextTertiary,
                                modifier = Modifier.padding(start = 58.dp, end = 20.dp, top = 6.dp, bottom = 2.dp)
                            )
                        }
                        items(group.models, key = { provider.id + "-" + it }) { model ->
                            val selected = provider.id == selectedProviderId && model == selectedModel
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(provider.id, model) }
                                    .padding(horizontal = 58.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    model,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}
