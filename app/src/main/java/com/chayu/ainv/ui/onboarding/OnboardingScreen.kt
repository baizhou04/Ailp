package com.chayu.ainv.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.data.persona.PersonaCard
import com.chayu.ainv.data.persona.PersonaCards
import com.chayu.ainv.data.persona.PersonaRelation
import com.chayu.ainv.data.persona.PersonaRelations
import com.chayu.ainv.ui.settings.SettingsDimen

/** 引导页自己的间距与尺寸，通用数值优先复用 SettingsDimen */
private object OnboardingDimen {
    val HeaderTop = 14.dp
    val HeaderBottom = 16.dp
    val HeaderPillGap = 10.dp
    val SubtitleGap = 6.dp
    val ProgressGap = 12.dp
    val ProgressHeight = 3.dp
    val ProgressSegmentGap = 4.dp
    val ProgressPillHorizontal = 10.dp
    val ProgressPillVertical = 4.dp
    val FieldGap = 16.dp
    val LabelGap = 7.dp
    val ChipHeight = 38.dp
    val ChipHorizontal = 18.dp
    val ChipGap = 10.dp
    val GridGap = 10.dp
    val GridCardMinHeight = 104.dp
    val GridCardRadius = 14.dp
    val GridCardPadding = 13.dp
    val SelectedBorder = 1.5.dp
    val CheckSize = 16.dp
    val PersonaCounterGap = 6.dp
    val ContentBottom = 24.dp
    val ListTop = 2.dp
    val RelationGap = 8.dp
    val RelationTextGap = 10.dp
    val RelationHintGap = 3.dp
    val FooterTop = 10.dp
    val FooterBottom = 12.dp
    val FooterHintGap = 8.dp
    val ButtonHeight = 50.dp
    val ButtonGap = 12.dp
    val CardElevation = 1.dp
}

private val GENDERS = listOf("女", "男", "其他")

// 引导必须走完才进主界面，所以不提供跳过入口。
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val vm: OnboardingViewModel = viewModel()
    val focusManager = LocalFocusManager.current

    // 翻页时收起键盘，避免挡住下一页的内容和底部按钮
    LaunchedEffect(vm.step) { focusManager.clearFocus() }
    LaunchedEffect(vm.finished) { if (vm.finished) onDone() }
    BackHandler(enabled = vm.step > 0 && !vm.saving) { vm.back() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding()
    ) {
        OnboardingHeader(vm)
        Box(Modifier.weight(1f)) {
            when (vm.step) {
                0 -> FirstStep(vm)
                1 -> CardsStep(vm)
                2 -> PersonaStep(vm)
                else -> RelationStep(vm)
            }
        }
        OnboardingFooter(vm)
    }
}

@Composable
private fun OnboardingHeader(vm: OnboardingViewModel) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = SettingsDimen.PagePadding,
                end = SettingsDimen.PagePadding,
                top = OnboardingDimen.HeaderTop,
                bottom = OnboardingDimen.HeaderBottom
            )
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressBadge("${vm.step + 1}/${OnboardingViewModel.STEP_COUNT}")
            Spacer(Modifier.width(OnboardingDimen.HeaderPillGap))
            Text(
                text = vm.stepTitle,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(OnboardingDimen.SubtitleGap))
        Text(
            text = vm.stepSubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(OnboardingDimen.ProgressGap))
        Row(horizontalArrangement = Arrangement.spacedBy(OnboardingDimen.ProgressSegmentGap)) {
            repeat(OnboardingViewModel.STEP_COUNT) { index ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(OnboardingDimen.ProgressHeight)
                        .background(
                            color = if (index <= vm.step) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            shape = CircleShape
                        )
                )
            }
        }
    }
}

@Composable
private fun ProgressBadge(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(
                horizontal = OnboardingDimen.ProgressPillHorizontal,
                vertical = OnboardingDimen.ProgressPillVertical
            )
        )
    }
}

