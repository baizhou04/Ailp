package com.chayu.ainv

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.chayu.ainv.core.plugin.InstalledPlugin
import com.chayu.ainv.core.plugin.PluginStore
import com.chayu.ainv.data.model.BUILT_IN_PLUGINS
import com.chayu.ainv.data.SettingsRepository
import com.chayu.ainv.data.MemoryRepository
import com.chayu.ainv.data.persona.PersonaRepository
import com.chayu.ainv.ui.chat.ChatScreen
import com.chayu.ainv.ui.chat.ChatViewModel
import com.chayu.ainv.ui.memory.MemoryScreen
import com.chayu.ainv.ui.onboarding.OnboardingScreen
import com.chayu.ainv.ui.plugin.MemoryPluginScreen
import com.chayu.ainv.ui.plugin.PluginDetailScreen
import com.chayu.ainv.ui.plugin.PluginPanelScreen
import com.chayu.ainv.ui.plugin.PluginScreen
import com.chayu.ainv.ui.plugin.VisionPluginScreen
import com.chayu.ainv.ui.settings.BackupScreen
import com.chayu.ainv.ui.settings.CharacterScreen
import com.chayu.ainv.ui.settings.PersonaBoardScreen
import com.chayu.ainv.ui.settings.ProviderEditorScreen
import com.chayu.ainv.ui.settings.ProviderListScreen
import com.chayu.ainv.ui.settings.SettingsScreen
import com.chayu.ainv.ui.theme.AinvTheme
import com.chayu.ainv.ui.voice.VoiceCallScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var openChatSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(EXTRA_OPEN_CHAT, false) == true) openChatSignal += 1
        setContent {
            AinvTheme {
                AinvNav(openChatSignal = openChatSignal)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_CHAT, false)) openChatSignal += 1
    }

    companion object {
        const val EXTRA_OPEN_CHAT = "open_chat"
    }
}

@Composable
private fun AinvNav(openChatSignal: Int = 0) {
    val nav = rememberNavController()
    val chatVm: ChatViewModel = viewModel()
    val context = LocalContext.current
    val onboarded = remember { PersonaRepository.get(context).current().onboardingDone }
    LaunchedEffect(openChatSignal) {
        if (openChatSignal > 0) {
            nav.navigate("chat") { launchSingleTop = true }
        }
    }
    val notificationPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    NavHost(
        navController = nav,
        startDestination = if (onboarded) "chat" else "onboarding"
    ) {
        composable("onboarding") {
            val scope = rememberCoroutineScope()
            OnboardingScreen(
                onDone = {
                    val personaName = PersonaRepository.get(context).current().name
                    scope.launch {
                        runCatching {
                            val repo = SettingsRepository(context)
                            val saved = repo.settings.first()
                            if (personaName.isNotBlank() && saved.characterName != personaName) {
                                val oldName = saved.characterName
                                repo.save(saved.copy(characterName = personaName))
                                if (oldName.isNotBlank() && oldName != personaName) {
                                    MemoryRepository.get(context).renameEntity(oldName, personaName)
                                }
                            }
                        }
                        nav.navigate("chat") {
                            popUpTo("onboarding") { inclusive = true }
                        }
                    }
                }
            )
        }
        composable("chat") {
            ChatScreen(
                vm = chatVm,
                onOpenSettings = { nav.navigate("settings") },
                onOpenCall = { convId -> nav.navigate("call/$convId") }
            )
        }
        composable("settings") {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenProviders = { nav.navigate("providers") },
                onOpenPlugins = { nav.navigate("plugins") },
                onOpenCharacter = { nav.navigate("character") },
                onOpenBackup = { nav.navigate("backup") }
            )
        }
        composable("backup") {
            BackupScreen(onBack = { nav.popBackStack() })
        }
        composable("character") {
            CharacterScreen(
                onBack = { nav.popBackStack() },
                onOpenBoard = { nav.navigate("persona-board") }
            )
        }
        composable("persona-board") {
            PersonaBoardScreen(onBack = { nav.popBackStack() })
        }
        composable("providers") {
            ProviderListScreen(
                onBack = { nav.popBackStack() },
                onEdit = { providerId, presetId ->
                    nav.navigate("provider/$providerId?preset=$presetId")
                }
            )
        }
        composable(
            route = "provider/{id}?preset={preset}",
            arguments = listOf(navArgument("preset") { defaultValue = "" })
        ) { entry ->
            ProviderEditorScreen(
                providerId = entry.arguments?.getString("id").orEmpty(),
                presetId = entry.arguments?.getString("preset").orEmpty(),
                onBack = { nav.popBackStack() }
            )
        }
        composable("memory") {
            MemoryScreen(onBack = { nav.popBackStack() })
        }
        composable("plugins") {
            PluginScreen(
                plugins = BUILT_IN_PLUGINS,
                onBack = { nav.popBackStack() },
                onOpenPlugin = { id -> nav.navigate("plugin/$id") }
            )
        }
        composable("plugin/{id}") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            when (id) {
                "livingmemory" -> MemoryPluginScreen(
                    onBack = { nav.popBackStack() },
                    onOpenMemory = { nav.navigate("memory") }
                )
                "modlens" -> VisionPluginScreen(
                    onBack = { nav.popBackStack() }
                )
                else -> InstalledPluginRoute(
                    id = id,
                    onBack = { nav.popBackStack() },
                    onOpenPanel = { nav.navigate("plugin/$id/panel") }
                )
            }
        }
        composable("plugin/{id}/panel") { entry ->
            val id = entry.arguments?.getString("id").orEmpty()
            val context = LocalContext.current
            val title = remember(id) { PluginStore.get(context).find(id)?.manifest?.displayName ?: "插件面板" }
            PluginPanelScreen(
                id = id,
                title = title,
                onBack = { nav.popBackStack() }
            )
        }
        composable("call/{convId}") { entry ->
            val convId = entry.arguments?.getString("convId").orEmpty()
            VoiceCallScreen(
                convId = convId,
                onHangUp = {
                    chatVm.reload()
                    nav.popBackStack()
                }
            )
        }
    }
}

/** 已安装插件按清单声明渲染详情页与自带面板 */
@Composable
private fun InstalledPluginRoute(id: String, onBack: () -> Unit, onOpenPanel: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PluginStore.get(context) }
    var loaded by remember(id) { mutableStateOf(false) }
    var installed by remember(id) { mutableStateOf<InstalledPlugin?>(null) }
    LaunchedEffect(id) {
        installed = withContext(Dispatchers.IO) { store.find(id) }
        loaded = true
    }
    if (!loaded) return
    if (installed == null) {
        MissingPluginScreen(onBack = onBack)
    } else {
        PluginDetailScreen(id = id, onBack = onBack, onOpenPanel = onOpenPanel)
    }
}

@Composable
private fun MissingPluginScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "这个插件没有安装或已被卸载",
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(onClick = onBack) {
            Text("返回插件列表")
        }
    }
}
