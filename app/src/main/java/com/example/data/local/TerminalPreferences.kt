package com.example.data.local

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.terminal.CursorStyle
import com.example.ui.os.InstalledUbuntuApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "termkit_prefs")

data class ActiveTermuxTask(
    val id: String,
    val label: String,
    val type: String,
    val startedAtMs: Long,
    val pkgId: String? = null,
    val pkgName: String? = null,
    val aptPackage: String? = null,
    val launchCommand: String? = null,
    val pkgCategory: String? = null,
    val pkgIsCustom: Boolean = false,
    val pkgIsGui: Boolean = false
)

data class TerminalSettings(
    val themeId: String = "ubuntu",
    val fontSizeSp: Float = 13.5f,
    val cursorStyle: CursorStyle = CursorStyle.BLOCK,
    val showExtraKeys: Boolean = true,
    val hapticFeedback: Boolean = true,
    val architecture: String = defaultDeviceArch(),
    val mirrorUrl: String = TermuxMirrors.OFFICIAL,
    val lastPackageSyncMs: Long = 0L,
    val lastReleaseCheckMs: Long = 0L,
    val lastKnownTermuxTag: String = "",
    val activeDistro: String = "ubuntu",
    val sendTerminalToUbuntu: Boolean = true,
    val uiMode: String = "desktop",
    val ubuntuInstalled: Boolean = false,
    val permissionOnboardingDone: Boolean = false,
    val activeTask: ActiveTermuxTask? = null,
    val installedUbuntuApps: List<InstalledUbuntuApp> = emptyList(),
    val guiDesktopInstalled: Boolean = false
) {
    companion object {
        fun defaultDeviceArch(): String {
            val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
            return when {
                abi.contains("arm64") -> "aarch64"
                abi.contains("armeabi") -> "arm"
                abi.contains("x86_64") -> "x86_64"
                abi.contains("x86") -> "i686"
                else -> "aarch64"
            }
        }
    }
}

object TermuxMirrors {
    const val OFFICIAL = "https://packages.termux.dev/apt/termux-main"
    const val CFS = "https://packages-cf.termux.dev/apt/termux-main"
    const val GRIMLER = "https://grimler.se/termux/termux-main"

    val options = listOf(
        MirrorOption("Utama (packages.termux.dev)", OFFICIAL, "Global"),
        MirrorOption("Cloudflare (packages-cf.termux.dev)", CFS, "CDN Cepat"),
        MirrorOption("Grimler (grimler.se)", GRIMLER, "Eropa")
    )

    val architectures = listOf("aarch64", "arm", "x86_64", "i686")
}

data class MirrorOption(
    val label: String,
    val url: String,
    val region: String
)

