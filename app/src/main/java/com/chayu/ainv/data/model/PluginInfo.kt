package com.chayu.ainv.data.model

/** 内置插件描述。外部插件由导入的插件包提供（见 core/plugin） */
data class PluginInfo(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val builtIn: Boolean = true
)

val BUILT_IN_PLUGINS = listOf(
    PluginInfo(
        id = "livingmemory",
        name = "多层记忆",
        version = "移植自 dsh-fatfishdream-memory 1.4.1",
        description = "关于我、约定与偏好、往事日志加待总结队列，聊过的内容自动抽取，每轮按当前话题检索注入"
    ),
    PluginInfo(
        id = "modlens",
        name = "视觉识别 · ModLens",
        version = "移植自 liustack/modlens 3.27.6",
        description = "图片先交给视觉模型转成结构化证据（转写、版面、实体关系），再把证据喂给纯文本模型"
    )
)