@Composable
private fun FirstStep(vm: OnboardingViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = SettingsDimen.PagePadding)
    ) {
        OnboardingCard {
            OnboardingField(
                label = "她的名字",
                value = vm.name,
                onValueChange = vm::updateName,
                placeholder = "比如 阿菱",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
            )
            Spacer(Modifier.height(OnboardingDimen.FieldGap))
            OnboardingField(
                label = "她怎么称呼你",
                value = vm.callMe,
                onValueChange = vm::updateCallMe,
                placeholder = "比如 小余",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
            )
            Spacer(Modifier.height(OnboardingDimen.FieldGap))
            OnboardingField(
                label = "年龄",
                value = vm.age,
                onValueChange = vm::updateAge,
                placeholder = "1-99",
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next
                )
            )
            Spacer(Modifier.height(OnboardingDimen.FieldGap))
            FieldLabel("性别")
            Spacer(Modifier.height(OnboardingDimen.LabelGap))
            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(OnboardingDimen.ChipGap)
            ) {
                GENDERS.forEach { option ->
                    ChoiceChip(
                        text = option,
                        selected = vm.gender == option,
                        onClick = { vm.updateGender(option) }
                    )
                }
            }
            Spacer(Modifier.height(OnboardingDimen.FieldGap))
            OnboardingField(
                label = "身份",
                value = vm.identity,
                onValueChange = vm::updateIdentity,
                placeholder = "比如 美院大四学生",
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
            )
            Spacer(Modifier.height(OnboardingDimen.FieldGap))
            OnboardingField(
                label = "外貌",
                value = vm.appearance,
                onValueChange = vm::updateAppearance,
                placeholder = "比如 及肩短发，笑起来有梨涡，常穿浅色毛衣",
                singleLine = false,
                minLines = 4,
                maxLines = 8
            )
        }
        Spacer(Modifier.height(OnboardingDimen.ContentBottom))
    }
}

@Composable
private fun ChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .height(OnboardingDimen.ChipHeight)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton
            ),
        shape = CircleShape,
        color = if (selected) scheme.primaryContainer else scheme.surface,
        contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        border = BorderStroke(
            width = SettingsDimen.Hairline,
            color = if (selected) scheme.primary else scheme.outline
        )
    ) {
        Box(
            modifier = Modifier.padding(horizontal = OnboardingDimen.ChipHorizontal),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CardsStep(vm: OnboardingViewModel) {
    val atLimit = vm.cards.size >= PersonaCards.MAX_PICK
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SettingsDimen.PagePadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已选 ${vm.cards.size}/${PersonaCards.MAX_PICK}",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (vm.cards.isEmpty()) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = if (atLimit) "已选满，可取消已选" else "选 1-3 张",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(OnboardingDimen.GridGap))
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = SettingsDimen.PagePadding,
                end = SettingsDimen.PagePadding,
                bottom = OnboardingDimen.ContentBottom
            ),
            horizontalArrangement = Arrangement.spacedBy(OnboardingDimen.GridGap),
            verticalArrangement = Arrangement.spacedBy(OnboardingDimen.GridGap)
        ) {
            items(PersonaCards.all, key = { it.id }) { card ->
                val selected = card.id in vm.cards
                PersonaCardCell(
                    card = card,
                    selected = selected,
                    disabled = atLimit && !selected,
                    onClick = { vm.toggleCard(card.id) }
                )
            }
        }
    }
}

@Composable
private fun PersonaCardCell(
    card: PersonaCard,
    selected: Boolean,
    disabled: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor = when {
        selected -> scheme.primaryContainer
        disabled -> scheme.surfaceVariant
        else -> scheme.surface
    }
    val borderColor = when {
        selected -> scheme.primary
        disabled -> scheme.outline.copy(alpha = 0.5f)
        else -> scheme.outline
    }
    val labelColor = when {
        selected -> scheme.onPrimaryContainer
        disabled -> scheme.onSurfaceVariant.copy(alpha = 0.45f)
        else -> scheme.onSurface
    }
    val hintColor = when {
        selected -> scheme.onPrimaryContainer.copy(alpha = 0.75f)
        disabled -> scheme.onSurfaceVariant.copy(alpha = 0.35f)
        else -> scheme.onSurfaceVariant
    }

    OnboardingCard(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = OnboardingDimen.GridCardMinHeight)
            .selectable(
                selected = selected,
                enabled = !disabled,
                onClick = onClick,
                role = Role.Checkbox
            ),
        shape = RoundedCornerShape(OnboardingDimen.GridCardRadius),
        containerColor = containerColor,
        borderColor = borderColor,
        borderWidth = if (selected) OnboardingDimen.SelectedBorder else SettingsDimen.Hairline,
        contentPadding = PaddingValues(OnboardingDimen.GridCardPadding)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = card.label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(OnboardingDimen.CheckSize)
                )
            }
        }
        Spacer(Modifier.height(OnboardingDimen.LabelGap))
        Text(
            text = card.hint,
            style = MaterialTheme.typography.bodySmall,
            color = hintColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PersonaStep(vm: OnboardingViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = SettingsDimen.PagePadding)
    ) {
        OnboardingCard {
            OnboardingField(
                label = "她的性格",
                value = vm.personaText,
                onValueChange = vm::updatePersonaText,
                placeholder = "比如：有点傲娇，说话甜甜的，夸她表面不动声色，背地里非常喜欢",
                singleLine = false,
                minLines = 8,
                maxLines = 14
            )
            Spacer(Modifier.height(OnboardingDimen.PersonaCounterGap))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "至少 6 个字，之后会随相处变化",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(OnboardingDimen.LabelGap))
                Text(
                    text = "${vm.personaLength} 字",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (vm.personaLength >= OnboardingViewModel.MIN_PERSONA_LENGTH) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
        }
        Spacer(Modifier.height(OnboardingDimen.ContentBottom))
    }
}

