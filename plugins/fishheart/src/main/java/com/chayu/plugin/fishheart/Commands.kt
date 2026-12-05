package com.chayu.plugin.fishheart

import com.chayu.plugin.api.CommandContext

/**
 * QQ 里的「/心」指令。只做查看与少量重置，不改九维。
 */
object Commands {

    private val PREFIXES = listOf("/心", "／心")

    fun handle(
        state: EmotionState,
        engine: EmotionEngine,
        settings: FishHeartSettings,
        store: EmotionStore,
        context: CommandContext
    ): String? {
        val raw = context.text.trim()
        val prefix = PREFIXES.firstOrNull { raw.startsWith(it) } ?: return null
        val arg = raw.removePrefix(prefix).trim().lowercase()
        val isOwner = isOwner(context, settings)
        return when {
            arg.isEmpty() || arg == "status" || arg == "状态" -> status(state)
            arg == "calm" || arg == "冷静" -> {
                if (!isOwner) return "只有鱼主能用这个指令"
                state.blamePressure = 0.0
                state.mindKnot = false
                state.mode = EmotionConst.MODE_CALM
                state.angerTargets.clear()
                state.comfortStreak = 0
                state.accountStreak = 0
                state.doubt = 0.0
                state.doubtLog.clear()
                store.save(state)
                "好了，不生气了。九维的状态还在，只是责怪和心结清掉了。"
            }
            arg == "reset" || arg == "重置" -> {
                if (!isOwner) return "只有鱼主能用这个指令"
                val fresh = EmotionState(lastTick = System.currentTimeMillis() / 1000)
                state.drives = fresh.drives
                state.blamePressure = 0.0
                state.mode = EmotionConst.MODE_CALM
                state.thoughts.clear()
                state.expectation = 0.0
                state.doubt = 0.0
                state.doubtLog.clear()
                state.mindKnot = false
                state.recent.clear()
                state.recentRewards.clear()
                state.angerTargets.clear()
                state.silentStreak = 0
                state.silentStreakGroup = 0
                state.unanswered.clear()
                state.unansweredGroup.clear()
                state.lastProactive = 0L
                state.proactiveCount = 0
                store.save(state)
                "整颗心已经重置：九维回到基线，责怪、念头、怀疑都清空，最近的对话记忆也放下了。"
            }
            arg == "panel" || arg == "面板" -> {
                "心境面板在 App 里：插件 → 鱼的心 → 心境面板。"
            }
            else -> "可用指令：/心 status、/心 calm、/心 reset、/心 panel"
        }
    }

    private fun status(state: EmotionState): String {
        val drives = state.drives
        fun v(key: String): Int = (drives[key] ?: 0.0).toInt()
        val mood = InjectionBuilder.moodLabel(state)
        val mindKnot = if (state.mindKnot) "（心结·旧账）" else ""
        val thoughts = ThoughtEngine.summarize(state.thoughts)
        return buildString {
            append("她此刻：").append(EmotionConst.modeCn(state.mode)).append(" · 心情 ").append(mood).append('\n')
            append(
                "依恋 ${v("attachment")} 亲密 ${v("intimacy")} 压力 ${v("stress")} " +
                    "疲惫 ${v("fatigue")} 喜悦 ${v("joy")}"
            ).append('\n')
            append("责怪 ").append(state.blamePressure.toInt()).append(mindKnot)
            append("　期待 ").append(state.expectation.toInt())
            append("　怀疑 ").append(state.doubt.toInt()).append('\n')
            if (thoughts.isEmpty()) {
                append("心里这会儿没挂着什么")
            } else {
                append("心里惦记：").append(thoughts.joinToString("；"))
            }
        }
    }

    private fun isOwner(context: CommandContext, settings: FishHeartSettings): Boolean {
        val owners = settings.ownerIds
        if (context.senderId.isNotBlank() && owners.any { it == context.senderId }) return true
        return context.source == PromptContextSource.C2C && owners.isEmpty()
    }

    private object PromptContextSource {
        const val C2C = "qq_c2c"
    }
}
