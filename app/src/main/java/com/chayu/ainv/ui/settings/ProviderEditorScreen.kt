package com.chayu.ainv.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chayu.ainv.core.llm.LlmClient
import com.chayu.ainv.core.llm.ModelMetadata
import com.chayu.ainv.core.llm.ModelMetadataService
import com.chayu.ainv.core.llm.brandLogoNeedsTint
import com.chayu.ainv.core.llm.brandLogoRes
import com.chayu.ainv.core.llm.formatTokenLimit
import com.chayu.ainv.core.llm.groupModelsByBrand
import com.chayu.ainv.core.llm.modelBrandKey
import com.chayu.ainv.data.ProviderRepository
import com.chayu.ainv.data.model.AIProvider
import com.chayu.ainv.data.model.PRESET_PROVIDERS
import com.chayu.ainv.data.model.ProviderType
import com.chayu.ainv.data.model.defaultBaseUrl
import com.chayu.ainv.data.model.label
import com.chayu.ainv.data.model.sanitized
import com.chayu.ainv.ui.theme.SettingsAccent
import com.chayu.ainv.ui.theme.SettingsAccentSoft
import com.chayu.ainv.ui.theme.SettingsBackground
import com.chayu.ainv.ui.theme.SettingsCard
import com.chayu.ainv.ui.theme.SettingsCardBorder
import com.chayu.ainv.ui.theme.SettingsDanger
import com.chayu.ainv.ui.theme.SettingsIconTint
import com.chayu.ainv.ui.theme.SettingsTextPrimary
import com.chayu.ainv.ui.theme.SettingsTextSecondary
import com.chayu.ainv.ui.theme.SettingsTextTertiary
import kotlinx.coroutines.launch

