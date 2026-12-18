package com.example

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import android.view.WindowManager
import com.example.ui.os.UbuntuBrandColors
import com.example.ui.screens.TerminalScreen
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
                if (hasRunningCommand) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            DisposableEffect(Unit) {
                onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }

            LaunchedEffect(view) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller.show(WindowInsetsCompat.Type.systemBars())
            }

            TermKitTheme(schemeId = settings.themeId) {
                UbuntuCliRoot(viewModel)
            }
        }
    }
}

@Composable
private fun UbuntuCliRoot(viewModel: TermKitViewModel) {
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

    LaunchedEffect(toastEvent) {
        toastEvent?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearToast()
        }
    }

    if (!isSettingsLoaded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(UbuntuBrandColors.AubergineDeep)
        )
        return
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
        modifier = Modifier.fillMaxSize()
    )
}
