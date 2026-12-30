package com.kaleed.klvpn

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.SetupOptions
import java.io.File

class KLVpnApp : Application() {

    override fun onCreate() {
        super.onCreate()
        setupLibbox()
        createChannel()
    }

    private fun setupLibbox() {
        try {
            val working = File(filesDir, "working").apply { mkdirs() }
            val temp = File(cacheDir, "tmp").apply { mkdirs() }
            val options = SetupOptions()
            options.basePath = filesDir.path
            options.workingPath = working.path
            options.tempPath = temp.path
            Libbox.setup(options)
        } catch (e: Exception) {
            Log.e("KLVpnApp", "libbox setup failed", e)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel("klvpn_status", "KLVPN", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }
}