/**
 * 供应商编辑页：「配置」与「模型」两个 tab，返回即保存。
 * 新建时 id 由列表页生成，presetId 非空则预填名称 / 协议 / 地址。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderEditorScreen(
    providerId: String,
    presetId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember { ProviderRepository.get(context) }
    val llm = remember { LlmClient() }
    val metadataService = remember { ModelMetadataService.get(context) }
    val scope = rememberCoroutineScope()

    var provider by remember { mutableStateOf<AIProvider?>(null) }
    var isNew by remember { mutableStateOf(true) }
    var tab by remember { mutableIntStateOf(0) }
    var apiKeyVisible by remember { mutableStateOf(false) }
    var dashboardScript by remember { mutableStateOf("") }
    var showAddModel by remember { mutableStateOf(false) }
    var newModel by remember { mutableStateOf("") }
    var fetching by remember { mutableStateOf(false) }
    var fetchError by remember { mutableStateOf<String?>(null) }
    var fetchedModels by remember { mutableStateOf<List<String>?>(null) }
    var fetchQuery by remember { mutableStateOf("") }
    var testingModel by remember { mutableStateOf<String?>(null) }
    var testResults by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var fetchedMetadata by remember { mutableStateOf<Map<String, ModelMetadata>>(emptyMap()) }
    var modelMetadata by remember { mutableStateOf<Map<String, ModelMetadata>>(emptyMap()) }
    var pendingDeleteModel by remember { mutableStateOf<String?>(null) }
    var showTypePicker by remember { mutableStateOf(false) }
    var showHeadersEditor by remember { mutableStateOf(false) }

    LaunchedEffect(providerId) {
        val existing = repo.findById(providerId)
        isNew = existing == null
        provider = existing ?: PRESET_PROVIDERS.firstOrNull { it.id == presetId }?.let { preset ->
            AIProvider(
                id = providerId,
                name = preset.name,
                type = preset.type,
                baseUrl = preset.baseUrl
            )
        } ?: AIProvider(id = providerId)
    }

    val current = provider
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    fun save(leave: Boolean) {
        val p = provider ?: return
        // 新建后什么都没填就直接返回，不留下一条空供应商
        if (isNew && p.name.isBlank() && p.apiKey.isBlank() && p.baseUrl.isBlank() && p.models.isEmpty()) {
            onBack()
            return
        }
        var clean = p.copy(
            name = p.name.trim().ifBlank { "供应商" },
            baseUrl = p.baseUrl.trim().ifBlank { p.type.defaultBaseUrl() },
            models = p.models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        ).sanitized()
        if (clean.selectedModel.isBlank() && clean.models.isNotEmpty()) {
            clean = clean.copy(selectedModel = clean.models.first())
        }
        if (clean.defaultModel.isBlank()) {
            clean = clean.copy(defaultModel = clean.selectedModel)
        }
        scope.launch {
            repo.save(clean)
            if (leave) onBack() else provider = clean
        }
    }

    // 系统返回也要落盘，否则拉完模型手势返回会丢
    BackHandler { save(leave = true) }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = settingsPageBackground(),
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = { save(leave = true) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        tab = 1
                        newModel = ""
                        showAddModel = true
                    }) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "添加模型",
                            tint = SettingsIconTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = settingsPageBackground(),
                    titleContentColor = SettingsTextPrimary
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(Modifier.fillMaxSize()) {
                EditorHeader(isNew = isNew, provider = current)
                Box(Modifier.weight(1f)) {
                    if (tab == 0) {
                        ConfigTab(
                            provider = current,
                            apiKeyVisible = apiKeyVisible,
                            dashboardScript = dashboardScript,
                            onToggleKeyVisible = { apiKeyVisible = !apiKeyVisible },
                            onNameChange = { provider = current.copy(name = it) },
                            onApiKeyChange = { provider = current.copy(apiKey = it) },
                            onBaseUrlChange = { provider = current.copy(baseUrl = it) },
                            onEnabledChange = { provider = current.copy(isEnabled = it) },
                            onFullUrlChange = { provider = current.copy(fullUrl = it) },
                            onResponseApiChange = { provider = current.copy(useResponseApi = it) },
                            onCacheKeyChange = { provider = current.copy(promptCacheKey = it) },
                            onMultiKeyChange = { provider = current.copy(multiKeyEnabled = it) },
                            onEditHeaders = { showHeadersEditor = true },
                            onEditType = { showTypePicker = true },
                            onScriptChange = { dashboardScript = it }
                        )
                    } else {
                        ModelTab(
                            provider = current,
                            metadata = modelMetadata,
                            fetching = fetching,
                            fetchError = fetchError,
                            onFetch = {
                                if (!fetching) {
                                    if (current.apiKey.isBlank()) {
                                        fetchError = "请先填写 API Key"
                                    } else {
                                        fetching = true
                                        fetchError = null
                                        scope.launch {
                                            val result = llm.fetchModels(current.sanitized())
                                            fetching = false
                                            val list = result.getOrNull()
                                            if (list == null) {
                                                fetchError = result.exceptionOrNull()?.message ?: "拉取失败"
                                            } else if (list.isEmpty()) {
                                                fetchError = "接口没有返回任何模型"
                                            } else {
                                                fetchQuery = ""
                                                fetchedModels = list
                                                fetchedMetadata = metadataService.resolveAll(current.type, list)
                                            }
                                        }
                                    }
                                }
                            },
                            onSelectModel = { model ->
                                provider = current.copy(
                                    selectedModel = model,
                                    defaultModel = current.defaultModel.ifBlank { model }
                                )
                            },
                            onDeleteModel = { pendingDeleteModel = it },
                    testingModel = testingModel,
                    testResults = testResults,
                    onTest = { model ->
                        if (testingModel == null) {
                            testingModel = model
                            scope.launch {
                                val result = llm.testModel(current, model)
                                testResults = testResults + (model to result.fold(
                                    onSuccess = { "$it ms" },
                                    onFailure = { "失败：${it.message?.take(60) ?: "未知错误"}" }
                                ))
                                testingModel = null
                            }
                        }
                    }
                        )
                    }
                }
            }

            EditorTabBar(
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            )
        }
    }

    if (showTypePicker) {
        TypePickerDialog(
            selected = current.type,
            onSelect = { type ->
                provider = current.copy(type = type)
                showTypePicker = false
            },
            onDismiss = { showTypePicker = false }
        )
    }

    if (showHeadersEditor) {
        HeadersDialog(
            headers = current.customHeaders,
            onDismiss = { showHeadersEditor = false },
            onConfirm = { map ->
                provider = current.copy(customHeaders = map)
                showHeadersEditor = false
            }
        )
    }

    if (showAddModel) {
        AddModelDialog(
            initial = newModel,
            onDismiss = { showAddModel = false },
            onConfirm = { name ->
                val clean = name.trim()
                if (clean.isNotEmpty() && clean !in current.models) {
                    provider = current.copy(
                        models = (current.models + clean).sorted(),
                        selectedModel = current.selectedModel.ifBlank { clean },
                        defaultModel = current.defaultModel.ifBlank { clean }
                    )
                }
                showAddModel = false
            }
        )
    }

    fetchedModels?.let { all ->
        FetchModelsSheet(
            models = all,
            metadata = fetchedMetadata,
            existing = current.models,
            query = fetchQuery,
            onQueryChange = { fetchQuery = it },
            onAdd = { model ->
                provider = provider?.let { p ->
                    if (model in p.models) p else p.copy(
                        models = (p.models + model).sorted(),
                        selectedModel = p.selectedModel.ifBlank { model },
                        defaultModel = p.defaultModel.ifBlank { model }
                    )
                }
            },
            onAddAll = { list ->
                provider = provider?.let { p ->
                    val merged = (p.models + list).distinct().sorted()
                    p.copy(
                        models = merged,
                        selectedModel = p.selectedModel.ifBlank { merged.firstOrNull().orEmpty() },
                        defaultModel = p.defaultModel.ifBlank { merged.firstOrNull().orEmpty() }
                    )
                }
            },
            onDismiss = { fetchedModels = null }
        )
    }

    LaunchedEffect(provider?.type, provider?.models) {
        val current = provider ?: return@LaunchedEffect
        modelMetadata = metadataService.resolveAll(current.type, current.models)
    }

    pendingDeleteModel?.let { model ->
        AlertDialog(
            onDismissRequest = { pendingDeleteModel = null },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = {
                Text(
                    text = "删除模型",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettingsTextPrimary
                )
            },
            text = {
                Text(
                    text = "从该供应商移除「$model」？不会删除其他供应商的同名模型。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettingsTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val p = provider
                    if (p != null) {
                        val rest = p.models.filterNot { it == model }
                        provider = p.copy(
                            models = rest,
                            selectedModel = if (p.selectedModel == model) rest.firstOrNull().orEmpty() else p.selectedModel,
                            defaultModel = if (p.defaultModel == model) rest.firstOrNull().orEmpty() else p.defaultModel
                        )
                    }
                    pendingDeleteModel = null
                }) {
                    Text("删除", color = SettingsDanger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteModel = null }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }
}

/** 页首：放大标题 + 一行说明，替代原来的顶栏标题 */
@Composable
private fun EditorHeader(
    isNew: Boolean,
    provider: AIProvider
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = SettingsDimen.PagePadding + 4.dp,
                end = SettingsDimen.PagePadding,
                top = 2.dp,
                bottom = SettingsDimen.GroupBottom
            )
    ) {
        Text(
            text = if (isNew) "添加供应商" else provider.name.ifBlank { "供应商" },
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 28.sp,
                letterSpacing = (-0.4).sp
            ),
            color = SettingsTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (isNew) {
                "填写名称、密钥与接口地址"
            } else {
                "${provider.type.label()} · ${provider.models.size} 个模型"
            },
            style = MaterialTheme.typography.bodySmall,
            color = SettingsTextTertiary,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FetchModelsSheet(
    models: List<String>,
    metadata: Map<String, ModelMetadata>,
    existing: List<String>,
    query: String,
    onQueryChange: (String) -> Unit,
    onAdd: (String) -> Unit,
    onAddAll: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val addable = remember(models, existing) { models.filter { it !in existing } }
    val visible = remember(addable, query) {
        addable.filter { query.isBlank() || it.contains(query, ignoreCase = true) }
    }
    val groups = remember(visible) { groupModelsByBrand(visible) }
    var showAddAllConfirm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SettingsCard
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = SettingsDimen.PagePadding,
                    end = SettingsDimen.PagePadding,
                    top = 4.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "拉取模型",
                    style = MaterialTheme.typography.titleLarge,
                    color = SettingsTextPrimary
                )
                Text(
                    text = "远端 ${models.size} 个 · 新增 ${addable.size} 个",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (addable.isNotEmpty()) {
                TextButton(onClick = { showAddAllConfirm = true }) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        tint = SettingsAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("全部添加", color = SettingsAccent, fontWeight = FontWeight.Medium)
                }
            }
        }
        ModelSearchField(
            query = query,
            onQueryChange = onQueryChange,
            modifier = Modifier.padding(
                start = SettingsDimen.PagePadding,
                end = SettingsDimen.PagePadding,
                top = SettingsDimen.GroupBottom
            )
        )
        if (visible.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SettingsDimen.RowMinHeight * 2),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (query.isBlank()) "没有可添加的模型，列表已是最新" else "没有匹配的模型",
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                contentPadding = PaddingValues(
                    start = SettingsDimen.PagePadding,
                    end = SettingsDimen.PagePadding,
                    bottom = SettingsDimen.GroupBottom
                ),
                verticalArrangement = Arrangement.spacedBy(SettingsDimen.GroupBottom)
            ) {
                groups.forEach { group ->
                    item(key = "g-" + group.title) {
                        Column {
                            SettingsGroupHeader("${group.title} (${group.models.size})")
                            SettingsGroup {
                                Column {
                                    group.models.forEachIndexed { index, model ->
                                        FetchModelRow(
                                            model = model,
                                            metadata = metadata[model],
                                            onAdd = { onAdd(model) }
                                        )
                                        if (index != group.models.lastIndex) {
                                            SettingsInlineDivider()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(SettingsDimen.GroupTop))
    }

    if (showAddAllConfirm) {
        AlertDialog(
            onDismissRequest = { showAddAllConfirm = false },
            shape = RoundedCornerShape(SettingsDimen.DialogRadius),
            containerColor = SettingsCard,
            title = {
                Text(
                    text = "全部添加",
                    style = MaterialTheme.typography.titleMedium,
                    color = SettingsTextPrimary
                )
            },
            text = {
                Text(
                    text = "将把远端 ${addable.size} 个模型全部加到这个供应商？",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SettingsTextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showAddAllConfirm = false
                    onAddAll(addable)
                    onDismiss()
                }) {
                    Text("全部添加", color = SettingsAccent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddAllConfirm = false }) {
                    Text("取消", color = SettingsTextSecondary)
                }
            }
        )
    }
}

/** 拉取弹窗里的一行：品牌 logo + 模型名 + 能力标签 + 添加按钮 */
@Composable
private fun FetchModelRow(
    model: String,
    metadata: ModelMetadata?,
    onAdd: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SettingsDimen.RowMinHeight)
            .clickable { onAdd() }
            .padding(start = SettingsDimen.RowHorizontal, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ModelLogoIcon(model = model, size = 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = model,
                style = MaterialTheme.typography.bodyMedium,
                color = SettingsTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (metadata?.hasTags == true) {
                Spacer(Modifier.height(4.dp))
                ModelMetadataTags(metadata)
            }
        }
        IconButton(onClick = onAdd, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Filled.Add,
                contentDescription = "添加 $model",
                tint = SettingsTextTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** 品牌 logo；认不出的品牌用通用芯片图标代替 */
@Composable
private fun ModelLogoIcon(model: String, size: Dp) {
    val key = modelBrandKey(model)
    val res = brandLogoRes(key)
    if (res != null) {
        Image(
            painter = painterResource(res),
            contentDescription = null,
            colorFilter = if (brandLogoNeedsTint(key)) ColorFilter.tint(SettingsTextPrimary) else null,
            modifier = Modifier.size(size)
        )
    } else {
        Icon(
            Icons.Filled.Memory,
            contentDescription = null,
            tint = SettingsTextTertiary,
            modifier = Modifier.size(size)
        )
    }
}

/** 模型能力标签：Image / Tools 各自独立，上下文上下限合并成一个胶囊 */
@Composable
private fun ModelMetadataTags(metadata: ModelMetadata) {
    val tokens = listOfNotNull(
        metadata.inputLimit?.let { "↑" + formatTokenLimit(it) },
        metadata.outputTokens?.takeIf { it > 0 }?.let { "↓" + formatTokenLimit(it) }
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (metadata.supportsVision) ModelTagPill(listOf("Image"))
        if (metadata.supportsTools) ModelTagPill(listOf("Tools"))
        if (tokens.isNotEmpty()) ModelTagPill(tokens)
    }
}

@Composable
private fun ModelTagPill(texts: List<String>) {
    Row(
        modifier = Modifier
            .background(SettingsBackground, RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        texts.forEach { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = SettingsTextSecondary,
                maxLines = 1
            )
        }
    }
}

/** 胶囊搜索框，照 CyCodex 的 ModelSearchField */
@Composable
private fun ModelSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = SettingsBackground
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 40.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = SettingsTextTertiary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "输入模型名称筛选",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SettingsTextTertiary,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = SettingsTextPrimary),
                    singleLine = true,
                    cursorBrush = SolidColor(SettingsAccent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "清除",
                        tint = SettingsTextTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfigTab(
    provider: AIProvider,
    apiKeyVisible: Boolean,
    dashboardScript: String,
    onToggleKeyVisible: () -> Unit,
    onNameChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onFullUrlChange: (Boolean) -> Unit,
    onResponseApiChange: (Boolean) -> Unit,
    onCacheKeyChange: (Boolean) -> Unit,
    onMultiKeyChange: (Boolean) -> Unit,
    onEditHeaders: () -> Unit,
    onEditType: () -> Unit,
    onScriptChange: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = SettingsDimen.PagePadding)
            .padding(bottom = 110.dp)
    ) {
        SettingsGroupHeader("基本信息")
        SettingsGroup {
            Column(
                Modifier.padding(
                    horizontal = SettingsDimen.RowHorizontal,
                    vertical = SettingsDimen.RowVertical
                )
            ) {
                ProviderInput(
                    label = "名称",
                    value = provider.name,
                    placeholder = "供应商名称",
                    onValueChange = onNameChange
                )
                Spacer(Modifier.height(SettingsDimen.GroupBottom))
                ProviderInput(
                    label = "API Key",
                    value = provider.apiKey,
                    placeholder = "sk-…",
                    singleLine = true,
                    visualTransformation = if (apiKeyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    onValueChange = onApiKeyChange,
                    trailing = {
                        IconButton(onClick = onToggleKeyVisible) {
                            Icon(
                                imageVector = if (apiKeyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (apiKeyVisible) "隐藏密钥" else "显示密钥",
                                tint = SettingsIconTint,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )
                Spacer(Modifier.height(SettingsDimen.GroupBottom))
                ProviderInput(
                    label = "Base URL",
                    value = provider.baseUrl,
                    placeholder = provider.type.defaultBaseUrl(),
                    onValueChange = onBaseUrlChange
                )
            }
            SettingsDivider()
            SettingsRow(
                icon = Icons.Filled.Tune,
                title = "自定义请求头",
                value = if (provider.customHeaders.isEmpty()) {
                    "添加请求头"
                } else {
                    "${provider.customHeaders.size} 条"
                },
                onClick = onEditHeaders
            )
            SettingsDivider()
            SettingsRow(
                icon = Icons.AutoMirrored.Filled.List,
                title = "上游格式",
                value = provider.type.label(),
                onClick = onEditType
            )
        }

        SettingsGroupHeader("选项")
        SettingsGroup {
            ProviderSwitchRow(
                title = "已启用",
                checked = provider.isEnabled,
                onCheckedChange = onEnabledChange
            )
            SettingsInlineDivider()
            ProviderSwitchRow(
                title = "完整 URL",
                subtitle = "Base URL 即完整请求地址，不自动拼接默认路径",
                checked = provider.fullUrl,
                onCheckedChange = onFullUrlChange
            )
            SettingsInlineDivider()
            ProviderSwitchRow(
                title = "Response API (新版)",
                checked = provider.useResponseApi,
                onCheckedChange = onResponseApiChange
            )
            SettingsInlineDivider()
            ProviderSwitchRow(
                title = "OpenAI 兼容缓存键",
                checked = provider.promptCacheKey,
                onCheckedChange = onCacheKeyChange
            )
            SettingsInlineDivider()
            ProviderSwitchRow(
                title = "多 Key 模式",
                checked = provider.multiKeyEnabled,
                onCheckedChange = onMultiKeyChange
            )
            SettingsInlineDivider()
            SettingsRow(
                title = "网络代理",
                value = "未启用",
                onClick = {}
            )
        }

        SettingsGroupHeader("自定义面板")
        SettingsGroup {
            Column(
                Modifier.padding(
                    horizontal = SettingsDimen.RowHorizontal,
                    vertical = SettingsDimen.RowVertical
                )
            ) {
                ProviderInput(
                    label = "面板脚本",
                    value = dashboardScript,
                    placeholder = "选择或填写面板脚本路径",
                    onValueChange = onScriptChange,
                    trailing = {
                        Icon(
                            Icons.Filled.Folder,
                            contentDescription = null,
                            tint = SettingsIconTint,
                            modifier = Modifier
                                .padding(end = SettingsDimen.GroupBottom)
                                .size(18.dp)
                        )
                    }
                )
            }
        }
    }
}

/** 表单输入框统一：暖白底 + 细边框，聚焦时深蓝描边 */
@Composable
private fun providerFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SettingsAccent,
    unfocusedBorderColor = SettingsCardBorder,
    focusedContainerColor = SettingsBackground,
    unfocusedContainerColor = SettingsBackground,
    focusedLabelColor = SettingsAccent,
    unfocusedLabelColor = SettingsTextSecondary,
    cursorColor = SettingsAccent
)

@Composable
private fun ProviderInput(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label, style = MaterialTheme.typography.bodySmall, color = SettingsTextSecondary) },
        placeholder = { Text(placeholder, color = SettingsTextTertiary) },
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
        colors = providerFieldColors(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        trailingIcon = trailing
    )
}

@Composable
private fun ProviderSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SettingsDimen.RowMinHeight)
            .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.RowVertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = SettingsTextPrimary
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SettingsTextTertiary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = SettingsAccent,
                checkedThumbColor = Color.White,
                uncheckedTrackColor = SettingsBackground,
                uncheckedThumbColor = SettingsTextTertiary,
                uncheckedBorderColor = SettingsCardBorder
            )
        )
    }
}

/** 无图标框的行之间用等宽细线，左边与文字对齐 */
@Composable
private fun SettingsInlineDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = SettingsDimen.RowHorizontal),
        thickness = SettingsDimen.Hairline,
        color = SettingsCardBorder
    )
}

