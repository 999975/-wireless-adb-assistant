package com.wireless.adbassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import rikka.shizuku.Shizuku

/**
 * Keeps the Android USB debugging setting enabled while this foreground service is running.
 * This does not start/restart adbd and cannot override vendor or init-level restrictions.
 */
class UsbDebugKeepAliveService : Service() {
    companion object {
        const val ACTION_START = "com.wireless.adbassistant.action.KEEP_USB_DEBUG"
        const val ACTION_STOP = "com.wireless.adbassistant.action.STOP_USB_DEBUG_KEEPALIVE"
        private const val CHANNEL_ID = "usb_debug_keepalive"
        private const val NOTIFICATION_ID = 2405
    }

    @Volatile private var running = false
    @Volatile private var workerStarted = false
    private var worker: Thread? = null
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            running = false
            stopForeground(true)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification("正在检查 USB 调试状态"))
        if (!workerStarted) {
            workerStarted = true
            running = true
            worker = Thread { monitorLoop() }.apply {
                name = "UsbDebugKeepAlive"
                start()
            }
        }
        return START_STICKY
    }

    private fun monitorLoop() {
        while (running) {
            try {
                if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    updateNotification("等待 Shizuku 连接并授权")
                } else {
                    val current = runShell("settings get global adb_enabled")
                    if (current.trim() == "1") {
                        updateNotification("USB 调试已开启 · 每 5 秒复核")
                    } else {
                        updateNotification("检测到 USB 调试关闭，正在尝试开启")
                        runShell("settings put global adb_enabled 1")
                        val verified = runShell("settings get global adb_enabled").trim()
                        if (verified == "1") {
                            updateNotification("USB 调试已恢复开启 · 每 5 秒复核")
                        } else {
                            updateNotification("系统拒绝开启 USB 调试，无法保证保持")
                        }
                    }
                }
            } catch (e: Exception) {
                updateNotification("检查失败：${e.message ?: e.javaClass.simpleName}")
            }
            try {
                Thread.sleep(5000)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    private fun runShell(command: String): String {
        val process = Shizuku.newProcess(arrayOf("sh", "-c", command), null, null)
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val error = process.errorStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val exit = process.waitFor()
        if (exit != 0 && error.isNotBlank()) {
            throw IllegalStateException(error.trim())
        }
        return output.trim()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "USB 调试自动保持",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "定时检查并尝试保持 USB 调试开启"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("无线 ADB 助手")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.stat_sys_data_usb)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(message: String) {
        if (!running) return
        try {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(message))
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        running = false
        worker?.interrupt()
        worker = null
        workerStarted = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
