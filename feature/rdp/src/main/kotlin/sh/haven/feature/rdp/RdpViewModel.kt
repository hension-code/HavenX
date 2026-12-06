package sh.haven.feature.rdp

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import sh.haven.core.et.EtSessionManager
import sh.haven.core.mosh.MoshSessionManager
import sh.haven.core.rdp.RdpSession
import sh.haven.core.rdp.RdpSessionManager
import sh.haven.core.ssh.SshClient
import sh.haven.core.ssh.SshSessionManager
import sh.haven.rdp.MouseButton
import sh.haven.rdp.RdpException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "RdpViewModel"

/** An active SSH session that can be used for tunneling. */
data class SshTunnelOption(
    val sessionId: String,
    val label: String,
    val profileId: String,
)

@HiltViewModel
class RdpViewModel @Inject constructor(
    private val rdpSessionManager: RdpSessionManager,
    private val sshSessionManager: SshSessionManager,
    private val moshSessionManager: MoshSessionManager,
    private val etSessionManager: EtSessionManager,
) : ViewModel() {

    private val _frame = MutableStateFlow<Bitmap?>(null)
    val frame: StateFlow<Bitmap?> = _frame.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var rdpSession: RdpSession? = null
    private var tunnelPort: Int? = null
    private var tunnelSessionId: String? = null

    // Single ordered channel avoids per-touch coroutine storms and preserves input ordering.
    private val inputChannel = Channel<() -> Unit>(Channel.UNLIMITED)
    private var lastPointerX = Int.MIN_VALUE
    private var lastPointerY = Int.MIN_VALUE
    private var lastPointerMs = 0L

    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (action in inputChannel) {
                try {
                    action()
                } catch (e: Exception) {
                    Log.w(TAG, "RDP input action failed", e)
                }
            }
        }
    }

    fun setActive(active: Boolean) {
        rdpSession?.paused = !active
    }

    /** List active sessions with SSH clients available for tunneling. */
    fun getActiveSshSessions(): List<SshTunnelOption> {
        val ssh = sshSessionManager.activeSessions.map { session ->
            SshTunnelOption(
                sessionId = session.sessionId,
                label = session.label,
                profileId = session.profileId,
            )
        }
        val mosh = moshSessionManager.activeSessions
            .filter { it.sshClient != null }
            .map { session ->
                SshTunnelOption(
                    sessionId = session.sessionId,
                    label = "${session.label} (Mosh)",
                    profileId = session.profileId,
                )
            }
        val et = etSessionManager.activeSessions
            .filter { it.sshClient != null }
            .map { session ->
                SshTunnelOption(
                    sessionId = session.sessionId,
                    label = "${session.label} (ET)",
                    profileId = session.profileId,
                )
            }
        return ssh + mosh + et
    }

    /**
     * Connect RDP through an SSH tunnel.
     * Creates a local port forward and connects RDP to localhost.
     */
    fun connectViaSsh(
        sessionId: String,
        remoteHost: String,
        remotePort: Int,
        username: String,
        password: String,
        domain: String = "",
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _error.value = null
                val client = findSshClient(sessionId)
                    ?: throw IllegalStateException(
                        "SSH session not found. Return to the Terminal tab and check the connection is still active."
                    )
                val forwardHost = RdpSession.stripHostBrackets(remoteHost)
                val localPort = client.setPortForwardingL(
                    "127.0.0.1", 0, forwardHost, remotePort,
                )
                tunnelPort = localPort
                tunnelSessionId = sessionId
                Log.d(TAG, "SSH tunnel: localhost:$localPort -> $forwardHost:$remotePort")
                doConnect("127.0.0.1", localPort, username, password, domain)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "SSH tunnel setup failed", e)
                _error.value = describeError(e, remoteHost, remotePort)
            }
        }
    }

    fun connect(
        host: String,
        port: Int,
        username: String,
        password: String,
        domain: String = "",
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _error.value = null
                doConnect(host, port, username, password, domain)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "RDP connect failed", e)
                _error.value = describeError(e, host, port)
            }
        }
    }

    private fun doConnect(
        host: String,
        port: Int,
        username: String,
        password: String,
        domain: String,
    ) {
        val session = RdpSession(
            sessionId = "rdp-${System.currentTimeMillis()}",
            host = host,
            port = port,
            username = username,
            password = password,
            domain = domain,
        )

        session.onFrameUpdate = { bitmap ->
            _frame.value = bitmap
        }
        session.onError = { e ->
            Log.e(TAG, "RDP error", e)
            _error.value = describeError(e, host, port)
            _connected.value = false
        }

        rdpSession = session
        session.start()
        _connected.value = true
    }

    /** Find the SSH client for a session across all session managers. */
    private fun findSshClient(sessionId: String): SshClient? {
        sshSessionManager.getSession(sessionId)?.let { return it.client }
        moshSessionManager.sessions.value[sessionId]?.sshClient?.let { return it as? SshClient }
        etSessionManager.sessions.value[sessionId]?.sshClient?.let { return it as? SshClient }
        return null
    }

    fun disconnect() {
        viewModelScope.launch(Dispatchers.IO) {
            rdpSession?.close()
            rdpSession = null
            // Tear down SSH tunnel if one was created
            val tp = tunnelPort
            val tsId = tunnelSessionId
            if (tp != null && tsId != null) {
                try {
                    findSshClient(tsId)?.delPortForwardingL("127.0.0.1", tp)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to remove SSH tunnel", e)
                }
                tunnelPort = null
                tunnelSessionId = null
            }
            _connected.value = false
            _frame.value = null
        }
    }

    // --- Input forwarding ---

    fun sendPointer(x: Int, y: Int) {
        val now = System.currentTimeMillis()
        if (x == lastPointerX && y == lastPointerY) return
        if (now - lastPointerMs < 16L) return
        lastPointerX = x
        lastPointerY = y
        lastPointerMs = now
        inputChannel.trySend { rdpSession?.sendMouseMove(x, y) }
    }

    fun sendClick(x: Int, y: Int, button: MouseButton = MouseButton.LEFT) {
        inputChannel.trySend { rdpSession?.sendMouseClick(x, y, button) }
    }

    fun pressButton(button: MouseButton = MouseButton.LEFT) {
        inputChannel.trySend { rdpSession?.sendMouseButton(button, true) }
    }

    fun releaseButton(button: MouseButton = MouseButton.LEFT) {
        inputChannel.trySend { rdpSession?.sendMouseButton(button, false) }
    }

    fun sendKey(scancode: Int, pressed: Boolean) {
        inputChannel.trySend { rdpSession?.sendKey(scancode, pressed) }
    }

    fun typeKey(scancode: Int) {
        inputChannel.trySend {
            rdpSession?.sendKey(scancode, true)
            rdpSession?.sendKey(scancode, false)
        }
    }

    fun typeUnicode(codepoint: Int) {
        inputChannel.trySend {
            rdpSession?.sendUnicodeKey(codepoint, true)
            rdpSession?.sendUnicodeKey(codepoint, false)
        }
    }

    fun scrollUp() {
        inputChannel.trySend { rdpSession?.sendMouseWheel(true, 120) }
    }

    fun scrollDown() {
        inputChannel.trySend { rdpSession?.sendMouseWheel(true, -120) }
    }

    fun sendClipboardText(text: String) {
        inputChannel.trySend { rdpSession?.sendClipboardText(text) }
    }

    override fun onCleared() {
        super.onCleared()
        disconnect()
    }

    companion object {
        /** Map RDP/network exceptions to user-friendly messages. */
        fun describeError(e: Throwable, host: String? = null, port: Int? = null): String {
            val portStr = port?.toString() ?: "3389"
            val hostStr = host?.let { RdpSession.formatConnectHost(it) }?.ifBlank { null } ?: "the remote host"
            return when (e) {
                is RdpException.ConnectionFailed -> buildString {
                    append("Could not connect to $hostStr:$portStr.\n\n")
                    append("Check:\n")
                    append("  - Host address and port are correct\n")
                    append("  - Remote Desktop / xrdp is running on the target machine\n")
                    append("  - Port $portStr is not blocked by a firewall")
                }
                is RdpException.AuthenticationFailed -> buildString {
                    append("Authentication failed.\n\n")
                    append("Check your username and password.\n")
                    append("For xrdp, the username/password should match a system account.\n")
                    append("Domain can usually be left empty for Linux/xrdp connections.")
                }
                is RdpException.TlsException ->
                    "TLS negotiation failed with $hostStr:$portStr. The server may require specific security settings."
                is RdpException.ProtocolException ->
                    "RDP protocol error communicating with $hostStr:$portStr."
                is RdpException.Disconnected ->
                    "Disconnected from $hostStr:$portStr."
                is RdpException.IoException ->
                    "Network I/O error communicating with $hostStr:$portStr."
                is ConnectException -> buildString {
                    append("Connection refused")
                    if (e.message?.contains("refused", ignoreCase = true) == true) {
                        append(". No RDP server appears to be listening on $hostStr:$portStr.\n\n")
                        append("Check:\n")
                        append("  - Remote Desktop is enabled on the target machine\n")
                        append("  - Linux: xrdp is installed and running\n")
                        append("  - Port $portStr is not blocked by a firewall\n")
                        append("  - Verify: ss -tlnp | grep $portStr")
                    }
                }
                is SocketTimeoutException -> buildString {
                    append("Connection timed out reaching $hostStr:$portStr.\n\n")
                    append("Check:\n")
                    append("  - Host address is correct\n")
                    append("  - Port $portStr is not blocked by a firewall\n")
                    append("  - If tunneling through SSH, the SSH session is still connected")
                }
                is UnknownHostException ->
                    "Could not resolve hostname \"$hostStr\". Check the address is correct."
                is NoRouteToHostException ->
                    "No route to $hostStr. Check your network connection and that the host is reachable."
                else -> {
                    val msg = e.message?.takeIf { it.isNotBlank() }
                        ?: e::class.simpleName
                        ?: "Unknown error"
                    when {
                        msg.contains("Authentication", ignoreCase = true) -> buildString {
                            append("Authentication failed.\n\n")
                            append("Check your username and password.\n")
                            append("For xrdp, the username/password should match a system account.\n")
                            append("Domain can usually be left empty for Linux/xrdp connections.")
                        }
                        msg.contains("TLS", ignoreCase = true) || msg.contains("SSL", ignoreCase = true) ->
                            "TLS negotiation failed. The server may require specific security settings."
                        else -> msg
                    }
                }
            }
        }
    }
}
