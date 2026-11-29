package com.stfxbla.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.stfxbla.app.data.AppSettings
import com.stfxbla.app.data.GameDataImporter
import com.stfxbla.app.data.ImportProgress
import com.stfxbla.app.data.ImportResult
import com.stfxbla.app.data.UpdateCheckResult
import com.stfxbla.app.data.UpdateChecker
import com.stfxbla.app.input.TouchLayoutManager
import com.stfxbla.app.ui.LauncherModal
import com.stfxbla.app.ui.UpdateUiState
import com.stfxbla.app.ui.Y2kLauncherScreen
import com.stfxbla.app.ui.applyImmersiveFullscreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Y2K SEGA / Sonic the Fighters XBLA Jetpack Compose Landscape Launcher.
 */
class LauncherActivity : ComponentActivity() {

    private var dataReady by mutableStateOf(false)
    private var settings by mutableStateOf(AppSettings())
    private var activeModal by mutableStateOf<LauncherModal>(LauncherModal.None)
    private var updateUiState by mutableStateOf(UpdateUiState())

    private var launchAfterImport = false
    private var startupUpdateChecked = false
    private var importJob: Job? = null
    private var refreshJob: Job? = null
    private var saveJob: Job? = null
    private var updateJob: Job? = null

    private val safTreePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            beginSafImport(treeUri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            Y2kLauncherScreen(
                dataReady = dataReady,
                settings = settings,
                activeModal = activeModal,
                updateUiState = updateUiState,
                onPlayClick = ::handlePlayClick,
                onOpenSettings = { activeModal = LauncherModal.Settings },
                onOpenMultiplayer = { activeModal = LauncherModal.Multiplayer },
                onOpenMods = ::openModsModal,
                onDataImportClick = {
                    launchAfterImport = false
                    safTreePicker.launch(null)
                },
                onSelectGameFolderForPlay = {
                    activeModal = LauncherModal.None
                    launchAfterImport = true
                    safTreePicker.launch(null)
                },
                onCancelImport = {
                    importJob?.cancel()
                },
                onSettingsChanged = { updated ->
                    settings = updated
                    saveJob?.cancel()
                    val appCtx = applicationContext
                    saveJob = lifecycleScope.launch(Dispatchers.IO) {
                        updated.save(appCtx)
                    }
                },
                onEditControlsLayout = {
                    activeModal = LauncherModal.None
                    startActivity(Intent(this, LayoutEditorActivity::class.java))
                },
                onResetSettingsAndLayout = {
                    val appCtx = applicationContext
                    lifecycleScope.launch {
                        val reset = withContext(Dispatchers.IO) {
                            TouchLayoutManager.resetDefaults(appCtx)
                            AppSettings.defaultForDevice().also { it.save(appCtx) }
                        }
                        settings = reset
                        Toast.makeText(
                            this@LauncherActivity,
                            "Touch layout & settings reset to device defaults.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onCheckForUpdates = { checkForUpdates(silent = false) },
                onDownloadAndInstallUpdate = ::downloadAndInstallUpdate,
                onDismissModal = { activeModal = LauncherModal.None },
            )
        }

        applyImmersiveFullscreen()
        refreshStateAsync()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        refreshStateAsync()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    override fun onDestroy() {
        importJob?.cancel()
        refreshJob?.cancel()
        saveJob?.cancel()
        updateJob?.cancel()
        super.onDestroy()
    }

    private fun refreshStateAsync() {
        refreshJob?.cancel()
        val appCtx = applicationContext
        refreshJob = lifecycleScope.launch {
            val (loadedSettings, hasData) = withContext(Dispatchers.IO) {
                AppSettings.load(appCtx) to AppSettings.hasValidGameData(appCtx)
            }
            settings = loadedSettings
            dataReady = hasData
            if (!startupUpdateChecked) {
                startupUpdateChecked = true
                updateUiState = updateUiState.copy(
                    currentVersion = UpdateChecker.getCurrentVersion(appCtx),
                )
                checkForUpdates(silent = true)
            }
        }
    }

    private fun checkForUpdates(silent: Boolean) {
        updateJob?.cancel()
        val appCtx = applicationContext
        updateJob = lifecycleScope.launch {
            if (!silent) {
                updateUiState = updateUiState.copy(
                    checking = true,
                    errorMessage = null,
                    statusMessage = "Checking GitHub Releases...",
                )
            }
            val result: UpdateCheckResult = UpdateChecker.checkForUpdates(appCtx)
            if (result.errorMessage != null) {
                if (!silent) {
                    updateUiState = updateUiState.copy(
                        checking = false,
                        currentVersion = result.currentVersion,
                        errorMessage = result.errorMessage,
                        statusMessage = "Update check failed.",
                    )
                } else {
                    updateUiState = updateUiState.copy(
                        checking = false,
                        currentVersion = result.currentVersion,
                    )
                }
                return@launch
            }
            updateUiState = updateUiState.copy(
                checking = false,
                currentVersion = result.currentVersion,
                latestVersion = result.latestVersion,
                updateAvailable = result.updateAvailable,
                releaseName = result.releaseName,
                releaseNotes = result.releaseNotes,
                assetName = result.assetName,
                downloadUrl = result.downloadUrl,
                errorMessage = null,
                statusMessage = if (result.updateAvailable) {
                    "Update available: v${result.latestVersion}"
                } else {
                    "Up to date (v${result.currentVersion})"
                },
            )
        }
    }

    private fun downloadAndInstallUpdate() {
        val url = updateUiState.downloadUrl
        if (url.isBlank() || updateUiState.downloading) return
        val fileName = updateUiState.assetName.ifBlank { "SonicTheFighters-update.apk" }
        val appCtx = applicationContext
        updateJob?.cancel()
        updateJob = lifecycleScope.launch {
            updateUiState = updateUiState.copy(
                downloading = true,
                downloadProgress = 0,
                errorMessage = null,
                statusMessage = "Downloading $fileName...",
            )
            runCatching {
                UpdateChecker.downloadAndVerifyApk(appCtx, url, fileName) { pct ->
                    updateUiState = updateUiState.copy(downloadProgress = pct)
                }
            }.onSuccess { apkFile ->
                updateUiState = updateUiState.copy(
                    downloading = false,
                    downloadProgress = 100,
                    statusMessage = "Downloaded $fileName. Launching installer...",
                )
                val started = UpdateChecker.installApk(this@LauncherActivity, apkFile)
                if (!started) {
                    Toast.makeText(
                        this@LauncherActivity,
                        "Allow 'Install unknown apps' for Sonic the Fighters, then tap Download & Install again.",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }.onFailure { err ->
                updateUiState = updateUiState.copy(
                    downloading = false,
                    errorMessage = err.message ?: "Download failed",
                    statusMessage = "Update download failed.",
                )
            }
        }
    }

    private fun handlePlayClick() {
        if (dataReady) {
            startActivity(Intent(this, StfXblaActivity::class.java))
            return
        }
        val appCtx = applicationContext
        lifecycleScope.launch {
            val hasData = withContext(Dispatchers.IO) {
                AppSettings.hasValidGameData(appCtx)
            }
            dataReady = hasData
            if (hasData) {
                startActivity(Intent(this@LauncherActivity, StfXblaActivity::class.java))
            } else {
                activeModal = LauncherModal.DataRequired
            }
        }
    }

    private fun openModsModal() {
        val appCtx = applicationContext
        lifecycleScope.launch {
            val (modsPath, entries) = withContext(Dispatchers.IO) {
                val modsDir = AppSettings.ensureModsDir(appCtx)
                val list = modsDir.listFiles()
                    ?.sortedBy { it.name.lowercase() }
                    ?.map { it.name to it.isDirectory }
                    ?: emptyList()
                modsDir.absolutePath to list
            }
            activeModal = LauncherModal.Mods(
                modsPath = modsPath,
                entries = entries,
            )
        }
    }

    private fun beginSafImport(treeUri: Uri) {
        importJob?.cancel()
        activeModal = LauncherModal.Importing(ImportProgress(phase = "Preparing SAF import..."))
        importJob = lifecycleScope.launch {
            val result = GameDataImporter.importFromTreeUri(this@LauncherActivity, treeUri) { progress ->
                activeModal = LauncherModal.Importing(progress)
            }
            dataReady = AppSettings.hasValidGameData(this@LauncherActivity)
            when (result) {
                is ImportResult.Success -> {
                    activeModal = LauncherModal.None
                    Toast.makeText(
                        this@LauncherActivity,
                        "Imported ${result.copiedFiles} files cleanly!",
                        Toast.LENGTH_SHORT,
                    ).show()
                    if (launchAfterImport && dataReady) {
                        startActivity(Intent(this@LauncherActivity, StfXblaActivity::class.java))
                    }
                }
                is ImportResult.Error -> {
                    activeModal = LauncherModal.ImportError(result.message)
                }
                ImportResult.Cancelled -> {
                    activeModal = LauncherModal.None
                    Toast.makeText(this@LauncherActivity, "Game data import cancelled.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
