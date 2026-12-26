package com.wireless.adbassistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.text.format.Formatter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    private lateinit var statusView: TextView
    private lateinit var usbDebugView: TextView
    private lateinit var adbdView: TextView
    private lateinit var portView: TextView
    private lateinit var addressView: TextView
    private lateinit var logView: TextView
    private val requestCode = 501
    private val logBuffer = StringBuilder()
    private val busy = AtomicBoolean(false)

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { code, result ->
            if (code == requestCode) {
                appendLog(if (result == PackageManager.PERMISSION_GRANTED) {
                    "Shizuku 授权成功。"
                } else {
                    "Shizuku 授权未通过。"
                })
                refreshStatus()
                if (result == PackageManager.PERMISSION_GRANTED) startWirelessAdbKeepAlive()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createUi()
        try {
            Shizuku.addRequestPermissionResultListener(permissionListener)
        } catch (e: Exception) {
            appendLog("注册 Shizuku 回调失败：${e.message ?: e.javaClass.simpleName}")
        }
        if (hasShizukuPermission()) startWirelessAdbKeepAlive()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permissionListener)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun createUi() {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
        }

        fun text(value: String, size: Float = 16f) =
            TextView(this).apply {
                text = value
                textSize = size
                setPadding(0, 8, 0, 8)
            }

        fun action(title: String, callback: () -> Unit) {
            root.addView(Button(this).apply {
                text = title
                setOnClickListener { callback() }
            })
        }

        root.addView(text("无线 ADB 助手", 25f))
        root.addView(text("TCP 端口 5555", 20f))
        statusView = text("Shizuku：正在检测…")
        root.addView(statusView)
        usbDebugView = text("USB 调试：正在检测…")
        root.addView(usbDebugView)
        adbdView = text("adbd 服务：正在检测…")
        root.addView(adbdView)
        portView = text("设备端 TCP 5555：正在检测…")
        root.addView(portView)
        addressView = text("连接地址：获取中…")
        root.addView(addressView)

        action("检查 / 申请 Shizuku 授权") { requestShizukuPermission() }
        action("立即尝试启动无线 ADB 5555") { startWirelessAdb() }
        action("开启 USB 调试与无线 ADB 5555 自动保持（每 1 秒检测）") { startWirelessAdbKeepAlive() }
        action("停止自动保持无线 ADB 5555") { stopWirelessAdbKeepAlive() }
        action("检测端口") { refreshStatus() }
        action("关闭无线 ADB") { stopWirelessAdb() }

        root.addView(text("运行日志", 18f))
        logView = text("")
        root.addView(logView)
        root.addView(text(
            "安全提示：开放 5555 会增加局域网访问风险。仅在可信 Wi‑Fi 下使用，完成后请关闭。ADB 密钥认证不会被本应用绕过。",
            13f
        ))
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun appendLog(message: String) {
        runOnUiThread {
            synchronized(logBuffer) {
                logBuffer.append("• ").append(message).append('\n')
                if (logBuffer.length > 16000) {
                    logBuffer.delete(0, logBuffer.length - 12000)
                }
                logView.text = logBuffer.toString()
            }
        }
    }

    private fun shizukuConnected(): Boolean =
        try { Shizuku.pingBinder() } catch (_: Exception) { false }

    private fun hasShizukuPermission(): Boolean =
        try {
            shizukuConnected() &&
                !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }

    private fun requestShizukuPermission() {
        try {
            if (!shizukuConnected()) {
                appendLog("Shizuku 未连接。请先启动 Shizuku 服务。")
                refreshStatus()
                return
            }
            if (Shizuku.isPreV11()) {
                appendLog("Shizuku 版本过旧，请升级后再试。")
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                appendLog("Shizuku 已授权。")
                refreshStatus()
            } else {
                Shizuku.requestPermission(requestCode)
                appendLog("已请求 Shizuku 授权，请在系统弹窗中允许。")
            }
        } catch (e: Exception) {
            appendLog("Shizuku 授权检查失败：${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun runShell(command: String): String {
        val process = Shizuku.newProcess(
            arrayOf("sh", "-c", "$command 2>&1"),
            null,
            null
        )
        val output = BufferedReader(
            InputStreamReader(process.inputStream, Charsets.UTF_8)
        ).use { it.readText() }
        val exitCode = process.waitFor()
        appendLog("命令：$command；退出码：$exitCode" +
            if (output.isNotBlank()) "；输出：${output.trim()}" else "")
        return output.trim()
    }

    private fun beginOperation(): Boolean {
        if (!busy.compareAndSet(false, true)) {
            appendLog("已有操作正在执行，请稍候。")
            return false
        }
        return true
    }

    private fun finishOperation() {
        busy.set(false)
    }

    private fun startWirelessAdbKeepAlive() {
        if (!hasShizukuPermission()) {
            appendLog("自动启动无线 ADB 5555 需要 Shizuku 已连接并授权。")
            requestShizukuPermission()
            return
        }
        try {
            val intent = Intent(this, WirelessAdbKeepAliveService::class.java)
                .setAction(WirelessAdbKeepAliveService.ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            appendLog("已启动前台服务：尝试开启 TCP 5555，并每 1 秒检查真实监听状态。")
            appendLog("应用打开且 Shizuku 已授权时会自动启动此服务；请保持 Shizuku 服务运行。系统若拒绝启动 adbd，需要电脑端 adb tcpip 5555。")
        } catch (e: Exception) {
            appendLog("启动自动保持服务失败：${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun stopWirelessAdbKeepAlive() {
        try {
            stopService(Intent(this, WirelessAdbKeepAliveService::class.java))
            appendLog("已请求停止无线 ADB 5555 自动保持服务。")
        } catch (e: Exception) {
            appendLog("停止自动保持服务失败：${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun startWirelessAdb() {
        if (!hasShizukuPermission()) {
            appendLog("需要 Shizuku 已连接并授权。")
            requestShizukuPermission()
            return
        }
        if (!beginOperation()) return
        statusView.text = "状态：正在尝试启动…"
        Thread {
            try {
                runShell("settings put global adb_enabled 1")
                runShell("setprop service.adb.tcp.port 5555")
                runShell("start adbd")
                val serviceState = runShell("getprop init.svc.adbd")
                val portProperty = runShell("getprop service.adb.tcp.port")
                val listening = isPortListening()
                runOnUiThread {
                    statusView.text = when {
                        listening -> "状态：5555 正在监听"
                        serviceState == "running" ->
                            "状态：adbd 已运行，但未确认 5555 监听"
                        else ->
                            "状态：未启动；系统可能要求更高权限才能启动 adbd"
                    }
                    appendLog(
                        "复核：service.adb.tcp.port=$portProperty；" +
                            "init.svc.adbd=$serviceState；" +
                            "5555=${if (listening) "LISTEN" else "未监听"}"
                    )
                    if (!listening) {
                        appendLog("属性设置成功不代表端口已开放。")
                        if (serviceState == "stopped") {
                            appendLog("诊断：adbd 仍处于 stopped。当前 Shizuku Shell UID 2000 无权通过 init 启动 adbd（常见报错：start: must be root）。")
                            appendLog("可行替代：用 USB 将设备连接电脑，在电脑的 ADB 终端执行：adb tcpip 5555")
                            appendLog("切换后重新检测端口；电脑与平板需处于同一可信 Wi-Fi。此方法需要已有 USB ADB 调试连接。")
                            appendLog("本应用不会把属性设置成功误报为无线 ADB 已开启，也不会尝试绕过 Android 权限。")
                        }
                    }
                    finishOperation()
                }
            } catch (e: Exception) {
                appendLog("启动操作失败：${e.message ?: e.javaClass.simpleName}")
                runOnUiThread {
                    statusView.text = "状态：启动操作失败"
                    finishOperation()
                }
            }
        }.start()
    }

    private fun stopWirelessAdb() {
        if (!hasShizukuPermission()) {
            appendLog("需要 Shizuku 已连接并授权。")
            requestShizukuPermission()
            return
        }
        if (!beginOperation()) return
        statusView.text = "状态：正在尝试关闭…"
        Thread {
            try {
                runShell("setprop service.adb.tcp.port 0")
                runShell("stop adbd")
                val serviceState = runShell("getprop init.svc.adbd")
                val listening = isPortListening()
                runOnUiThread {
                    statusView.text = if (listening) {
                        "状态：5555 仍在监听"
                    } else {
                        "状态：未检测到 5555 监听"
                    }
                    appendLog(
                        "关闭后复核：adbd=$serviceState；" +
                            "5555=${if (listening) "仍在监听" else "未监听"}"
                    )
                    if (listening) {
                        appendLog("系统未允许关闭 adbd；请通过开发者选项关闭无线 ADB。")
                    }
                    finishOperation()
                }
            } catch (e: Exception) {
                appendLog("关闭操作失败：${e.message ?: e.javaClass.simpleName}")
                runOnUiThread {
                    statusView.text = "状态：关闭操作失败"
                    finishOperation()
                }
            }
        }.start()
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

    private fun refreshStatus() {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val ipValue = if (wifi.isWifiEnabled) wifi.connectionInfo.ipAddress else 0
        val ip = if (ipValue == 0) "Wi‑Fi 未连接" else Formatter.formatIpAddress(ipValue)
        addressView.text = "连接地址：" +
            if (ip == "Wi‑Fi 未连接" || ip == "0.0.0.0") ip else "$ip:5555"

        if (!hasShizukuPermission()) {
            statusView.text = if (shizukuConnected()) {
                "Shizuku：已连接，未授权；请先授权"
            } else {
                "Shizuku：未连接；请先启动服务"
            }
            usbDebugView.text = "USB 调试：无法读取（需要 Shizuku 授权）"
            adbdView.text = "adbd 服务：无法读取"
            portView.text = "设备端 TCP 5555：无法确认是否监听"
            appendLog("尚无 Shizuku Shell 权限，跳过 Shell 检测。")
            return
        }
        if (!beginOperation()) return
        Thread {
            try {
                val usbDebug = runShell("settings get global adb_enabled").ifBlank { "未知" }
                val serviceState = runShell("getprop init.svc.adbd").ifBlank { "未知" }
                val portProperty = runShell("getprop service.adb.tcp.port").ifBlank { "未设置" }
                val listening = isPortListening()
                runOnUiThread {
                    statusView.text = "Shizuku：已连接并授权"
                    usbDebugView.text = "USB 调试：${if (usbDebug == "1") "已开启" else "未开启或无法修改"}"
                    adbdView.text = "adbd 服务：$serviceState"
                    portView.text = if (listening) {
                        "设备端 TCP 5555：正在监听（端口属性：$portProperty）"
                    } else {
                        "设备端 TCP 5555：未监听（端口属性：$portProperty）"
                    }
                    if (!listening && serviceState == "stopped") {
                        appendLog("提示：Shizuku Shell 无法启动 init 管理的 adbd。请使用 USB 连接电脑执行 adb tcpip 5555。")
                    }
                    finishOperation()
                }
            } catch (e: Exception) {
                appendLog("检测失败：${e.message ?: e.javaClass.simpleName}")
                runOnUiThread {
                    statusView.text = "Shizuku：检测失败"
                    usbDebugView.text = "USB 调试：无法确认"
                    adbdView.text = "adbd 服务：无法确认"
                    portView.text = "设备端 TCP 5555：无法确认"
                    finishOperation()
                }
            }
        }.start()
    }
}