class TerminalPreferences(private val context: Context) {
    private object Keys {
        val THEME_ID = stringPreferencesKey("theme_id")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val CURSOR_STYLE = stringPreferencesKey("cursor_style")
        val SHOW_EXTRA_KEYS = booleanPreferencesKey("show_extra_keys")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
        val ARCHITECTURE = stringPreferencesKey("architecture")
        val MIRROR_URL = stringPreferencesKey("mirror_url")
        val LAST_PACKAGE_SYNC = longPreferencesKey("last_package_sync")
        val LAST_RELEASE_CHECK = longPreferencesKey("last_release_check")
        val LAST_KNOWN_TAG = stringPreferencesKey("last_known_tag")
        val ACTIVE_DISTRO = stringPreferencesKey("active_distro")
        val SEND_TO_UBUNTU = booleanPreferencesKey("send_to_ubuntu")
        val UI_MODE = stringPreferencesKey("ui_mode")
        val UBUNTU_INSTALLED = booleanPreferencesKey("ubuntu_installed")
        val PERMISSION_ONBOARDING_DONE = booleanPreferencesKey("permission_onboarding_done")
        val ACTIVE_TASK_ID = stringPreferencesKey("active_task_id")
        val ACTIVE_TASK_LABEL = stringPreferencesKey("active_task_label")
        val ACTIVE_TASK_TYPE = stringPreferencesKey("active_task_type")
        val ACTIVE_TASK_STARTED_MS = longPreferencesKey("active_task_started_ms")
        val ACTIVE_TASK_PKG_ID = stringPreferencesKey("active_task_pkg_id")
        val ACTIVE_TASK_PKG_NAME = stringPreferencesKey("active_task_pkg_name")
        val ACTIVE_TASK_APT_PKG = stringPreferencesKey("active_task_apt_pkg")
        val ACTIVE_TASK_LAUNCH_CMD = stringPreferencesKey("active_task_launch_cmd")
        val ACTIVE_TASK_PKG_CATEGORY = stringPreferencesKey("active_task_pkg_category")
        val ACTIVE_TASK_PKG_CUSTOM = booleanPreferencesKey("active_task_pkg_custom")
        val ACTIVE_TASK_PKG_GUI = booleanPreferencesKey("active_task_pkg_gui")
        val INSTALLED_UBUNTU_APPS = stringPreferencesKey("installed_ubuntu_apps_json")
        val GUI_DESKTOP_INSTALLED = booleanPreferencesKey("gui_desktop_installed")
    }

