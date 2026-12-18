package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.QuickSnippetEntity
import com.example.data.local.TerminalSettings
import com.example.terminal.CursorStyle
import com.example.terminal.ExtraKeyType
import com.example.terminal.TerminalSession
import com.example.ui.components.AnsiOutputLine
import com.example.ui.components.ExtraKeysBar
import com.example.ui.components.SessionTabsRow
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalTerminalScheme

private val builtInSuggestions = listOf(
    "ubuntu-install",
    "ubuntu-status",
    "ls /mnt/android-storage",
    "apt update && apt upgrade -y",
    "apt search ",
    "apt install ",
    "htop",
    "ls -la",
    "uname -a",
    "help",
    "clear"
)

@Composable
fun TerminalScreen(
    sessions: List<TerminalSession>,
    activeSessionId: String,
    commandInput: String,
    ctrlActive: Boolean,
    altActive: Boolean,
    settings: TerminalSettings,
    snippets: List<QuickSnippetEntity>,
    formatPromptPath: (String) -> String,
    onSelectSession: (String) -> Unit,
    onNewSession: () -> Unit,
    onCloseSession: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onInputChange: (String) -> Unit,
    onSubmitCommand: (String?) -> Unit,
    onStopProcess: () -> Unit,
    onClearTerminal: () -> Unit,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onToggleUbuntuMode: (Boolean) -> Unit = {},
    onNavigateHistory: (Boolean) -> Unit,
    onGetPlainOutput: () -> String,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = LocalTerminalScheme.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val activeSession = sessions.firstOrNull { it.id == activeSessionId } ?: sessions.firstOrNull()
    val listState = rememberLazyListState()
    var renameTarget by remember { mutableStateOf<TerminalSession?>(null) }
    var renameText by remember { mutableStateOf("") }
    var showStorageAccessDialog by remember { mutableStateOf(false) }
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(commandInput, TextRange(commandInput.length)))
    }

    LaunchedEffect(commandInput) {
        if (textFieldValue.text != commandInput) {
            textFieldValue = TextFieldValue(commandInput, TextRange(commandInput.length))
        }
    }

    val lineCount = activeSession?.lines?.size ?: 0
    LaunchedEffect(lineCount, activeSessionId) {
        if (lineCount > 0) {
            listState.animateScrollToItem(lineCount)
        }
    }

    val quickChips = remember(commandInput, snippets) {
        val pool = (builtInSuggestions + snippets.map { it.command }).distinct()
        if (commandInput.isBlank()) {
            pool.take(6)
        } else {
            pool.filter { it.startsWith(commandInput.trim(), ignoreCase = true) && it != commandInput }
                .take(5)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(scheme.surface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = scheme.accent.copy(alpha = 0.16f),
                shape = RoundedCornerShape(13.dp),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = scheme.accent,
                        modifier = Modifier.size(23.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Ubuntu CLI",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.textPrimary
                )
                Text(
                    text = "UBUNTU 24.04  •  KERNEL ANDROID",
                    fontSize = 9.sp,
                    letterSpacing = 0.35.sp,
                    color = scheme.textSecondary,
                    maxLines = 1
                )
            }
            Surface(
                color = scheme.success.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, scheme.success.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("ubuntu_cli_mode_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(scheme.success)
                    )
                    Text(
                        text = "ROOTLESS",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.success
                    )
                }
            }
            IconButton(
                onClick = { showStorageAccessDialog = true },
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(scheme.surfaceElevated)
                    .testTag("storage_access_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = stringResource(R.string.cd_manage_shared_storage),
                    tint = scheme.accentSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(scheme.surface)
                .padding(start = 6.dp, end = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                SessionTabsRow(
                    sessions = sessions,
                    activeSessionId = activeSessionId,
                    onSelect = onSelectSession,
                    onNew = onNewSession,
                    onClose = onCloseSession,
                    onLongPressRename = { session ->
                        renameTarget = session
                        renameText = session.title
                    }
                )
            }
            IconButton(
                onClick = {
                    val out = onGetPlainOutput()
                    clipboard.setText(AnnotatedString(out))
                    onShowMessage("Output terminal disalin")
                },
                modifier = Modifier.testTag("copy_terminal_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = stringResource(R.string.cd_copy_output),
                    tint = scheme.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = {
                    val out = onGetPlainOutput()
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, out)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Bagikan output terminal"))
                },
                modifier = Modifier.testTag("share_terminal_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = stringResource(R.string.cd_share_output),
                    tint = scheme.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onClearTerminal,
                modifier = Modifier.testTag("clear_terminal_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteSweep,
                    contentDescription = stringResource(R.string.cd_clear_terminal),
                    tint = scheme.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(visible = activeSession?.isRunning == true) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = scheme.accent,
                trackColor = scheme.surfaceElevated
            )
        }
        HorizontalDivider(color = scheme.border.copy(alpha = 0.65f), thickness = 1.dp)

        // Output canvas (pure crisp Windows Terminal black on default Mica theme)
        SelectionContainer(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(scheme.background)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("terminal_output_list"),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(
                    items = activeSession?.lines.orEmpty(),
                    key = { it.id }
                ) { line ->
                    AnsiOutputLine(
                        line = line,
                        fontSizeSp = settings.fontSizeSp
                    )
                }

                // Active live prompt & blinking cursor at bottom
                item(key = "active_cursor_prompt") {
                    ActivePromptCursorRow(
                        promptPath = if (settings.sendTerminalToUbuntu) {
                            "root@${settings.activeDistro}:~"
                        } else {
                            activeSession?.let { formatPromptPath(it.workingDir) } ?: "~"
                        },
                        command = if (activeSession?.isRunning == true) activeSession.currentCommand else commandInput,
                        isRunning = activeSession?.isRunning == true,
                        cursorStyle = settings.cursorStyle,
                        fontSizeSp = settings.fontSizeSp
                    )
                }
            }
        }

        // Quick autocomplete chips shown only while typing (keeps terminal canvas clean)
        if (commandInput.isNotBlank() && quickChips.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(scheme.surface.copy(alpha = 0.9f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                quickChips.forEach { chip ->
                    Surface(
                        color = scheme.surfaceElevated,
                        border = BorderStroke(1.dp, scheme.border),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                if (chip.endsWith(" ")) {
                                    onInputChange(chip)
                                } else {
                                    onSubmitCommand(chip)
                                }
                            }
                            .testTag("quick_chip_${chip.trim().replace(" ", "_")}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = chip.trim(),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = scheme.accentSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = scheme.border.copy(alpha = 0.65f), thickness = 1.dp)

        // Sticky Extra Keys Bar
        if (settings.showExtraKeys) {
            ExtraKeysBar(
                ctrlActive = ctrlActive,
                altActive = altActive,
                hapticEnabled = settings.hapticFeedback,
                onKeyPress = { key ->
                    when (key.type) {
                        ExtraKeyType.MODIFIER_CTRL -> onToggleCtrl()
                        ExtraKeyType.MODIFIER_ALT -> onToggleAlt()
                        ExtraKeyType.ESC -> {
                            if (activeSession?.isRunning == true) onStopProcess() else onInputChange("")
                        }
                        ExtraKeyType.UP -> onNavigateHistory(true)
                        ExtraKeyType.DOWN -> onNavigateHistory(false)
                        ExtraKeyType.LEFT -> {
                            val newPos = (textFieldValue.selection.start - 1).coerceAtLeast(0)
                            textFieldValue = textFieldValue.copy(selection = TextRange(newPos))
                        }
                        ExtraKeyType.RIGHT -> {
                            val newPos = (textFieldValue.selection.start + 1).coerceAtMost(textFieldValue.text.length)
                            textFieldValue = textFieldValue.copy(selection = TextRange(newPos))
                        }
                        ExtraKeyType.HOME -> textFieldValue = textFieldValue.copy(selection = TextRange(0))
                        ExtraKeyType.END -> textFieldValue = textFieldValue.copy(selection = TextRange(textFieldValue.text.length))
                        ExtraKeyType.TAB -> {
                            val match = builtInSuggestions.firstOrNull {
                                it.startsWith(textFieldValue.text.trim(), ignoreCase = true)
                            }
                            if (match != null) {
                                onInputChange(match)
                            } else {
                                insertAtCursor(textFieldValue, "  ") { updated ->
                                    textFieldValue = updated
                                    onInputChange(updated.text)
                                }
                            }
                        }
                        ExtraKeyType.INSERT -> {
                            insertAtCursor(textFieldValue, key.value) { updated ->
                                textFieldValue = updated
                                onInputChange(updated.text)
                            }
                        }
                    }
                }
            )
        }

        // Command Input Dock
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(scheme.surface)
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (ctrlActive) "^" else "$",
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = if (ctrlActive) scheme.warning else scheme.accent,
                modifier = Modifier.padding(end = 8.dp)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .background(scheme.background, RoundedCornerShape(10.dp))
                    .border(1.dp, scheme.border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (textFieldValue.text.isEmpty()) {
                    Text(
                        text = if (ctrlActive) "Tekan c (stop), l (clear)..." else "Ketik perintah Ubuntu (mis: apt update)...",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 13.sp,
                        color = scheme.textSecondary.copy(alpha = 0.6f),
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = textFieldValue,
                    onValueChange = { updated ->
                        textFieldValue = updated
                        onInputChange(updated.text)
                    },
                    singleLine = true,
                    cursorBrush = SolidColor(scheme.cursor),
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 13.5.sp,
                        color = scheme.textPrimary
                    ),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(
                        onSend = { onSubmitCommand(null) }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("terminal_command_input")
                )
            }
            Spacer(Modifier.width(4.dp))
            if (activeSession?.isRunning == true) {
                IconButton(
                    onClick = onStopProcess,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(scheme.error)
                        .testTag("stop_process_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = stringResource(R.string.cd_stop_process),
                        tint = scheme.background
                    )
                }
            } else {
                IconButton(
                    onClick = { onSubmitCommand(null) },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(scheme.accent)
                        .testTag("run_command_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.cd_run_command),
                        tint = scheme.background
                    )
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = scheme.surfaceElevated,
            title = { Text("Ubah Nama Sesi", color = scheme.textPrimary) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Nama sesi") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_session_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameSession(target.id, renameText)
                        renameTarget = null
                    },
                    modifier = Modifier.testTag("rename_session_confirm")
                ) {
                    Text("Simpan", color = scheme.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Batal", color = scheme.textSecondary)
                }
            }
        )
    }

    if (showStorageAccessDialog) {
        AlertDialog(
            onDismissRequest = { showStorageAccessDialog = false },
            containerColor = scheme.surfaceElevated,
            title = { Text("Akses berkas bersama", color = scheme.textPrimary) },
            text = {
                Text(
                    "Izin opsional ini memungkinkan Ubuntu membaca dan menulis penyimpanan bersama melalui /mnt/android-storage. Izin tidak membuka data privat aplikasi lain dan dapat dicabut kapan saja di Setelan Android.",
                    color = scheme.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showStorageAccessDialog = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val appSettings = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            try {
                                context.startActivity(appSettings)
                            } catch (_: ActivityNotFoundException) {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                }.onFailure {
                                    onShowMessage("Tidak dapat membuka setelan akses file pada perangkat ini.")
                                }
                            }
                        } else {
                            onShowMessage("Izin akses bersama ini memerlukan Android 11 atau yang lebih baru.")
                        }
                    }
                ) {
                    Text("Buka Setelan", color = scheme.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStorageAccessDialog = false }) {
                    Text("Nanti", color = scheme.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun ActivePromptCursorRow(
    promptPath: String,
    command: String,
    isRunning: Boolean,
    cursorStyle: CursorStyle,
    fontSizeSp: Float
) {
    val scheme = LocalTerminalScheme.current
    val transition = rememberInfiniteTransition(label = "cursorBlink")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursorAlpha"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
    ) {
        if (isRunning) {
            Text(
                text = "⟳ berjalan: $command",
                fontFamily = JetBrainsMonoFamily,
                fontSize = (fontSizeSp - 0.5f).sp,
                color = scheme.warning
            )
        } else {
            Text(
                text = "$promptPath ",
                fontFamily = JetBrainsMonoFamily,
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.promptPath
            )
            Text(
                text = "$ ",
                fontFamily = JetBrainsMonoFamily,
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.promptUser
            )
            if (command.isNotEmpty()) {
                Text(
                    text = command,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = fontSizeSp.sp,
                    color = scheme.textPrimary
                )
            }
            Spacer(Modifier.width(2.dp))
            when (cursorStyle) {
                CursorStyle.BLOCK -> Box(
                    modifier = Modifier
                        .alpha(alpha)
                        .width(8.dp)
                        .height((fontSizeSp * 1.15f).dp)
                        .background(scheme.cursor)
                )
                CursorStyle.UNDERLINE -> Box(
                    modifier = Modifier
                        .alpha(alpha)
                        .width(9.dp)
                        .height(2.5.dp)
                        .align(Alignment.Bottom)
                        .background(scheme.cursor)
                )
                CursorStyle.BAR -> Box(
                    modifier = Modifier
                        .alpha(alpha)
                        .width(2.dp)
                        .height((fontSizeSp * 1.15f).dp)
                        .background(scheme.cursor)
                )
            }
        }
    }
}

private fun insertAtCursor(
    current: TextFieldValue,
    insertion: String,
    onResult: (TextFieldValue) -> Unit
) {
    val start = current.selection.start.coerceIn(0, current.text.length)
    val end = current.selection.end.coerceIn(0, current.text.length)
    val updatedText = buildString {
        append(current.text.substring(0, start))
        append(insertion)
        append(current.text.substring(end))
    }
    val cursor = start + insertion.length
    onResult(TextFieldValue(updatedText, TextRange(cursor)))
}