@Composable
private fun ModelTab(
    provider: AIProvider,
    metadata: Map<String, ModelMetadata>,
    fetching: Boolean,
    fetchError: String?,
    onFetch: () -> Unit,
    onSelectModel: (String) -> Unit,
    onDeleteModel: (String) -> Unit,
    testingModel: String?,
    testResults: Map<String, String>,
    onTest: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = SettingsDimen.PagePadding)
    ) {
        SettingsGroupHeader("模型")
        SettingsGroup {
            SettingsRow(
                icon = Icons.Filled.Download,
                title = "从接口拉取模型",
                subtitle = "当前 ${provider.models.size} 个模型",
                onClick = onFetch,
                trailing = {
                    if (fetching) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = SettingsDimen.GroupBottom)
                                .size(16.dp),
                            strokeWidth = 2.dp,
                            color = SettingsAccent
                        )
                    }
                }
            )
        }
        fetchError?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = SettingsDanger,
                modifier = Modifier.padding(top = SettingsDimen.GroupBottom)
            )
        }
        if (provider.models.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 110.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "暂无模型",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SettingsTextSecondary
                    )
                    Spacer(Modifier.height(SettingsDimen.GroupBottom))
                    Text(
                        text = "从接口拉取，或用右上角 + 手动添加",
                        style = MaterialTheme.typography.bodySmall,
                        color = SettingsTextTertiary
                    )
                }
            }
        } else {
            val groups = remember(provider.models) { groupModelsByBrand(provider.models) }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(
                    top = SettingsDimen.GroupBottom,
                    bottom = 110.dp
                ),
                verticalArrangement = Arrangement.spacedBy(SettingsDimen.GroupBottom)
            ) {
                groups.forEach { group ->
                    item(key = "g-" + group.title) {
                        SettingsGroupHeader("${group.title} (${group.models.size})")
                    }
                    items(group.models, key = { it }) { model ->
                        val selected = provider.effectiveModel == model
                        SettingsGroup {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = SettingsDimen.RowMinHeight)
                                    .clickable { onSelectModel(model) }
                                    .padding(
                                        start = SettingsDimen.RowHorizontal,
                                        end = 4.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ModelLogoIcon(model = model, size = 20.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = model,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) SettingsAccent else SettingsTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val meta = metadata[model]
                                    if (meta?.hasTags == true) {
                                        Spacer(Modifier.height(4.dp))
                                        ModelMetadataTags(meta)
                                    }
                                    testResults[model]?.let { result ->
                                        Text(
                                            text = result,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (result.endsWith("ms")) SettingsAccent else SettingsDanger,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (testingModel == model) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = SettingsAccent
                                    )
                                    Spacer(Modifier.width(6.dp))
                                } else {
                                    TextButton(onClick = { onTest(model) }) {
                                        Text(
                                            text = if (testResults[model] == null) "测试" else "重测",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SettingsAccent
                                        )
                                    }
                                }
                                if (selected) {
                                    Pill(
                                        text = "当前",
                                        textColor = SettingsAccent,
                                        backgroundColor = SettingsAccentSoft
                                    )
                                    Spacer(Modifier.width(SettingsDimen.GroupBottom))
                                }
                                IconButton(onClick = { onDeleteModel(model) }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "删除模型",
                                        tint = SettingsTextTertiary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorTabBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(SettingsDimen.CardRadius),
        color = SettingsCard,
        border = BorderStroke(SettingsDimen.Hairline, SettingsCardBorder),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(SettingsDimen.GroupBottom / 2),
            horizontalArrangement = Arrangement.spacedBy(SettingsDimen.GroupBottom / 2)
        ) {
            EditorTabItem(Icons.Filled.Tune, "配置", selected == 0) { onSelect(0) }
            EditorTabItem(Icons.AutoMirrored.Filled.List, "模型", selected == 1) { onSelect(1) }
        }
    }
}

@Composable
private fun EditorTabItem(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clickable(onClick = onClick)
            .background(
                color = if (active) SettingsAccentSoft else Color.Transparent,
                shape = RoundedCornerShape(SettingsDimen.TextFieldRadius)
            )
            .padding(horizontal = SettingsDimen.RowHorizontal, vertical = SettingsDimen.GroupBottom),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) SettingsAccent else SettingsIconTint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (active) FontWeight.Medium else FontWeight.Normal
            ),
            color = if (active) SettingsAccent else SettingsTextSecondary
        )
    }
}

