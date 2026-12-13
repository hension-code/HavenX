package sh.haven.core.data.update

import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdateManager @Inject constructor() {

    sealed interface UpdateState {
        data object Idle : UpdateState
        data object Checking : UpdateState
        data class Available(
            val versionName: String,
            val releaseNotes: String,
            val downloadUrl: String,
        ) : UpdateState
        data object UpToDate : UpdateState
        data class Error(val message: String) : UpdateState
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    @Volatile
    private var startupChecked = false

    fun checkOnStartupIfNeeded(currentVersion: String) {
        if (startupChecked || _updateState.value is UpdateState.Available) return
        startupChecked = true
        checkUpdate(currentVersion = currentVersion, silent = true)
    }

    fun checkUpdate(currentVersion: String, silent: Boolean = false) {
        if (_updateState.value is UpdateState.Checking) return
        if (!silent) {
            _updateState.value = UpdateState.Checking
        }
        scope.launch {
            try {
                val url = URL(LATEST_RELEASE_API)
                val connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github.v3+json")
                    setRequestProperty("User-Agent", "HavenX-Android")
                }
                try {
                    if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                        val response = connection.inputStream.bufferedReader().use { it.readText() }
                        val json = JSONObject(response)
                        val latestVersion = json.optString("tag_name", "").removePrefix("v").removePrefix("V")
                        val releaseNotes = json.optString("body", "")
                        val assetsArray = json.optJSONArray("assets")
                        val assets = buildList {
                            if (assetsArray != null) {
                                for (i in 0 until assetsArray.length()) {
                                    val asset = assetsArray.getJSONObject(i)
                                    val name = asset.optString("name", "")
                                    val download = asset.optString("browser_download_url", "")
                                    if (name.isNotEmpty() && download.isNotEmpty()) {
                                        add(name to download)
                                    }
                                }
                            }
                        }
                        val downloadUrl = selectApkDownloadUrl(assets, Build.SUPPORTED_ABIS ?: emptyArray())
                        if (latestVersion.isNotEmpty() && !downloadUrl.isNullOrEmpty()) {
                            if (isNewerVersion(latestVersion, currentVersion)) {
                                _updateState.value = UpdateState.Available(
                                    versionName = latestVersion,
                                    releaseNotes = releaseNotes,
                                    downloadUrl = downloadUrl,
                                )
                            } else if (!silent) {
                                _updateState.value = UpdateState.UpToDate
                            }
                        } else if (!silent) {
                            _updateState.value = UpdateState.Error("No APK found in release")
                        }
                    } else if (!silent) {
                        _updateState.value = UpdateState.Error("HTTP ${connection.responseCode}")
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                if (!silent) {
                    _updateState.value = UpdateState.Error(e.message ?: "Unknown error")
                }
            }
        }
    }

    fun resetNonAvailableState() {
        if (_updateState.value !is UpdateState.Available) {
            _updateState.value = UpdateState.Idle
        }
    }

    fun clearAll() {
        _updateState.value = UpdateState.Idle
    }

    companion object {
        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/hension-code/HavenX/releases/latest"

        fun isNewerVersion(latestVersion: String, currentVersion: String): Boolean {
            val latestParts = parseNumericVersion(latestVersion)
            val currentParts = parseNumericVersion(currentVersion)
            if (latestParts.isEmpty() || currentParts.isEmpty()) return false
            val maxLen = maxOf(latestParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val l = latestParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (l != c) return l > c
            }
            return false
        }

        private fun parseNumericVersion(raw: String): List<Int> {
            val cleaned = raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            if (cleaned.isEmpty()) return emptyList()
            return cleaned.split('.').mapNotNull { it.toIntOrNull() }
        }

        fun selectApkDownloadUrl(
            assets: List<Pair<String, String>>,
            supportedAbis: Array<String>,
        ): String? {
            val apkAssets = assets.filter { it.first.endsWith(".apk", ignoreCase = true) }
            if (apkAssets.isEmpty()) return null

            val wantsArm64 = supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) }
            val wantsX64 = supportedAbis.any { it.equals("x86_64", ignoreCase = true) }

            if (wantsArm64) {
                apkAssets.firstOrNull {
                    val lower = it.first.lowercase()
                    lower.contains("arm64") || lower.contains("aarch64")
                }?.let { return it.second }
            }
            if (wantsX64) {
                apkAssets.firstOrNull {
                    val lower = it.first.lowercase()
                    lower.contains("x64") || lower.contains("x86_64")
                }?.let { return it.second }
            }
            return apkAssets.first().second
        }
    }
}