    val settings: Flow<TerminalSettings> = context.dataStore.data.map { prefs ->
        val cursorRaw = prefs[Keys.CURSOR_STYLE] ?: CursorStyle.BLOCK.name
        val cursor = runCatching { CursorStyle.valueOf(cursorRaw) }.getOrDefault(CursorStyle.BLOCK)
        val taskId = prefs[Keys.ACTIVE_TASK_ID]
        val taskLabel = prefs[Keys.ACTIVE_TASK_LABEL]
        val activeTask = if (!taskId.isNullOrBlank() && !taskLabel.isNullOrBlank()) {
            ActiveTermuxTask(
                id = taskId,
                label = taskLabel,
                type = prefs[Keys.ACTIVE_TASK_TYPE] ?: "task",
                startedAtMs = prefs[Keys.ACTIVE_TASK_STARTED_MS] ?: System.currentTimeMillis(),
                pkgId = prefs[Keys.ACTIVE_TASK_PKG_ID],
                pkgName = prefs[Keys.ACTIVE_TASK_PKG_NAME],
                aptPackage = prefs[Keys.ACTIVE_TASK_APT_PKG],
                launchCommand = prefs[Keys.ACTIVE_TASK_LAUNCH_CMD],
                pkgCategory = prefs[Keys.ACTIVE_TASK_PKG_CATEGORY],
                pkgIsCustom = prefs[Keys.ACTIVE_TASK_PKG_CUSTOM] ?: false,
                pkgIsGui = prefs[Keys.ACTIVE_TASK_PKG_GUI] ?: false
            )
        } else {
            null
        }
        val installedApps = decodeInstalledApps(prefs[Keys.INSTALLED_UBUNTU_APPS])
        TerminalSettings(
            themeId = prefs[Keys.THEME_ID] ?: "ubuntu",
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 13.5f).coerceIn(10f, 22f),
            cursorStyle = cursor,
            showExtraKeys = prefs[Keys.SHOW_EXTRA_KEYS] ?: true,
            hapticFeedback = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            architecture = prefs[Keys.ARCHITECTURE] ?: TerminalSettings.defaultDeviceArch(),
            mirrorUrl = prefs[Keys.MIRROR_URL] ?: TermuxMirrors.OFFICIAL,
            lastPackageSyncMs = prefs[Keys.LAST_PACKAGE_SYNC] ?: 0L,
            lastReleaseCheckMs = prefs[Keys.LAST_RELEASE_CHECK] ?: 0L,
            lastKnownTermuxTag = prefs[Keys.LAST_KNOWN_TAG] ?: "",
            activeDistro = prefs[Keys.ACTIVE_DISTRO] ?: "ubuntu",
            // This build is intentionally Ubuntu CLI-only; legacy local/Termux mode is disabled.
            sendTerminalToUbuntu = true,
            uiMode = prefs[Keys.UI_MODE] ?: "desktop",
            ubuntuInstalled = prefs[Keys.UBUNTU_INSTALLED] ?: false,
            permissionOnboardingDone = prefs[Keys.PERMISSION_ONBOARDING_DONE] ?: false,
            activeTask = activeTask,
            installedUbuntuApps = installedApps,
            guiDesktopInstalled = prefs[Keys.GUI_DESKTOP_INSTALLED] ?: false
        )
    }

    suspend fun setTheme(themeId: String) {
        context.dataStore.edit { it[Keys.THEME_ID] = themeId }
    }

    suspend fun setFontSize(sizeSp: Float) {
        context.dataStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(10f, 22f) }
    }

    suspend fun setCursorStyle(style: CursorStyle) {
        context.dataStore.edit { it[Keys.CURSOR_STYLE] = style.name }
    }

    suspend fun setShowExtraKeys(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_EXTRA_KEYS] = show }
    }

    suspend fun setHapticFeedback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setArchitecture(arch: String) {
        context.dataStore.edit { it[Keys.ARCHITECTURE] = arch }
    }

    suspend fun setMirrorUrl(url: String) {
        context.dataStore.edit { it[Keys.MIRROR_URL] = url }
    }

    suspend fun recordPackageSync(timestampMs: Long) {
        context.dataStore.edit { it[Keys.LAST_PACKAGE_SYNC] = timestampMs }
    }

    suspend fun recordReleaseCheck(timestampMs: Long, latestTag: String) {
        context.dataStore.edit {
            it[Keys.LAST_RELEASE_CHECK] = timestampMs
            if (latestTag.isNotBlank()) {
                it[Keys.LAST_KNOWN_TAG] = latestTag
            }
        }
    }

    suspend fun setActiveDistro(distro: String) {
        context.dataStore.edit { it[Keys.ACTIVE_DISTRO] = distro }
    }

    suspend fun setSendTerminalToUbuntu(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SEND_TO_UBUNTU] = true }
    }

    suspend fun setUiMode(mode: String) {
        context.dataStore.edit { it[Keys.UI_MODE] = mode }
    }

    suspend fun setUbuntuInstalled(installed: Boolean) {
        context.dataStore.edit { it[Keys.UBUNTU_INSTALLED] = installed }
    }

    suspend fun setPermissionOnboardingDone(done: Boolean) {
        context.dataStore.edit { it[Keys.PERMISSION_ONBOARDING_DONE] = done }
    }

    suspend fun setActiveTask(task: ActiveTermuxTask?) {
        context.dataStore.edit { prefs ->
            if (task == null) {
                prefs.remove(Keys.ACTIVE_TASK_ID)
                prefs.remove(Keys.ACTIVE_TASK_LABEL)
                prefs.remove(Keys.ACTIVE_TASK_TYPE)
                prefs.remove(Keys.ACTIVE_TASK_STARTED_MS)
                prefs.remove(Keys.ACTIVE_TASK_PKG_ID)
                prefs.remove(Keys.ACTIVE_TASK_PKG_NAME)
                prefs.remove(Keys.ACTIVE_TASK_APT_PKG)
                prefs.remove(Keys.ACTIVE_TASK_LAUNCH_CMD)
                prefs.remove(Keys.ACTIVE_TASK_PKG_CATEGORY)
                prefs.remove(Keys.ACTIVE_TASK_PKG_CUSTOM)
                prefs.remove(Keys.ACTIVE_TASK_PKG_GUI)
            } else {
                prefs[Keys.ACTIVE_TASK_ID] = task.id
                prefs[Keys.ACTIVE_TASK_LABEL] = task.label
                prefs[Keys.ACTIVE_TASK_TYPE] = task.type
                prefs[Keys.ACTIVE_TASK_STARTED_MS] = task.startedAtMs
                task.pkgId?.let { prefs[Keys.ACTIVE_TASK_PKG_ID] = it } ?: prefs.remove(Keys.ACTIVE_TASK_PKG_ID)
                task.pkgName?.let { prefs[Keys.ACTIVE_TASK_PKG_NAME] = it } ?: prefs.remove(Keys.ACTIVE_TASK_PKG_NAME)
                task.aptPackage?.let { prefs[Keys.ACTIVE_TASK_APT_PKG] = it } ?: prefs.remove(Keys.ACTIVE_TASK_APT_PKG)
                task.launchCommand?.let { prefs[Keys.ACTIVE_TASK_LAUNCH_CMD] = it } ?: prefs.remove(Keys.ACTIVE_TASK_LAUNCH_CMD)
                task.pkgCategory?.let { prefs[Keys.ACTIVE_TASK_PKG_CATEGORY] = it } ?: prefs.remove(Keys.ACTIVE_TASK_PKG_CATEGORY)
                prefs[Keys.ACTIVE_TASK_PKG_CUSTOM] = task.pkgIsCustom
                prefs[Keys.ACTIVE_TASK_PKG_GUI] = task.pkgIsGui
            }
        }
    }

    suspend fun setGuiDesktopInstalled(installed: Boolean) {
        context.dataStore.edit { it[Keys.GUI_DESKTOP_INSTALLED] = installed }
    }

    suspend fun upsertInstalledUbuntuApp(app: InstalledUbuntuApp) {
        context.dataStore.edit { prefs ->
            val current = decodeInstalledApps(prefs[Keys.INSTALLED_UBUNTU_APPS]).toMutableList()
            current.removeAll { it.id == app.id }
            current.add(app)
            prefs[Keys.INSTALLED_UBUNTU_APPS] = encodeInstalledApps(current)
        }
    }

    suspend fun removeInstalledUbuntuApp(appId: String) {
        context.dataStore.edit { prefs ->
            val current = decodeInstalledApps(prefs[Keys.INSTALLED_UBUNTU_APPS]).toMutableList()
            current.removeAll { it.id == appId }
            prefs[Keys.INSTALLED_UBUNTU_APPS] = encodeInstalledApps(current)
        }
    }

    suspend fun syncCuratedUbuntuApps(installedCurated: List<InstalledUbuntuApp>) {
        context.dataStore.edit { prefs ->
            val customs = decodeInstalledApps(prefs[Keys.INSTALLED_UBUNTU_APPS]).filter { it.isCustom }
            val merged = (installedCurated + customs).distinctBy { it.id }
            prefs[Keys.INSTALLED_UBUNTU_APPS] = encodeInstalledApps(merged)
        }
    }

    private fun encodeInstalledApps(apps: List<InstalledUbuntuApp>): String {
        val arr = JSONArray()
        apps.forEach { app ->
            val obj = JSONObject()
            obj.put("id", app.id)
            obj.put("name", app.name)
            obj.put("aptPackage", app.aptPackage)
            obj.put("launchCommand", app.launchCommand)
            obj.put("category", app.category)
            obj.put("isCustom", app.isCustom)
            obj.put("isGui", app.isGui)
            obj.put("installedAtMs", app.installedAtMs)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeInstalledApps(raw: String?): List<InstalledUbuntuApp> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val name = obj.optString("name")
                    if (id.isBlank() || name.isBlank()) continue
                    add(
                        InstalledUbuntuApp(
                            id = id,
                            name = name,
                            aptPackage = obj.optString("aptPackage", id),
                            launchCommand = obj.optString("launchCommand", id),
                            category = obj.optString("category", "Kustom"),
                            isCustom = obj.optBoolean("isCustom", false),
                            isGui = obj.optBoolean("isGui", false),
                            installedAtMs = obj.optLong("installedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
