package sh.haven.core.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun `isNewerVersion compares semantic versions accurately`() {
        assertTrue(AppUpdateManager.isNewerVersion("2.6.20", "2.6.19"))
        assertTrue(AppUpdateManager.isNewerVersion("v2.7.0", "2.6.19"))
        assertTrue(AppUpdateManager.isNewerVersion("3.0.0", "2.9.99"))
        assertTrue(AppUpdateManager.isNewerVersion("2.6.20", "2.6.19-debug"))
        assertFalse(AppUpdateManager.isNewerVersion("2.6.19", "2.6.19"))
        assertFalse(AppUpdateManager.isNewerVersion("2.6.19", "2.6.19-debug"))
        assertFalse(AppUpdateManager.isNewerVersion("2.6.18", "2.6.19"))
        assertFalse(AppUpdateManager.isNewerVersion("", "2.6.19"))
    }

    @Test
    fun `selectApkDownloadUrl prefers matching device ABI`() {
        val assets = listOf(
            "havenx-2.6.20-x64-release.apk" to "https://example.com/x64.apk",
            "havenx-2.6.20-arm64-release.apk" to "https://example.com/arm64.apk",
            "havenx-2.6.20-arm64-release.aab" to "https://example.com/arm64.aab",
        )

        assertEquals(
            "https://example.com/arm64.apk",
            AppUpdateManager.selectApkDownloadUrl(assets, arrayOf("arm64-v8a", "armeabi-v7a")),
        )
        assertEquals(
            "https://example.com/x64.apk",
            AppUpdateManager.selectApkDownloadUrl(assets, arrayOf("x86_64")),
        )
        assertEquals(
            "https://example.com/x64.apk",
            AppUpdateManager.selectApkDownloadUrl(assets, emptyArray()),
        )
        assertNull(
            AppUpdateManager.selectApkDownloadUrl(
                listOf("checksums.txt" to "https://example.com/checksums.txt"),
                arrayOf("arm64-v8a"),
            ),
        )
    }
}
