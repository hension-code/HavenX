package sh.haven.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sh.haven.core.data.backup.BackupService
import sh.haven.core.data.db.entities.Snippet
import sh.haven.core.data.preferences.TerminalComboKey
import sh.haven.core.data.preferences.ToolbarLayout
import sh.haven.core.data.preferences.UserPreferencesRepository
import sh.haven.core.data.repository.SnippetRepository
import sh.haven.core.data.update.AppUpdateManager
import sh.haven.core.security.BiometricAuthenticator
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val authenticator: BiometricAuthenticator,
    private val backupService: BackupService,
    private val snippetRepository: SnippetRepository,
    private val appUpdateManager: AppUpdateManager,
) : ViewModel() {

    val biometricAvailable: Boolean =
        authenticator.checkAvailability(appContext) == BiometricAuthenticator.Availability.AVAILABLE

    private val _backupStatus = MutableStateFlow<BackupStatus>(BackupStatus.Idle)
    val backupStatus: StateFlow<BackupStatus> = _backupStatus.asStateFlow()

    sealed interface BackupStatus {
        data object Idle : BackupStatus
        data object InProgress : BackupStatus
        data class Success(val message: String) : BackupStatus
        data class Error(val message: String) : BackupStatus
    }

    fun exportBackup(uri: Uri, password: String) {
        viewModelScope.launch {
            _backupStatus.value = BackupStatus.InProgress
            try {
                val data = backupService.export(password)
                appContext.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                    ?: throw IllegalStateException("Could not open output stream")
                _backupStatus.value = BackupStatus.Success("Backup exported")
            } catch (e: Exception) {
                _backupStatus.value = BackupStatus.Error(e.message ?: "Export failed")
            }
        }
    }

    fun importBackup(uri: Uri, password: String) {
        viewModelScope.launch {
            _backupStatus.value = BackupStatus.InProgress
            try {
                val data = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Could not open input stream")
                val result = backupService.import(data, password)
                val msg = "Restored ${result.count} items" +
                    if (result.errors.isNotEmpty()) " (${result.errors.size} errors)" else ""
                _backupStatus.value = BackupStatus.Success(msg)
            } catch (e: javax.crypto.AEADBadTagException) {
                _backupStatus.value = BackupStatus.Error("Wrong password")
            } catch (e: Exception) {
                _backupStatus.value = BackupStatus.Error(e.message ?: "Import failed")
            }
        }
    }

    fun clearBackupStatus() {
        _backupStatus.value = BackupStatus.Idle
    }

    val biometricEnabled: StateFlow<Boolean> = preferencesRepository.biometricEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val terminalFontSize: StateFlow<Int> = preferencesRepository.terminalFontSize
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            UserPreferencesRepository.DEFAULT_FONT_SIZE,
        )

    val terminalFont: StateFlow<UserPreferencesRepository.TerminalFont> =
        preferencesRepository.terminalFont
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                UserPreferencesRepository.TerminalFont.SYSTEM,
            )

    val theme: StateFlow<UserPreferencesRepository.ThemeMode> = preferencesRepository.theme
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            UserPreferencesRepository.ThemeMode.SYSTEM,
        )

    val languageMode: StateFlow<UserPreferencesRepository.LanguageMode> =
        preferencesRepository.languageMode
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                UserPreferencesRepository.LanguageMode.SYSTEM,
            )

    val autoCheckUpdates: StateFlow<Boolean> =
        preferencesRepository.autoCheckUpdates
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                true,
            )

    val sessionManager: StateFlow<UserPreferencesRepository.SessionManager> =
        preferencesRepository.sessionManager
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                UserPreferencesRepository.SessionManager.NONE,
            )

    val lockTimeout: StateFlow<UserPreferencesRepository.LockTimeout> =
        preferencesRepository.lockTimeout
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                UserPreferencesRepository.LockTimeout.IMMEDIATE,
            )

    fun setLockTimeout(timeout: UserPreferencesRepository.LockTimeout) {
        viewModelScope.launch { preferencesRepository.setLockTimeout(timeout) }
    }

    val sessionCommandOverride: StateFlow<String?> = preferencesRepository.sessionCommandOverride
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setSessionCommandOverride(command: String?) {
        viewModelScope.launch {
            preferencesRepository.setSessionCommandOverride(command)
        }
    }

    val terminalColorScheme: StateFlow<UserPreferencesRepository.TerminalColorScheme> =
        preferencesRepository.terminalColorScheme
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                UserPreferencesRepository.TerminalColorScheme.HAVEN,
            )

    val toolbarLayout: StateFlow<ToolbarLayout> = preferencesRepository.toolbarLayout
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            ToolbarLayout.DEFAULT,
        )

    val toolbarLayoutJson: StateFlow<String> = preferencesRepository.toolbarLayoutJson
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            ToolbarLayout.DEFAULT.toJson(),
        )

    val comboKeys: StateFlow<List<TerminalComboKey>> =
        preferencesRepository.terminalComboKeys
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                sh.haven.core.data.preferences.TerminalComboKeys.PRESETS,
            )

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setBiometricEnabled(enabled)
        }
    }

    fun setTerminalFontSize(sizeSp: Int) {
        viewModelScope.launch {
            preferencesRepository.setTerminalFontSize(sizeSp)
        }
    }

    fun setTerminalFont(font: UserPreferencesRepository.TerminalFont) {
        viewModelScope.launch {
            preferencesRepository.setTerminalFont(font)
        }
    }

    fun setTheme(mode: UserPreferencesRepository.ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setTheme(mode)
        }
    }

    fun setLanguageMode(mode: UserPreferencesRepository.LanguageMode) {
        viewModelScope.launch {
            preferencesRepository.setLanguageMode(mode)
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean, currentVersion: String) {
        viewModelScope.launch {
            preferencesRepository.setAutoCheckUpdates(enabled)
            if (enabled) {
                if (currentVersion.isNotEmpty() && appUpdateManager.updateState.value !is AppUpdateManager.UpdateState.Available) {
                    appUpdateManager.checkUpdate(currentVersion, silent = true)
                }
            } else {
                appUpdateManager.clearAll()
            }
        }
    }

    fun setSessionManager(manager: UserPreferencesRepository.SessionManager) {
        viewModelScope.launch {
            preferencesRepository.setSessionManager(manager)
        }
    }

    fun setTerminalColorScheme(scheme: UserPreferencesRepository.TerminalColorScheme) {
        viewModelScope.launch {
            preferencesRepository.setTerminalColorScheme(scheme)
        }
    }

    fun setToolbarLayout(layout: ToolbarLayout) {
        viewModelScope.launch {
            preferencesRepository.setToolbarLayout(layout)
        }
    }

    fun setToolbarLayoutJson(json: String) {
        viewModelScope.launch {
            preferencesRepository.setToolbarLayoutJson(json)
        }
    }

    fun setComboKeys(keys: List<TerminalComboKey>) {
        viewModelScope.launch {
            preferencesRepository.setTerminalComboKeys(keys)
        }
    }

    val snippets: StateFlow<List<Snippet>> =
        snippetRepository.getAllSnippets()
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                emptyList(),
            )

    fun addSnippet(snippet: Snippet) {
        viewModelScope.launch(Dispatchers.IO) {
            snippetRepository.addSnippet(snippet)
        }
    }

    fun updateSnippet(snippet: Snippet) {
        viewModelScope.launch(Dispatchers.IO) {
            snippetRepository.updateSnippet(snippet)
        }
    }

    fun deleteSnippet(snippet: Snippet) {
        viewModelScope.launch(Dispatchers.IO) {
            snippetRepository.deleteSnippet(snippet)
        }
    }

    fun reorderSnippets(snippets: List<Snippet>) {
        viewModelScope.launch(Dispatchers.IO) {
            snippetRepository.reorderSnippets(snippets)
        }
    }

    val updateState: StateFlow<AppUpdateManager.UpdateState> = appUpdateManager.updateState

    fun checkUpdate(currentVersion: String) {
        appUpdateManager.checkUpdate(currentVersion, silent = false)
    }

    fun resetUpdateState() {
        appUpdateManager.resetNonAvailableState()
    }
}