@Composable
private fun TypePickerDialog(
    selected: ProviderType,
    onSelect: (ProviderType) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SettingsDimen.DialogRadius),
        containerColor = SettingsCard,
        title = {
            Text(
                text = "上游格式",
                style = MaterialTheme.typography.titleMedium,
                color = SettingsTextPrimary
            )
        },
        text = {
            Column {
                ProviderType.entries.forEach { type ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(type) }
                            .padding(vertical = SettingsDimen.GroupBottom),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = type == selected,
                            onClick = { onSelect(type) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = SettingsAccent,
                                unselectedColor = SettingsTextTertiary
                            )
                        )
                        Spacer(Modifier.width(SettingsDimen.GroupBottom))
                        Text(
                            text = type.label(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SettingsTextPrimary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = SettingsTextSecondary)
            }
        }
    )
}

/** 自定义请求头先按「每行一条 Key: Value」编辑，请求层暂未使用这些头 */
@Composable
private fun HeadersDialog(
    headers: Map<String, String>,
    onDismiss: () -> Unit,
    onConfirm: (Map<String, String>) -> Unit
) {
    var text by remember {
        mutableStateOf(headers.entries.joinToString("\n") { "${it.key}: ${it.value}" })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SettingsDimen.DialogRadius),
        containerColor = SettingsCard,
        title = {
            Text(
                text = "自定义请求头",
                style = MaterialTheme.typography.titleMedium,
                color = SettingsTextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SettingsDimen.RowMinHeight * 2),
                placeholder = { Text("每行一条，如\nX-Trace: on", color = SettingsTextTertiary) },
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
                colors = providerFieldColors()
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val map = text.lines()
                    .mapNotNull { line ->
                        val idx = line.indexOf(':')
                        if (idx <= 0) null
                        else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
                    }
                    .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
                    .toMap()
                onConfirm(map)
            }) {
                Text("保存", color = SettingsAccent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = SettingsTextSecondary)
            }
        }
    )
}

@Composable
private fun AddModelDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(SettingsDimen.DialogRadius),
        containerColor = SettingsCard,
        title = {
            Text(
                text = "添加模型",
                style = MaterialTheme.typography.titleMedium,
                color = SettingsTextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("模型名称", color = SettingsTextTertiary) },
                singleLine = true,
                shape = RoundedCornerShape(SettingsDimen.TextFieldRadius),
                colors = providerFieldColors()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) {
                Text("添加", color = SettingsAccent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = SettingsTextSecondary)
            }
        }
    )
}
