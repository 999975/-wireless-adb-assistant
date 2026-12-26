# 无线 ADB 助手

Android 7.0+ 的 Shizuku 辅助无线 ADB 管理工具。使用 Shizuku Shell UID（uid=2000），不需要 Root。

## 功能
- 检查 Shizuku Binder 与授权状态
- 设置 `service.adb.tcp.port=5555` 并尝试启动 adbd
- 读取 `init.svc.adbd`
- 检查 `/proc/net/tcp` 与 `/proc/net/tcp6` 中 5555 是否处于 LISTEN
- 显示 Wi-Fi IP 与连接地址
- 尝试关闭无线 ADB，并以真实监听状态复核
- 前台服务每 1 秒检查 `adb_enabled`，关闭时尝试通过 Shizuku Shell 重新开启 USB 调试

## 重要限制
Shell UID 通常不能执行需要 init/root 权限的 `start adbd`、`stop adbd`。属性设置成功不代表 adbd 已启动，也不代表 5555 正在监听。应用只会在检测到真实监听后报告端口已开放。

无线 ADB 会暴露设备调试入口。只在可信网络使用，并保留 Android ADB 密钥认证；本应用不绕过认证。

## 构建
GitHub Actions 自动构建 Debug APK。最低 Android 7.0（API 24），JDK 17，Android Gradle Plugin 8.2.2。

## USB 调试自动保持

在应用内点击「开启自动保持 USB 调试（每 1 秒检查）」后，会启动前台服务并显示持续通知。服务运行期间每 1 秒读取 `settings get global adb_enabled`；发现不是 `1` 时执行 `settings put global adb_enabled 1`，然后再次读取确认。点击「停止自动保持 USB 调试」即可停止服务。

该功能只保持 Android 的 USB 调试设置，不等于启动 `adbd`。它不能在 Shell UID 无权启动服务时强制启动 `adbd`，不能覆盖华为系统策略，也不能保证应用被强行停止、Shizuku 服务停止或设备重启后仍持续运行。是否真正能通过 USB ADB 连接，仍需电脑端 `adb devices` 验证。

## Windows USB 自动开启无线 ADB

仓库的 `windows` 文件夹提供电脑端监视脚本：

1. Windows 安装 Android SDK Platform-Tools，并确保 `adb.exe` 可用。
2. 平板开启开发者选项中的 USB 调试，用 USB 数据线连接电脑。
3. 首次连接时，在平板上允许此电脑的 RSA 调试授权。
4. 双击 `windows/启动自动开启无线ADB.bat`。
5. 脚本检测到 USB ADB 设备后自动执行 `adb tcpip 5555`，尝试读取 Wi-Fi IP，并连接验证。
6. 拔掉 USB 后，脚本不会执行 `adb usb`、`stop adbd` 或其他关闭命令；无线 ADB 保持开启。

脚本需要保持运行，才能监测之后新插入的 USB ADB 设备。首次运行时请保持平板与电脑连接，并确保平板已连接 Wi-Fi。若电脑尚未获得 ADB 授权，先在平板确认 RSA 授权提示。

注意：脚本只能在电脑端 ADB 已识别并授权设备后工作。它不会绕过 Android 的 ADB 密钥认证，也不会在 USB 拔出时关闭无线 ADB。无线 ADB 是否可用以脚本的连接验证及平板端 5555 监听检测为准。
