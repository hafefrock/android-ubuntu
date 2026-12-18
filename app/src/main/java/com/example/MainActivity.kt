package com.example

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.widget.Toast
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.os.UbuntuBrandColors
import com.example.ui.screens.TerminalScreen
import com.example.ui.screens.UbuntuDesktopHome
import com.example.ui.theme.TermKitTheme
import com.example.ui.viewmodel.TermKitViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            val viewModel: TermKitViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val sessions by viewModel.sessions.collectAsStateWithLifecycle()
            val hasRunningCommand = sessions.any { it.isRunning }
            val view = LocalView.current

            LaunchedEffect(hasRunningCommand) {
                if (hasRunningCommand) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            DisposableEffect(Unit) {
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            LaunchedEffect(view) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller.show(WindowInsetsCompat.Type.systemBars())
            }

            TermKitTheme(schemeId = settings.themeId) {
                UbuntuRoot(viewModel)
            }
        }
    }
}

@Composable
private fun UbuntuRoot(viewModel: TermKitViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isSettingsLoaded by viewModel.isSettingsLoaded.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val commandInput by viewModel.commandInput.collectAsStateWithLifecycle()
    val ctrlActive by viewModel.ctrlActive.collectAsStateWithLifecycle()
    val altActive by viewModel.altActive.collectAsStateWithLifecycle()
    val snippets by viewModel.snippets.collectAsStateWithLifecycle()
    val toastEvent by viewModel.toastEvent.collectAsStateWithLifecycle()
    var terminalOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(toastEvent) {
        toastEvent?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearToast()
        }
    }
    BackHandler(enabled = terminalOpen) { terminalOpen = false }

    if (!isSettingsLoaded) {
        Box(Modifier.fillMaxSize().background(UbuntuBrandColors.AubergineDeep))
        return
    }

    if (!terminalOpen) {
        UbuntuDesktopHome(
            onOpenTerminal = { terminalOpen = true },
            onShowMessage = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF100D12))) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF211922)).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = Color(0xFFE95420),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(40.dp).clickable { terminalOpen = false }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Kembali ke desktop", tint = Color.White)
                }
            }
            Icon(Icons.Rounded.Terminal, contentDescription = null, tint = Color(0xFFFF9A70))
            Text("Terminal Ubuntu", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        TerminalScreen(
            sessions = sessions,
            activeSessionId = activeSessionId,
            commandInput = commandInput,
            ctrlActive = ctrlActive,
            altActive = altActive,
            settings = settings,
            snippets = snippets,
            formatPromptPath = viewModel::formatPromptPath,
            onSelectSession = viewModel::selectSession,
            onNewSession = viewModel::createNewSession,
            onCloseSession = viewModel::closeSession,
            onRenameSession = viewModel::renameSession,
            onInputChange = viewModel::updateCommandInput,
            onSubmitCommand = viewModel::submitCommand,
            onStopProcess = viewModel::stopActiveSession,
            onClearTerminal = viewModel::clearActiveTerminal,
            onToggleCtrl = viewModel::toggleCtrl,
            onToggleAlt = viewModel::toggleAlt,
            onToggleUbuntuMode = { viewModel.setSendTerminalToUbuntu(true) },
            onNavigateHistory = viewModel::navigateHistory,
            onGetPlainOutput = viewModel::activeSessionPlainText,
            onShowMessage = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
            modifier = Modifier.weight(1f)
        )
    }
}
