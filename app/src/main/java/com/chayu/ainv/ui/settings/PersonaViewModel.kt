package com.chayu.ainv.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chayu.ainv.data.MemoryRepository
import com.chayu.ainv.data.persona.PersonaProfile
import com.chayu.ainv.data.persona.PersonaRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** 身份、底色、性格描述与关系在首次引导里定死，成长档案只由引擎写，界面只读。 */
class PersonaViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = PersonaRepository.get(app)

    val profile: StateFlow<PersonaProfile> = repo.profile

    fun resetGrowth() = repo.resetGrowth()

    /** 回到第一次见面之前：人格档案恢复初始，她记住的事一并清空，聊天记录不动 */
    fun resetAll(onDone: () -> Unit) {
        viewModelScope.launch {
            repo.resetAll()
            val memory = MemoryRepository.get(getApplication<Application>())
            memory.clearProfile()
            memory.clearRules()
            memory.clearLogs()
            memory.clearPending()
            onDone()
        }
    }
}
