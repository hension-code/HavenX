package sh.haven.core.rdp

import android.graphics.Bitmap
import android.util.Log
import sh.haven.rdp.FrameCallback
import sh.haven.rdp.FrameData
import sh.haven.rdp.MouseButton
import sh.haven.rdp.RdpClient
import sh.haven.rdp.RdpConfig
import sh.haven.rdp.RdpException
import java.io.Closeable
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "RdpSession"

/**
 * Wraps an [RdpClient] (IronRDP via UniFFI) with Android-specific
 * bitmap management and lifecycle.
 *
 * Similar pattern to VncClient but adapted for RDP:
 * - RDP uses scancodes, not X11 KeySyms
 * - Frame delivery via polling getFramebuffer() + callback for dirty rects
 * - No mid-session resize (RDP requires reconnect)
 */
class RdpSession(
    val sessionId: String,
    private val host: String,
    private val port: Int,
    private val username: String,
    private val password: String,
    private val domain: String = "",
    private val width: Int = 1920,
    private val height: Int = 1080,
    private val onDisconnected: (() -> Unit)? = null,
) : Closeable {

    @Volatile
    private var closed = false
    @Volatile
    var paused = false
        set(value) {
            field = value
            if (!value && pendingRefresh.compareAndSet(true, false) && !closed) {
                scheduleRefresh(immediate = true)
            }
        }

    private var client: RdpClient? = null
    private var currentBitmap: Bitmap? = null
    // Ping-pong reusable bitmaps avoid allocating ~8.3MB per frame while keeping distinct
    // Bitmap references so StateFlow emits updates to Compose.
    private val displayBitmaps = arrayOfNulls<Bitmap>(2)
    private var displayIndex = 0
    @Volatile
    private var lastRefreshMs = 0L
    private val pendingRefresh = AtomicBoolean(false)
    private val refreshScheduled = AtomicBoolean(false)
    private val refreshExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "rdp-frame-refresh").apply { isDaemon = true }
    }
    @Volatile
    private var scheduledTask: ScheduledFuture<*>? = null

    /** Called on frame updates. Set by the ViewModel. */
    var onFrameUpdate: ((Bitmap) -> Unit)? = null

    /** Called when an error occurs. */
    var onError: ((Throwable) -> Unit)? = null

    /**
     * Start the RDP connection on the current thread.
     * Call from Dispatchers.IO.
     */
    fun start() {
        if (closed) return
        val connectHost = formatConnectHost(host)
        Log.d(TAG, "Starting RDP session $sessionId: $connectHost:$port user=$username")

        try {
            val config = RdpConfig(
                username = username,
                password = password,
                domain = domain,
                width = width.toUShort(),
                height = height.toUShort(),
                colorDepth = 32u,
            )

            val c = RdpClient(config)
            client = c

            c.setFrameCallback(object : FrameCallback {
                override fun onFrameUpdate(x: UShort, y: UShort, w: UShort, h: UShort) {
                    if (closed) return
                    if (paused) {
                        pendingRefresh.set(true)
                        return
                    }
                    scheduleRefresh(immediate = false)
                }

                override fun onResize(width: UShort, height: UShort) {
                    if (closed) return
                    Log.d(TAG, "Desktop resized: ${width}x${height}")
                    synchronized(this@RdpSession) {
                        displayBitmaps[0] = null
                        displayBitmaps[1] = null
                        currentBitmap = null
                    }
                    if (paused) {
                        pendingRefresh.set(true)
                    } else {
                        scheduleRefresh(immediate = true)
                    }
                }
            })

            c.connect(connectHost, port.toUShort())
            Log.d(TAG, "RDP connected to $connectHost:$port")

            // Initial frame
            refreshBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "RDP connection failed", e)
            onError?.invoke(e)
            onDisconnected?.invoke()
            throw e
        }
    }

    private fun scheduleRefresh(immediate: Boolean) {
        if (closed) return
        val now = System.currentTimeMillis()
        val elapsed = now - lastRefreshMs
        if (immediate || elapsed >= MIN_FRAME_INTERVAL_MS) {
            if (refreshScheduled.compareAndSet(false, true)) {
                try {
                    refreshExecutor.execute {
                        refreshScheduled.set(false)
                        if (!closed && !paused) refreshBitmap()
                    }
                } catch (_: Exception) {
                    refreshScheduled.set(false)
                }
            }
        } else if (refreshScheduled.compareAndSet(false, true)) {
            val delayMs = (MIN_FRAME_INTERVAL_MS - elapsed).coerceAtLeast(1L)
            try {
                scheduledTask = refreshExecutor.schedule({
                    refreshScheduled.set(false)
                    if (!closed && !paused) refreshBitmap()
                }, delayMs, TimeUnit.MILLISECONDS)
            } catch (_: Exception) {
                refreshScheduled.set(false)
            }
        }
    }

    private fun refreshBitmap() {
        if (closed) return
        val frame = client?.getFramebuffer() ?: return
        lastRefreshMs = System.currentTimeMillis()
        val bitmap = frameToBitmap(frame)
        synchronized(this) {
            currentBitmap = bitmap
        }
        onFrameUpdate?.invoke(bitmap)
    }

    /**
     * Convert FrameData (ARGB_8888 byte array) to a reusable ping-pong Android Bitmap.
     */
    private fun frameToBitmap(frame: FrameData): Bitmap {
        val w = frame.width.toInt()
        val h = frame.height.toInt()
        val bitmap = synchronized(this) {
            displayIndex = displayIndex xor 1
            val existing = displayBitmaps[displayIndex]
            if (existing != null && !existing.isRecycled && existing.width == w && existing.height == h) {
                existing
            } else {
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
                    displayBitmaps[displayIndex] = it
                }
            }
        }
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(frame.pixels))
        return bitmap
    }

    /** Get the current frame as a Bitmap. */
    fun getFrame(): Bitmap? = synchronized(this) { currentBitmap }

    // --- Input forwarding ---

    fun sendKey(scancode: Int, pressed: Boolean) {
        if (closed) return
        client?.sendKey(scancode.toUShort(), pressed)
    }

    fun sendUnicodeKey(codepoint: Int, pressed: Boolean) {
        if (closed) return
        client?.sendUnicodeKey(codepoint.toUInt(), pressed)
    }

    fun sendMouseMove(x: Int, y: Int) {
        if (closed) return
        client?.sendMouseMove(x.toUShort(), y.toUShort())
    }

    fun sendMouseButton(button: MouseButton, pressed: Boolean) {
        if (closed) return
        client?.sendMouseButton(button, pressed)
    }

    fun sendMouseClick(x: Int, y: Int, button: MouseButton = MouseButton.LEFT) {
        if (closed) return
        client?.sendMouseMove(x.toUShort(), y.toUShort())
        client?.sendMouseButton(button, true)
        client?.sendMouseButton(button, false)
    }

    fun sendMouseWheel(vertical: Boolean, delta: Int) {
        if (closed) return
        client?.sendMouseWheel(vertical, delta.toShort())
    }

    fun sendClipboardText(text: String) {
        if (closed) return
        client?.sendClipboardText(text)
    }

    override fun close() {
        if (closed) return
        closed = true
        Log.d(TAG, "Closing RDP session $sessionId")
        scheduledTask?.cancel(false)
        refreshExecutor.shutdownNow()
        try {
            client?.disconnect()
        } catch (e: Exception) {
            Log.w(TAG, "Error disconnecting RDP", e)
        }
        client = null
        synchronized(this) {
            displayBitmaps[0] = null
            displayBitmaps[1] = null
            currentBitmap = null
        }
    }

    companion object {
        private const val MIN_FRAME_INTERVAL_MS = 25L // ~40fps cap to avoid FFI/GC storms
        /**
         * Formats host for Rust's `format!("{}:{}", host, port)` TCP dialer.
         * Bare IPv6 literals (containing ':') are wrapped in brackets so Rust parses them cleanly.
         */
        fun formatConnectHost(host: String): String {
            val trimmed = host.trim()
            if (trimmed.isEmpty()) return trimmed
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) return trimmed
            return if (trimmed.contains(':')) "[$trimmed]" else trimmed
        }

        /** Removes surrounding IPv6 brackets and whitespace (e.g. for SSH port-forwarding targets). */
        fun stripHostBrackets(host: String): String {
            val trimmed = host.trim()
            return if (trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length >= 2) {
                trimmed.substring(1, trimmed.length - 1)
            } else {
                trimmed
            }
        }
    }
}
