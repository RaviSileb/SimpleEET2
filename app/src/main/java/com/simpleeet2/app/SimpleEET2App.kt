package com.simpleeet2.app

import android.app.Application
import android.content.Intent
import android.os.Build
import com.simpleeet2.app.crypto.KnoxVaultManager
import com.simpleeet2.app.daemon.TermuxRestDaemonService
import com.simpleeet2.app.data.AppDatabase

class SimpleEET2App : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize Knox Vault & Database singleton instances
        KnoxVaultManager.getInstance()
        AppDatabase.getDatabase(this)

        // Start background Termux Local REST Daemon (127.0.0.1:8080)
        try {
            val daemonIntent = Intent(this, TermuxRestDaemonService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(daemonIntent)
            } else {
                startService(daemonIntent)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
