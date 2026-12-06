package com.hension.havenx

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import sh.haven.feature.sftp.SftpCacheManager

@HiltAndroidApp
class HavenApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Python/Chaquopy runtime is started lazily in ChaquopyReticulumBridge
        // on the first background Reticulum call to keep cold startup fast.
        appScope.launch {
            SftpCacheManager.trimCache(applicationContext)
        }
    }
}
