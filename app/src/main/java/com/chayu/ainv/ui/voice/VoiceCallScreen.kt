package com.chayu.ainv.ui.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chayu.ainv.ui.theme.ErrorRed
import com.chayu.ainv.ui.theme.TeaGreen
import com.chayu.ainv.ui.theme.TextSecondary
import com.chayu.ainv.ui.theme.TextTertiary
import com.chayu.ainv.ui.theme.WarmBackground

@Composable
fun VoiceCallScreen(
    convId: String,
    onHangUp: () -> Unit,
    vm: VoiceCallViewModel = viewModel()
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.startCall(convId)
    }

    LaunchedEffect(Unit) {
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (ok) vm.startCall(convId) else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    val pulse by animateFloatAsState(
        targetValue = 1f + state.level * 0.35f,
        label = "pulse"
    )

    val phaseText = when (state.phase) {
        CallPhase.IDLE -> "准备中…"
        CallPhase.LISTENING -> "我在听，你说"
        CallPhase.THINKING -> "正在想…"
        CallPhase.SPEAKING -> "正在说…"
    }

    Surface(color = WarmBackground, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(60.dp))
            Text("AI女友", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(phaseText, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)

            Spacer(Modifier.weight(0.6f))

            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(180.dp)
                        .scale(pulse)
                        .clip(CircleShape)
                        .background(TeaGreen.copy(alpha = 0.12f))
                )
                Box(
                    Modifier
                        .size(120.dp)
                        .scale(pulse)
                        .clip(CircleShape)
                        .background(TeaGreen.copy(alpha = 0.25f))
                )
                Box(
                    Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .background(TeaGreen),
                    contentAlignment = Alignment.Center
                ) {
                    Text("茶", color = Color.White, style = MaterialTheme.typography.titleLarge)
                }
            }

            Spacer(Modifier.weight(0.5f))

            state.error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = ErrorRed,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(20.dp))

            Box(
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(ErrorRed),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.IconButton(
                    onClick = {
                        vm.endCall()
                        onHangUp()
                    }
                ) {
                    Icon(Icons.Default.CallEnd, contentDescription = "挂断", tint = Color.White)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