@Composable
private fun RelationStep(vm: OnboardingViewModel) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .selectableGroup(),
        contentPadding = PaddingValues(
            start = SettingsDimen.PagePadding,
            end = SettingsDimen.PagePadding,
            top = OnboardingDimen.ListTop,
            bottom = OnboardingDimen.ContentBottom
        ),
        verticalArrangement = Arrangement.spacedBy(OnboardingDimen.RelationGap)
    ) {
        items(PersonaRelations.all, key = { it.id }) { relation ->
            RelationRow(
                relation = relation,
                selected = vm.relationId == relation.id,
                onClick = { vm.selectRelation(relation.id) }
            )
        }
    }
}

@Composable
private fun RelationRow(
    relation: PersonaRelation,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton
            ),
        shape = RoundedCornerShape(SettingsDimen.CardRadius),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) scheme.primaryContainer else scheme.surface
        ),
        border = BorderStroke(
            width = if (selected) OnboardingDimen.SelectedBorder else SettingsDimen.Hairline,
            color = if (selected) scheme.primary else scheme.outline
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = OnboardingDimen.CardElevation)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SettingsDimen.RowMinHeight)
                .padding(
                    horizontal = SettingsDimen.RowHorizontal,
                    vertical = SettingsDimen.RowVertical
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(
                    selectedColor = scheme.primary,
                    unselectedColor = scheme.onSurfaceVariant
                )
            )
            Spacer(Modifier.width(OnboardingDimen.RelationTextGap))
            Column(Modifier.weight(1f)) {
                Text(
                    text = relation.label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurface
                )
                Spacer(Modifier.height(OnboardingDimen.RelationHintGap))
                Text(
                    text = relation.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) {
                        scheme.onPrimaryContainer.copy(alpha = 0.75f)
                    } else {
                        scheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@Composable
private fun OnboardingFooter(vm: OnboardingViewModel) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        HorizontalDivider(
            thickness = SettingsDimen.Hairline,
            color = scheme.outlineVariant
        )
        Column(
            modifier = Modifier.padding(
                start = SettingsDimen.PagePadding,
                end = SettingsDimen.PagePadding,
                top = OnboardingDimen.FooterTop,
                bottom = OnboardingDimen.FooterBottom
            )
        ) {
            val message = vm.saveError ?: vm.validationHint
            if (message != null) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error
                )
                Spacer(Modifier.height(OnboardingDimen.FooterHintGap))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(OnboardingDimen.ButtonGap)
            ) {
                OutlinedButton(
                    onClick = vm::back,
                    enabled = vm.step > 0 && !vm.saving,
                    modifier = Modifier
                        .weight(1f)
                        .height(OnboardingDimen.ButtonHeight),
                    shape = CircleShape,
                    border = BorderStroke(SettingsDimen.Hairline, scheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.onSurfaceVariant)
                ) {
                    Text("上一步", style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                }
                Button(
                    onClick = {
                        if (vm.isLastStep) vm.finish() else vm.next()
                    },
                    enabled = vm.canContinue && !vm.saving,
                    modifier = Modifier
                        .weight(1f)
                        .height(OnboardingDimen.ButtonHeight),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary,
                        disabledContainerColor = scheme.outlineVariant,
                        disabledContentColor = scheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                ) {
                    Text(
                        text = when {
                            vm.saving -> "保存中…"
                            vm.isLastStep -> "开始"
                            else -> "下一步"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun OnboardingField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 8,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    Column(modifier.fillMaxWidth()) {
        FieldLabel(label)
        Spacer(Modifier.height(OnboardingDimen.LabelGap))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium,
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
            keyboardOptions = keyboardOptions,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedContainerColor = MaterialTheme.colorScheme.background,
                unfocusedContainerColor = MaterialTheme.colorScheme.background,
                cursorColor = MaterialTheme.colorScheme.primary,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
    }
}

@Composable
private fun OnboardingCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(SettingsDimen.CardRadius),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    borderWidth: Dp = SettingsDimen.Hairline,
    contentPadding: PaddingValues = PaddingValues(SettingsDimen.RowHorizontal),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(borderWidth, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = OnboardingDimen.CardElevation)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}
