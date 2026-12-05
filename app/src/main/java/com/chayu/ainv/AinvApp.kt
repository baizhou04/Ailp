package com.chayu.ainv

import android.app.Application
import com.chayu.ainv.core.persona.PersonaGrowthEngine
import com.chayu.ainv.core.persona.ProactiveMessenger
import com.chayu.ainv.core.plugin.PluginRuntime
import com.chayu.ainv.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 旧版本默认角色名，引导里改名后要把历史记忆里的旧名一并换掉 */
private const val LEGACY_PERSONA_NAME = "阿菱"

class AinvApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // 已启用的插件在进程启动时恢复运行（QQ 机器人这类需要常驻）
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { PluginRuntime.startEnabled(this@AinvApp) }
            // 手写人格已废弃：清掉旧文本，之后只靠人格档案
            runCatching {
                val repo = SettingsRepository(this@AinvApp)
                var settings = repo.settings.first()
                val personaName = com.chayu.ainv.data.persona.PersonaRepository.get(this@AinvApp).current().name
                if (settings.systemPrompt.isNotBlank() || (personaName.isNotBlank() && settings.characterName != personaName)) {
                    settings = settings.copy(
                        systemPrompt = "",
                        characterName = personaName.ifBlank { settings.characterName }
                    )
                    repo.save(settings)
                }
            }
            runCatching { PersonaGrowthEngine.start(this@AinvApp) }
            runCatching { ProactiveMessenger.start(this@AinvApp) }
            // QQ 私聊并入主会话，两边变成同一段对话
            runCatching {
                com.chayu.ainv.data.ConversationRepository(this@AinvApp).mergeQqPrivateIntoMain()
            }
            // 旧数据里 QQ 写回的整段文本拆成多条气泡
            runCatching {
                com.chayu.ainv.data.ConversationRepository(this@AinvApp).splitExternallyWrittenMessages()
            }
            // 清掉早期版本没剥掉的语音标记
            runCatching {
                com.chayu.ainv.data.ConversationRepository(this@AinvApp).stripVoiceMarks()
            }
            // 引导里改过名字的话，把旧默认名从历史记忆里换掉
            runCatching {
                val persona = com.chayu.ainv.data.persona.PersonaRepository.get(this@AinvApp).current()
                if (persona.name.isNotBlank() && persona.name != LEGACY_PERSONA_NAME) {
                    com.chayu.ainv.data.MemoryRepository.get(this@AinvApp)
                        .renameEntity(LEGACY_PERSONA_NAME, persona.name)
                }
            }
        }
    }
}
