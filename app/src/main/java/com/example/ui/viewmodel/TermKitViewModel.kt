package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ActiveTermuxTask
import com.example.data.local.CommandHistoryEntity
import com.example.data.local.QuickSnippetEntity
import com.example.data.local.TermKitDatabase
import com.example.data.local.TermuxPackageEntity
import com.example.data.local.TermuxReleaseEntity
import com.example.data.local.TerminalPreferences
import com.example.data.local.TerminalSettings
import com.example.data.remote.MirrorCheckResult
import com.example.data.remote.ReleaseAssetItem
import com.example.data.remote.TermuxCommitItem
import com.example.data.remote.TermuxRemoteService
import com.example.data.repository.TermuxRepository
import com.example.terminal.AnsiParser
import com.example.terminal.BridgeResult
import com.example.terminal.CursorStyle
import com.example.terminal.ShellEngine
import com.example.terminal.TerminalLine
import com.example.terminal.TerminalLineKind
import com.example.terminal.TerminalSession
import com.example.terminal.TermuxBridge
import com.example.ui.os.CuratedUbuntuApps
import com.example.ui.os.InstalledUbuntuApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

enum class PackageFilter(val label: String) {
    ALL("Semua"),
    TRACKED("Dipantau"),
    UPGRADABLE("Pembaruan")
}

data class UpdatesUiState(
    val isCheckingReleases: Boolean = false,
    val isLoadingCommits: Boolean = false,
    val isCheckingMirrors: Boolean = false,
    val commits: List<TermuxCommitItem> = emptyList(),
    val mirrors: List<MirrorCheckResult> = emptyList(),
    val errorMessage: String? = null,
    val lastFeedback: String? = null
)

data class PackagesUiState(
    val searchQuery: String = "",
    val selectedFilter: PackageFilter = PackageFilter.ALL,
    val selectedSection: String? = null,
    val isSyncing: Boolean = false,
    val syncMessage: String = "",
    val errorMessage: String? = null
)

class TermKitViewModel(application: Application) : AndroidViewModel(application) {
    private val database = TermKitDatabase.getInstance(application)
    private val preferences = TerminalPreferences(application)
    private val remoteService = TermuxRemoteService()
    val repository = TermuxRepository(
        packageDao = database.packageDao(),
        historyDao = database.historyDao(),
        releaseDao = database.releaseDao(),
        snippetDao = database.snippetDao(),
        preferences = preferences,
        remoteService = remoteService
    )
    val shellEngine = ShellEngine(application, repository)

    private val lineIdCounter = AtomicLong(1L)
    private var sessionCounter = 1
    private val runningJobs = mutableMapOf<String, Job>()
    private var historyNavIndex: Int = -1

    private val _isSettingsLoaded = MutableStateFlow(false)
    val isSettingsLoaded: StateFlow<Boolean> = _isSettingsLoaded.asStateFlow()

