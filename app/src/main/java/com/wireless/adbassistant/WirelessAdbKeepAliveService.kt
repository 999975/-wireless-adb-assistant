package com.wireless.adbassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import rikka.shizuku.Shizuku

/**
 * Tries to enable wireless ADB on TCP/5555, then verifies the actual LISTEN socket.
 * Shell UID cannot override init/root restrictions; USB-host adb tcpip remains the fallback.
 */
class WirelessAdbKeepAliveService : Service() {
    companion object {
        const val ACTION_START = "com.wireless.adbassistant.action.START_WIRELESS_ADB"
        const val ACTION_STOP = "com.wireless.adbassistant.action.STOP_WIRELESS_ADB"
        private const val CHANNEL_ID = "wireless_adb_keepalive"
        private const val NOTIFICATION_ID = 2406
        private const val CHECK_INTERVAL_MS = 1000L
        private const val START_RETRY_INTERVAL_MS = 30000L
    }

    @Volatile private var running = false
    @Volatile private var workerStarted = false
    private var worker: Thread? = null
    private lateinit var notificationManager: NotificationManager
    @Volatile private var lastNotification = ""

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            running = false
            worker?.interrupt()
            stopForeground(true)
            stopSelf(startId)
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification("正在启动无线 ADB 5555"))
        if (!workerStarted) {
            workerStarted = true
            running = true
            worker = Thread { monitorLoop() }.apply {
                name = "WirelessAdbKeepAlive"
                start()
            }
        }
        return START_STICKY
    }

    private fun monitorLoop() {
        var lastStartAttempt = -START_RETRY_INTERVAL_MS
        while (running) {
            try {
                if (!Shizuku.pingBinder() ||
                    Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED
                ) {
                    updateNotification("等待 Shizuku 连接并授权")
                } else {
                    // Keep the Android USB debugging master switch enabled.
                    var usbDebugEnabled = runShell("settings get global adb_enabled").trim()
                    if (usbDebugEnabled != "1") {
                        runShell("settings put global adb_enabled 1")
                        usbDebugEnabled = runShell("settings get global adb_enabled").trim()
                    }

                    var listening = isPortListening()
                    var adbdState = runShell("getprop init.svc.adbd").trim()
                    var port = runShell("getprop service.adb.tcp.port").trim()
                    val usbState = if (usbDebugEnabled == "1") {
                        "USB 调试已开启"
                    } else {
                        "USB 调试未开启（系统拒绝修改）"
                    }

                    if (listening) {
                        updateNotification("$usbState；无线 ADB 5555 正在监听 · 每 1 秒检测")
                    } else {
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastStartAttempt >= START_RETRY_INTERVAL_MS) {
                            lastStartAttempt = now
                            updateNotification("未检测到 5555，正在尝试启动")
                            runShell("settings put global adb_enabled 1")
                            runShell("setprop service.adb.tcp.port 5555")
                            if (adbdState != "running") {
                                // Best-effort only. Android may reject this for Shell UID.
                                runShell("start adbd")
                            }
                            listening = isPortListening()
                            adbdState = runShell("getprop init.svc.adbd").trim()
                            port = runShell("getprop service.adb.tcp.port").trim()
                        }

                        if (listening) {
                            updateNotification("$usbState；无线 ADB 5555 正在监听 · 每 1 秒检测")
                        } else if (adbdState == "stopped" || adbdState.isBlank()) {
                            updateNotification("$usbState；5555 未启动，请 USB 连接电脑执行 adb tcpip 5555")
                        } else {
                            updateNotification("$usbState；adbd=$adbdState，端口 $port；5555 尚未监听")
                        }
                    }
                }
            } catch (e: Exception) {
                updateNotification("无线 ADB 检查失败：${e.message ?: e.javaClass.simpleName}")
            }

            try {
                Thread.sleep(CHECK_INTERVAL_MS)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    private fun isPortListening(): Boolean {
        val output = runShell("cat /proc/net/tcp /proc/net/tcp6 2>/dev/null")
        return output.lineSequence().any { line ->
            val columns = line.trim().split(Regex("\\s+"))
            columns.size > 3 &&
                columns[1].substringAfterLast(':').equals("15B3", ignoreCase = true) &&
                columns[3] == "0A"
        }
    }

    private fun runShell(command: String): String {
        val process = Shizuku.newProcess(
            arrayOf("sh", "-c", "$command 2>&1"),
            null,
            null
        )
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        process.waitFor()
        return output.trim()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "无线 ADB 自动启动与保持",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "尝试启动 TCP 5555 并每秒验证真实监听状态"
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
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(message: String) {
        if (!running || message == lastNotification) return
        lastNotification = message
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
