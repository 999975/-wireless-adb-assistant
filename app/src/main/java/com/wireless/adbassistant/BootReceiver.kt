package com.wireless.adbassistant

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Starts the keep-alive foreground service after boot or app replacement.
 * The service waits for Shizuku to become available and reconnects by polling.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val serviceIntent = Intent(context, WirelessAdbKeepAliveService::class.java)
                    .setAction(WirelessAdbKeepAliveService.ACTION_START)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent)
                    } else {
                        context.startService(serviceIntent)
                    }
                } catch (_: Exception) {
                    // Vendor power policies may block background service starts.
                    // The user can still start the service manually from the app.
                }
            }
        }
    }
}
