package com.chayu.ainv.ui.onboarding

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayu.ainv.data.persona.PersonaCards
import com.chayu.ainv.data.persona.PersonaRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 首次引导的四页状态。文案和选择都留在 ViewModel 里，
 * 旋转屏幕或短暂离开页面后回来不会丢，保存完成再让界面跳主界面。
 */
class OnboardingViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PersonaRepository.get(application)

    var step by mutableIntStateOf(0)
        private set

    var name by mutableStateOf("")
        private set
    var callMe by mutableStateOf("")
        private set
    var age by mutableStateOf("")
        private set
    var gender by mutableStateOf("")
        private set
    var identity by mutableStateOf("")
        private set
    var appearance by mutableStateOf("")
        private set

    var cards by mutableStateOf<List<String>>(emptyList())
        private set
    var personaText by mutableStateOf("")
        private set
    var relationId by mutableStateOf("")
        private set

    var saving by mutableStateOf(false)
        private set
    var finished by mutableStateOf(false)
        private set
    var saveError by mutableStateOf<String?>(null)
        private set

    val stepTitle: String
        get() = when (step) {
            0 -> "她是谁"
            1 -> "性格底色"
            2 -> "她的性格"
            else -> "你和她的关系"
        }

    val stepSubtitle: String
        get() = when (step) {
            0 -> "先把她的基本设定定下来，之后由她自己慢慢长"
            1 -> "选 1-3 张底色，决定她一开始的性格"
            2 -> "用你自己的话写，越具体她越像"
            else -> "选一个起点，关系之后会随相处变化"
        }

    val isLastStep: Boolean
        get() = step == STEP_COUNT - 1

    val personaLength: Int
        get() = personaText.trim().length

    private val ageValue: Int?
        get() = age.toIntOrNull()?.takeIf { it in 1..99 }

    val canContinue: Boolean
        get() = when (step) {
            0 -> name.isNotBlank() &&
                callMe.isNotBlank() &&
                ageValue != null &&
                gender.isNotBlank() &&
                identity.isNotBlank() &&
                appearance.isNotBlank()

            1 -> cards.size in 1..PersonaCards.MAX_PICK
            2 -> personaLength >= MIN_PERSONA_LENGTH
            else -> relationId.isNotBlank()
        }

    /** 底部按钮上方的提示，填完整后返回 null */
    val validationHint: String?
        get() = when (step) {
            0 -> missingFirstStep()
                .takeIf { it.isNotEmpty() }
                ?.let { "还差：" + it.joinToString("、") }

            1 -> if (cards.isEmpty()) "至少选 1 张性格底色" else null

            2 -> if (personaLength < MIN_PERSONA_LENGTH) {
                "再多写 ${MIN_PERSONA_LENGTH - personaLength} 个字，至少 6 个字"
            } else {
                null
            }

            else -> if (relationId.isBlank()) "先选一个你们的关系" else null
        }

    fun updateName(value: String) {
        name = value
        saveError = null
    }

    fun updateCallMe(value: String) {
        callMe = value
        saveError = null
    }

    fun updateAge(value: String) {
        age = value.filter { it.isDigit() }.take(2)
        saveError = null
    }

    fun updateGender(value: String) {
        gender = value
        saveError = null
    }

    fun updateIdentity(value: String) {
        identity = value
        saveError = null
    }

    fun updateAppearance(value: String) {
        appearance = value
        saveError = null
    }

    fun toggleCard(id: String) {
        cards = when {
            id in cards -> cards - id
            cards.size < PersonaCards.MAX_PICK -> cards + id
            else -> cards
        }
        saveError = null
    }

    fun updatePersonaText(value: String) {
        personaText = value
        saveError = null
    }

    fun selectRelation(id: String) {
        relationId = id
        saveError = null
    }

    fun next() {
        if (saving || !canContinue || step >= STEP_COUNT - 1) return
        step += 1
        saveError = null
    }

    fun back() {
        if (saving || step <= 0) return
        step -= 1
        saveError = null
    }

    fun finish() {
        if (!isLastStep || saving || finished || !canContinue) return
        val ageNumber = ageValue ?: return
        val pickedCards = cards.toList()

        saving = true
        saveError = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    repository.completeOnboarding(
                        name = name,
                        callMe = callMe,
                        age = ageNumber,
                        gender = gender,
                        identity = identity,
                        appearance = appearance,
                        cards = pickedCards,
                        personaText = personaText,
                        relationId = relationId
                    )
                }
            }
            saving = false
            result.onSuccess { profile ->
                if (profile.onboardingDone) finished = true else saveError = "保存失败，请重试"
            }.onFailure {
                saveError = "保存失败，请重试"
            }
        }
    }

    private fun missingFirstStep(): List<String> = buildList {
        if (name.isBlank()) add("她的名字")
        if (callMe.isBlank()) add("她怎么称呼你")
        if (ageValue == null) add("年龄")
        if (gender.isBlank()) add("性别")
        if (identity.isBlank()) add("身份")
        if (appearance.isBlank()) add("外貌")
    }

    companion object {
        const val STEP_COUNT = 4
        const val MIN_PERSONA_LENGTH = 6
    }
}