    val settings: StateFlow<TerminalSettings> = repository.settings
        .onEach { _isSettingsLoaded.value = true }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TerminalSettings()
        )

    val packages: StateFlow<List<TermuxPackageEntity>> = repository.packages.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val trackedCount: StateFlow<Int> = repository.trackedCount.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = 0
    )

    val upgradableCount: StateFlow<Int> = repository.upgradableCount.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = 0
    )

    val history: StateFlow<List<CommandHistoryEntity>> = repository.history.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val releases: StateFlow<List<TermuxReleaseEntity>> = repository.releases.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val snippets: StateFlow<List<QuickSnippetEntity>> = repository.snippets.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _sessions = MutableStateFlow<List<TerminalSession>>(emptyList())
    val sessions: StateFlow<List<TerminalSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow("")
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    private val _commandInput = MutableStateFlow("")
    val commandInput: StateFlow<String> = _commandInput.asStateFlow()

    private val _ctrlActive = MutableStateFlow(false)
    val ctrlActive: StateFlow<Boolean> = _ctrlActive.asStateFlow()

    private val _altActive = MutableStateFlow(false)
    val altActive: StateFlow<Boolean> = _altActive.asStateFlow()

    private val _packagesUi = MutableStateFlow(PackagesUiState())
    val packagesUi: StateFlow<PackagesUiState> = _packagesUi.asStateFlow()

    private val _updatesUi = MutableStateFlow(UpdatesUiState())
    val updatesUi: StateFlow<UpdatesUiState> = _updatesUi.asStateFlow()

    private val _toastEvent = MutableStateFlow<String?>(null)
    val toastEvent: StateFlow<String?> = _toastEvent.asStateFlow()

    private val _openGuiDesktopEvent = MutableStateFlow(0)
    val openGuiDesktopEvent: StateFlow<Int> = _openGuiDesktopEvent.asStateFlow()

    init {
        val first = createSessionObject("Sesi 1")
        _sessions.value = listOf(first)
        _activeSessionId.value = first.id
    }

    private fun createSessionObject(title: String): TerminalSession {
        val currentSettings = settings.value
        val bannerLines = shellEngine.welcomeBanner(currentSettings).map { (txt, kind) ->
            TerminalLine(id = lineIdCounter.incrementAndGet(), text = txt, kind = kind)
        }
        return TerminalSession(
            title = title,
            workingDir = shellEngine.homeDir.absolutePath,
            envVars = shellEngine.defaultEnvVars(),
            lines = bannerLines
        )
    }

    fun clearToast() {
        _toastEvent.value = null
    }

    fun createNewSession() {
        sessionCounter++
        val newSession = createSessionObject("Sesi $sessionCounter")
        _sessions.update { it + newSession }
        _activeSessionId.value = newSession.id
        _commandInput.value = ""
        historyNavIndex = -1
    }

    fun selectSession(sessionId: String) {
        if (_sessions.value.any { it.id == sessionId }) {
            _activeSessionId.value = sessionId
            historyNavIndex = -1
        }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        _sessions.update { list ->
            list.map { if (it.id == sessionId) it.copy(title = clean.take(18)) else it }
        }
    }

    fun closeSession(sessionId: String) {
        shellEngine.stopSession(sessionId)
        runningJobs.remove(sessionId)?.cancel()
        val current = _sessions.value
        if (current.size <= 1) {
            val reset = createSessionObject("Sesi 1")
            _sessions.value = listOf(reset)
            _activeSessionId.value = reset.id
            return
        }
        val remaining = current.filterNot { it.id == sessionId }
        _sessions.value = remaining
        if (_activeSessionId.value == sessionId) {
            _activeSessionId.value = remaining.last().id
        }
    }

    fun updateCommandInput(value: String) {
        if (_ctrlActive.value && value.length > _commandInput.value.length) {
            val addedChar = value.last().lowercaseChar()
            _ctrlActive.value = false
            handleCtrlShortcut(addedChar)
            return
        }
        _commandInput.value = value
        historyNavIndex = -1
    }

    fun toggleCtrl() {
        _ctrlActive.update { !it }
    }

    fun toggleAlt() {
        _altActive.update { !it }
    }

    fun handleCtrlShortcut(key: Char) {
        when (key) {
            'c' -> {
                val active = activeSessionOrNull() ?: return
                if (active.isRunning) {
                    stopActiveSession()
                } else if (_commandInput.value.isNotEmpty()) {
                    appendLine(active.id, "${shellEngine.formatPromptPath(active.workingDir)} \$ ${_commandInput.value}^C", TerminalLineKind.WARNING)
                    _commandInput.value = ""
                }
            }
            'l' -> clearActiveTerminal()
            'd' -> {
                if (_commandInput.value.isNotEmpty()) {
                    _commandInput.value = ""
                } else {
                    _toastEvent.value = "Gunakan perintah 'exit' untuk menutup sesi"
                }
            }
            'u' -> _commandInput.value = ""
            else -> {
                _toastEvent.value = "CTRL+${key.uppercaseChar()}"
            }
        }
    }

    fun navigateHistory(up: Boolean) {
        val items = history.value.map { it.command }.distinct()
        if (items.isEmpty()) return
        if (up) {
            val next = (historyNavIndex + 1).coerceAtMost(items.lastIndex)
            historyNavIndex = next
            _commandInput.value = items[next]
        } else {
            val next = historyNavIndex - 1
            if (next < 0) {
                historyNavIndex = -1
                _commandInput.value = ""
            } else {
                historyNavIndex = next
                _commandInput.value = items[next]
            }
        }
    }

    fun clearActiveTerminal() {
        val id = _activeSessionId.value
        _sessions.update { list ->
            list.map { if (it.id == id) it.copy(lines = emptyList()) else it }
        }
    }

    fun stopActiveSession() {
        val id = _activeSessionId.value
        shellEngine.stopSession(id)
        runningJobs.remove(id)?.cancel()
        appendLine(id, "^C — Proses dihentikan oleh pengguna.", TerminalLineKind.WARNING)
        _sessions.update { list ->
            list.map {
                if (it.id == id) it.copy(isRunning = false, currentCommand = "", lastExitCode = 130) else it
            }
        }
    }

    fun submitCommand(overrideCommand: String? = null) {
        val raw = (overrideCommand ?: _commandInput.value).trim()
        val session = activeSessionOrNull() ?: return
        if (overrideCommand == null) {
            _commandInput.value = ""
        }
        _ctrlActive.value = false
        _altActive.value = false
        historyNavIndex = -1

        val promptPrefix = if (settings.value.sendTerminalToUbuntu) {
            "root@${settings.value.activeDistro}:~ #"
        } else {
            "${shellEngine.formatPromptPath(session.workingDir)} $"
        }
        appendLine(session.id, "$promptPrefix $raw", TerminalLineKind.PROMPT)
        if (raw.isEmpty()) return

        if (session.isRunning) {
            appendLine(session.id, "Tunggu perintah sebelumnya selesai atau tekan CTRL+C.", TerminalLineKind.WARNING)
            return
        }

        _sessions.update { list ->
            list.map {
                if (it.id == session.id) it.copy(isRunning = true, currentCommand = raw) else it
            }
        }

        val startMs = System.currentTimeMillis()
        val job = viewModelScope.launch {
            val result = shellEngine.execute(
                session = session,
                rawInput = raw,
                settings = settings.value,
                emit = { lineText, kind ->
                    appendLine(session.id, lineText, kind)
                }
            )
            val durationMs = System.currentTimeMillis() - startMs
            repository.logCommand(raw, session.workingDir, result.exitCode, durationMs)

            if (result.clearRequested) {
                clearActiveTerminal()
            }
            if (result.exitSessionRequested) {
                closeSession(session.id)
                return@launch
            }
            _sessions.update { list ->
                list.map { s ->
                    if (s.id == session.id) {
                        s.copy(
                            workingDir = result.newWorkingDir ?: s.workingDir,
                            envVars = result.newEnvVars ?: s.envVars,
                            aliases = result.newAliases ?: s.aliases,
                            isRunning = false,
                            currentCommand = "",
                            lastExitCode = result.exitCode
                        )
                    } else s
                }
            }
            runningJobs.remove(session.id)
        }
        runningJobs[session.id] = job
    }

    fun activeSessionPlainText(): String {
        val active = activeSessionOrNull() ?: return ""
        return active.lines.joinToString("\n") { AnsiParser.stripAnsi(it.text) }
    }

    fun activeSessionOrNull(): TerminalSession? =
        _sessions.value.firstOrNull { it.id == _activeSessionId.value } ?: _sessions.value.firstOrNull()

    private fun appendLine(sessionId: String, text: String, kind: TerminalLineKind) {
        val splitLines = text.split('\n')
        val newEntries = splitLines.map { line ->
            TerminalLine(id = lineIdCounter.incrementAndGet(), text = line, kind = kind)
        }
        _sessions.update { list ->
            list.map { session ->
                if (session.id == sessionId) {
                    val combined = (session.lines + newEntries).takeLast(600)
                    session.copy(lines = combined)
                } else session
            }
        }
    }

    // --- Packages Screen ---

    fun updatePackageSearch(query: String) {
        _packagesUi.update { it.copy(searchQuery = query) }
    }

    fun selectPackageFilter(filter: PackageFilter) {
        _packagesUi.update { it.copy(selectedFilter = filter) }
    }

    fun selectPackageSection(section: String?) {
        _packagesUi.update { it.copy(selectedSection = section) }
    }

    fun syncPackagesFromTermux() {
        if (_packagesUi.value.isSyncing) return
        viewModelScope.launch {
            _packagesUi.update {
                it.copy(isSyncing = true, syncMessage = "Menghubungkan ke repositori Termux...", errorMessage = null)
            }
            val currentSettings = settings.value
            val result = repository.syncTermuxPackageIndex(
                preferredMirror = currentSettings.mirrorUrl,
                architecture = currentSettings.architecture,
                onProgress = { msg ->
                    _packagesUi.update { it.copy(syncMessage = msg) }
                }
            )
            result.fold(
                onSuccess = { info ->
                    _packagesUi.update {
                        it.copy(
                            isSyncing = false,
                            syncMessage = "Sinkron ${info.totalPackages} paket (${info.architecture}) selesai",
                            errorMessage = null
                        )
                    }
                    _toastEvent.value = "${info.totalPackages} paket Termux tersinkronisasi"
                },
                onFailure = { err ->
                    _packagesUi.update {
                        it.copy(
                            isSyncing = false,
                            syncMessage = "",
                            errorMessage = err.localizedMessage ?: "Gagal menyinkronkan indeks Termux"
                        )
                    }
                }
            )
        }
    }

    fun toggleTrackPackage(pkg: TermuxPackageEntity) {
        viewModelScope.launch {
            val next = !pkg.isTracked
            repository.setPackageTracked(pkg.name, next)
            _toastEvent.value = if (next) {
                "${pkg.name} ditambahkan ke daftar pantau"
            } else {
                "${pkg.name} dihapus dari daftar pantau"
            }
        }
    }

    fun upgradeAllTracked() {
        viewModelScope.launch {
            val updated = repository.upgradeAllTrackedPackages()
            _toastEvent.value = if (updated > 0) {
                "$updated paket terpantau diperbarui ke versi terbaru"
            } else {
                "Semua paket terpantau sudah terbaru"
            }
        }
    }

    // --- Updates Screen ---

    fun refreshTermuxUpdates() {
        viewModelScope.launch {
            _updatesUi.update { it.copy(isCheckingReleases = true, errorMessage = null, lastFeedback = null) }
            val result = repository.refreshTermuxReleases()
            result.fold(
                onSuccess = { list ->
                    val latestTag = list.firstOrNull()?.tagName.orEmpty()
                    _updatesUi.update {
                        it.copy(
                            isCheckingReleases = false,
                            errorMessage = null,
                            lastFeedback = if (latestTag.isNotBlank()) "Rilis terbaru: $latestTag" else "Data rilis diperbarui"
                        )
                    }
                },
                onFailure = { err ->
                    _updatesUi.update {
                        it.copy(
                            isCheckingReleases = false,
                            errorMessage = err.localizedMessage ?: "Gagal memeriksa rilis Termux dari GitHub"
                        )
                    }
                }
            )
        }
        loadRecentCommits()
        checkMirrors()
    }

    fun loadRecentCommits() {
        viewModelScope.launch {
            _updatesUi.update { it.copy(isLoadingCommits = true) }
            val result = repository.fetchRecentPackageCommits()
            _updatesUi.update { state ->
                state.copy(
                    isLoadingCommits = false,
                    commits = result.getOrDefault(state.commits)
                )
            }
        }
    }

    fun checkMirrors() {
        viewModelScope.launch {
            _updatesUi.update { it.copy(isCheckingMirrors = true) }
            val results = repository.checkAllMirrors()
            _updatesUi.update { it.copy(isCheckingMirrors = false, mirrors = results) }
        }
    }

    fun parseReleaseAssets(assetsJson: String): List<ReleaseAssetItem> =
        repository.parseAssets(assetsJson)

    // --- Settings & Snippets ---

    fun setTheme(themeId: String) = viewModelScope.launch { preferences.setTheme(themeId) }
    fun setFontSize(sizeSp: Float) = viewModelScope.launch { preferences.setFontSize(sizeSp) }
    fun setCursorStyle(style: CursorStyle) = viewModelScope.launch { preferences.setCursorStyle(style) }
    fun setShowExtraKeys(show: Boolean) = viewModelScope.launch { preferences.setShowExtraKeys(show) }
    fun setHapticFeedback(enabled: Boolean) = viewModelScope.launch { preferences.setHapticFeedback(enabled) }
    fun setArchitecture(arch: String) = viewModelScope.launch { preferences.setArchitecture(arch) }
    fun setMirrorUrl(url: String) = viewModelScope.launch { preferences.setMirrorUrl(url) }
    fun setActiveDistro(distro: String) = viewModelScope.launch { preferences.setActiveDistro(distro) }
    fun setSendTerminalToUbuntu(enabled: Boolean) = viewModelScope.launch { preferences.setSendTerminalToUbuntu(enabled) }
    fun setUiMode(mode: String) = viewModelScope.launch { preferences.setUiMode(mode) }
    fun setUbuntuInstalled(installed: Boolean) = viewModelScope.launch { preferences.setUbuntuInstalled(installed) }
    fun setPermissionOnboardingDone(done: Boolean) = viewModelScope.launch { preferences.setPermissionOnboardingDone(done) }

    private val _isDesktopPoweredOn = MutableStateFlow(false)
    val isDesktopPoweredOn: StateFlow<Boolean> = _isDesktopPoweredOn.asStateFlow()

    fun setDesktopPoweredOn(on: Boolean) {
        _isDesktopPoweredOn.value = on
    }

    fun startUbuntuInstallTask(distro: String): BridgeResult {
        val app = getApplication<Application>()
        val pkgName = app.packageName
        val safeDistro = distro.ifBlank { "ubuntu" }
        val distroLabel = safeDistro.replaceFirstChar { it.uppercase() }
        val taskId = UUID.randomUUID().toString().take(8)
        val fullInstallCmd =
            "mkdir -p ~/.termux && " +
                "(grep -q 'allow-external-apps' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps = true' >> ~/.termux/termux.properties) && " +
                "termux-reload-settings && " +
                "pkg update -y && pkg install -y proot-distro && " +
                "proot-distro install $safeDistro ; " +
                "__tk_ec=\$? ; " +
                "__tk_ok=false ; " +
                "([ \$__tk_ec -eq 0 ] || [ -d \"\$PREFIX/var/lib/proot-distro/installed-rootfs/$safeDistro\" ]) && __tk_ok=true ; " +
                "(grep -q 'alias ubuntu-ui=' ~/.bashrc 2>/dev/null || echo 'alias ubuntu-ui=\"am start -n $pkgName/com.example.MainActivity --es mode desktop --ez booted true\"' >> ~/.bashrc) ; " +
                "am start -n $pkgName/com.example.MainActivity --es mode desktop --ez booted \$__tk_ok --ez task_done true --es task_id $taskId --ei exit_code \$__tk_ec"

        val res = TermuxBridge.sendCommand(
            context = app,
            command = fullInstallCmd,
            background = false,
            openTermuxAfter = true
        )
        if (res is BridgeResult.Success) {
            val task = ActiveTermuxTask(
                id = taskId,
                label = "Memasang $distroLabel…",
                type = "install_os",
                startedAtMs = System.currentTimeMillis()
            )
            viewModelScope.launch { preferences.setActiveTask(task) }
        }
        return res
    }

    fun startTrackedTermuxTask(
        label: String,
        type: String,
        command: String,
        pkgMeta: InstalledUbuntuApp? = null
    ): BridgeResult {
        val app = getApplication<Application>()
        val taskId = UUID.randomUUID().toString().take(8)
        val trackedCmd = TermuxBridge.buildTrackedCommand(
            packageName = app.packageName,
            taskId = taskId,
            command = command
        )
        val res = TermuxBridge.sendCommand(
            context = app,
            command = trackedCmd,
            background = false,
            openTermuxAfter = true
        )
        if (res is BridgeResult.Success) {
            val task = ActiveTermuxTask(
                id = taskId,
                label = label,
                type = type,
                startedAtMs = System.currentTimeMillis(),
                pkgId = pkgMeta?.id,
                pkgName = pkgMeta?.name,
                aptPackage = pkgMeta?.aptPackage,
                launchCommand = pkgMeta?.launchCommand,
                pkgCategory = pkgMeta?.category,
                pkgIsCustom = pkgMeta?.isCustom ?: false,
                pkgIsGui = pkgMeta?.isGui ?: false
            )
            viewModelScope.launch { preferences.setActiveTask(task) }
        }
        return res
    }

    fun syncInstalledPackagesFromTermux(): BridgeResult {
        val app = getApplication<Application>()
        val pkgName = app.packageName
        val safeDistro = settings.value.activeDistro.ifBlank { "ubuntu" }
        val taskId = UUID.randomUUID().toString().take(8)
        val checkPairs = CuratedUbuntuApps.all.joinToString(" ") { entry ->
            val primaryPkg = entry.aptPackage.split(" ").first()
            "${entry.id}:$primaryPkg"
        }
        val cmd = "__tk_pkgs=\$(proot-distro login $safeDistro -- bash -lc 'out=\"\"; for p in $checkPairs; do id=\${p%%:*}; pkg=\${p#*:}; dpkg -s \"\$pkg\" >/dev/null 2>&1 && out=\"\${out}\${id},\"; done; printf \"%s\" \"\$out\"') ; " +
            "__tk_ec=\$? ; " +
            "am start -n $pkgName/com.example.MainActivity --ez task_done true --es task_id $taskId --ei exit_code \$__tk_ec --es synced_pkg_ids \"\$__tk_pkgs\""

        val res = TermuxBridge.sendCommand(
            context = app,
            command = cmd,
            background = false,
            openTermuxAfter = true
        )
        if (res is BridgeResult.Success) {
            val task = ActiveTermuxTask(
                id = taskId,
                label = "Memeriksa paket terpasang di $safeDistro…",
                type = "sync_pkgs",
                startedAtMs = System.currentTimeMillis()
            )
            viewModelScope.launch { preferences.setActiveTask(task) }
        }
        return res
    }

    private fun buildStartGuiShellSnippet(): String =
        "mkdir -p ~/.vnc && " +
        "printf '#!/bin/sh\\nunset SESSION_MANAGER\\nunset DBUS_SESSION_BUS_ADDRESS\\nexec dbus-launch --exit-with-session startxfce4\\n' > ~/.vnc/xstartup && " +
        "chmod +x ~/.vnc/xstartup && " +
        "([ -e /tmp/.X1-lock ] || vncserver :1 -geometry 1280x720 -localhost yes -SecurityTypes None) && " +
        "(pgrep -f 'websockify.*6080' >/dev/null 2>&1 || nohup websockify --web=/usr/share/novnc 127.0.0.1:6080 127.0.0.1:5901 >/tmp/novnc.log 2>&1 &)"

    fun installAndStartGuiDesktop(): BridgeResult {
        val safeDistro = settings.value.activeDistro.ifBlank { "ubuntu" }
        val inner = "export DEBIAN_FRONTEND=noninteractive && apt update && " +
            "apt install -y xfce4 xfce4-goodies dbus-x11 tigervnc-standalone-server novnc python3-websockify procps && " +
            buildStartGuiShellSnippet()
        val safeInner = inner.replace("'", "'\"'\"'")
        return startTrackedTermuxTask(
            label = "Memasang Desktop GUI Ubuntu (XFCE + noVNC)…",
            type = "install_gui",
            command = "proot-distro login $safeDistro -- sh -c '$safeInner'"
        )
    }

    fun startGuiDesktopServer(): BridgeResult {
        val context = getApplication<Application>()
        val safeDistro = settings.value.activeDistro.ifBlank { "ubuntu" }
        val safeInner = buildStartGuiShellSnippet().replace("'", "'\"'\"'")
        val wrapped = "proot-distro login $safeDistro -- sh -c '$safeInner'"
        return TermuxBridge.sendCommand(
            context = context,
            command = wrapped,
            background = true,
            openTermuxAfter = false
        )
    }

    fun stopGuiDesktopServer(): BridgeResult {
        val context = getApplication<Application>()
        val safeDistro = settings.value.activeDistro.ifBlank { "ubuntu" }
        val inner = "vncserver -kill :1 2>/dev/null || true; pkill -f 'websockify.*6080' 2>/dev/null || true"
        val safeInner = inner.replace("'", "'\"'\"'")
        val wrapped = "proot-distro login $safeDistro -- sh -c '$safeInner'"
        return TermuxBridge.sendCommand(
            context = context,
            command = wrapped,
            background = true,
            openTermuxAfter = false
        )
    }

    fun launchUbuntuApp(app: InstalledUbuntuApp): BridgeResult {
        val context = getApplication<Application>()
        val distro = settings.value.activeDistro.ifBlank { "ubuntu" }
        if (app.isGui) {
            val guiInner = "(pgrep -f 'websockify.*6080' >/dev/null 2>&1 || (${buildStartGuiShellSnippet()})) && " +
                "DISPLAY=:1 nohup ${app.launchCommand} >/tmp/gui_app.log 2>&1 &"
            val wrapped = "proot-distro login $distro -- sh -c '${guiInner.replace("'", "'\"'\"'")}'"
            val res = TermuxBridge.sendCommand(
                context = context,
                command = wrapped,
                background = true,
                openTermuxAfter = false
            )
            if (res is BridgeResult.Success) {
                _openGuiDesktopEvent.update { it + 1 }
            }
            return res
        }
        val safeCmd = app.launchCommand.replace("'", "'\"'\"'")
        val wrapped = "proot-distro login $distro -- sh -c '$safeCmd ; echo \"\" ; read -r -p \"Tekan Enter untuk menutup...\" _'"
        return TermuxBridge.sendCommand(
            context = context,
            command = wrapped,
            background = false,
            openTermuxAfter = true
        )
    }

    fun completeTermuxTask(
        taskId: String?,
        exitCode: Int?,
        syncedPkgIds: String? = null
    ) {
        val current = settings.value.activeTask
        val succeeded = exitCode == null || exitCode == 0

        if (syncedPkgIds != null && succeeded) {
            val ids = syncedPkgIds.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val matched = CuratedUbuntuApps.all.filter { it.id in ids }.map { it.toInstalled() }
            viewModelScope.launch {
                preferences.syncCuratedUbuntuApps(matched)
                preferences.setActiveTask(null)
            }
            _toastEvent.value = "${matched.size} aplikasi Ubuntu terdeteksi & disinkronkan"
            return
        }

        val matches = current != null && (taskId.isNullOrBlank() || current.id == taskId)
        if (matches || current != null && taskId == null) {
            viewModelScope.launch {
                if (succeeded && current != null) {
                    val pkgId = current.pkgId
                    val pkgName = current.pkgName
                    if (current.type == "install_pkg" && !pkgId.isNullOrBlank() && !pkgName.isNullOrBlank()) {
                        preferences.upsertInstalledUbuntuApp(
                            InstalledUbuntuApp(
                                id = pkgId,
                                name = pkgName,
                                aptPackage = current.aptPackage ?: pkgId,
                                launchCommand = current.launchCommand ?: pkgId,
                                category = current.pkgCategory ?: "Kustom",
                                isCustom = current.pkgIsCustom,
                                isGui = current.pkgIsGui
                            )
                        )
                    } else if (current.type == "remove_pkg" && !pkgId.isNullOrBlank()) {
                        preferences.removeInstalledUbuntuApp(pkgId)
                    } else if (current.type == "install_gui") {
                        preferences.setGuiDesktopInstalled(true)
                        _openGuiDesktopEvent.update { it + 1 }
                    }
                }
                preferences.setActiveTask(null)
            }
            val label = current?.label?.removeSuffix("…") ?: "Proses Termux"
            _toastEvent.value = when {
                succeeded && current?.type == "install_gui" ->
                    "Desktop GUI Ubuntu siap! Membuka jendela Layar GUI…"
                succeeded && current?.type == "install_pkg" ->
                    "${current.pkgName ?: label} terpasang! Kini muncul di Taskbar & Menu Start."
                succeeded && current?.type == "remove_pkg" ->
                    "${current.pkgName ?: label} dihapus dari daftar aplikasi."
                succeeded -> "Selesai: $label"
                else -> "$label selesai dengan kode $exitCode. Cek hasil di Termux."
            }
        } else if (!taskId.isNullOrBlank()) {
            viewModelScope.launch { preferences.setActiveTask(null) }
        }
    }

    fun dismissActiveTask() {
        viewModelScope.launch {
            preferences.setActiveTask(null)
            _toastEvent.value = "Loading ditutup. Periksa hasil proses di Termux."
        }
    }

    fun addSnippet(title: String, command: String, category: String) {
        if (title.isBlank() || command.isBlank()) return
        viewModelScope.launch {
            repository.addSnippet(title, command, category)
            _toastEvent.value = "Cuplikan perintah disimpan"
        }
    }

    fun deleteSnippet(id: Long) {
        viewModelScope.launch {
            repository.deleteSnippet(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _toastEvent.value = "Riwayat perintah dibersihkan"
        }
    }

    fun formatPromptPath(workingDir: String): String = shellEngine.formatPromptPath(workingDir)

    override fun onCleared() {
        super.onCleared()
        runningJobs.values.forEach { it.cancel() }
        _sessions.value.forEach { shellEngine.stopSession(it.id) }
    }
}
