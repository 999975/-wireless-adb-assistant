# 无线 ADB 助手

Android 7.0+ 的 Shizuku 辅助无线 ADB 管理工具。使用 Shizuku Shell UID（uid=2000），不需要 Root。

## 功能

- 检查 Shizuku Binder 与授权状态
- 每 1 秒检查 USB 调试开关 `adb_enabled`；发现关闭时自动尝试重新开启并复核
- 自动尝试启用 TCP 5555：设置 `service.adb.tcp.port=5555`，并尝试启动 adbd
- 应用打开且 Shizuku 已授权时，自动启动前台无线 ADB 保持服务
- 新增开机广播接收：设备启动完成后自动启动前台保持服务；应用更新后也会重新启动
- 前台服务使用 `START_STICKY`，系统因内存回收终止进程时，Android 可尝试重建服务
- Shizuku Binder 暂时断开时服务保持等待，每秒轮询；Shizuku 恢复且授权仍有效后继续检测
- 前台服务每 1 秒检查 USB 调试状态及 `/proc/net/tcp`、`/proc/net/tcp6`；只有检测到 5555 的 LISTEN 状态才报告无线 ADB 已启动
- 启动命令每 30 秒最多重试一次，避免每秒重复调用启动命令
- 主界面独立显示 Shizuku 授权、USB 调试开关、adbd 服务状态和设备端 TCP 5555 监听状态
- 每次进入应用或从后台返回时重新检测；未授权时明确显示无法读取，不猜测设备端口状态
- 端口监听判断依据为 `/proc/net/tcp` 与 `/proc/net/tcp6` 中本地端口 5555 且状态为 LISTEN（`0A`），不是仅检查端口属性
- 显示 Wi-Fi IP 与连接地址
- 可手动停止自动保持服务

## 重要权限限制

本版本增加的是开机自动恢复和服务重建能力，不是系统级永久锁定。开机广播只负责启动应用的前台服务；如果 Shizuku 自身没有启动，服务会等待，不能代替 Shizuku 启动其后台服务。华为系统的自启动管理、省电策略可能阻止开机广播或后台服务运行。

USB 调试保持功能会在服务运行期间每秒读取 `settings get global adb_enabled`；如果不是 `1`，就尝试执行 `settings put global adb_enabled 1` 并重新读取验证。它不是系统级永久锁定，Shizuku 断开、服务被系统杀死、应用被强制停止或设备重启后，无法保证持续保持。手动强制停止应用后，Android 通常会阻止其广播接收器再次启动，直到用户重新打开应用。

Shizuku Shell UID 通常不能执行需要 init/root 权限的 `start adbd`。本应用会进行一次尽力启动尝试，但 Shell 权限不足时，系统会拒绝启动。设置端口属性成功不代表 adbd 已启动，也不代表 5555 正在监听。

如果状态显示 `adbd=stopped` 或 5555 未监听，请使用传统可靠方式：

1. 平板开启开发者选项中的 USB 调试，并用 USB 数据线连接电脑。
2. 在电脑端确认设备已授权：`adb devices`。
3. 在电脑 ADB 终端执行：`adb tcpip 5555`。
4. 回到应用检测，确认 5555 显示监听中；然后可通过同一可信 Wi-Fi 下的 `平板IP:5555` 连接。

电脑端 `adb tcpip 5555` 才能在当前设备权限条件下启动无线 ADB。USB 拔出后，本应用和 Windows 脚本都不会主动执行关闭无线 ADB 的命令。

无线 ADB 会暴露设备调试入口。只在可信网络使用，并保留 Android ADB 密钥认证；本应用不绕过认证，也不承诺突破华为系统权限或在设备重启后自动开启。

## Windows USB 自动开启无线 ADB

仓库的 `windows` 文件夹提供电脑端监视脚本：

1. Windows 安装 Android SDK Platform-Tools，并确保 `adb.exe` 可用。
2. 平板开启开发者选项中的 USB 调试，用 USB 数据线连接电脑。
3. 首次连接时，在平板上允许此电脑的 RSA 调试授权。
4. 双击 `windows/启动自动开启无线ADB.bat`。
5. 脚本检测到 USB ADB 设备后自动执行 `adb tcpip 5555`，尝试读取 Wi-Fi IP，并连接验证。
6. 拔掉 USB 后，脚本不会执行 `adb usb`、`stop adbd` 或其他关闭命令；无线 ADB 保持开启。

脚本需要保持运行，才能监测之后新插入的 USB ADB 设备。首次运行时请保持平板与电脑连接，并确保平板已连接 Wi-Fi。若电脑尚未获得 ADB 授权，先在平板确认 RSA 授权提示。

### USB 拔出后的电脑端无线 ADB 守护

Windows 脚本会在 USB 连接时执行 `adb tcpip 5555` 并记住平板的 Wi-Fi 地址。USB 拔出后，PowerShell 窗口不会退出；只要脚本仍在运行，电脑就会每 5 秒检查已登记的 `平板IP:5555`，连接断开时自动执行 `adb connect` 并验证状态。脚本不会执行 `adb usb`、`adb disconnect` 或停止设备端 adbd 的命令。

手动运行时请不要关闭 PowerShell 窗口；按 Ctrl+C 才会停止守护。使用登录自动守护安装器后，任务会在当前用户登录时启动，并配置程序异常退出后的自动重启（最多 10 次，每次间隔 1 分钟）。如果平板重启、Wi-Fi 地址变化或系统停止 adbd，旧地址可能无法连接；当 5555 已不再监听时，电脑不能通过已关闭的无线端口自行启动 adbd，需要重新 USB 连接并执行 `adb tcpip 5555`。脚本的“重连”是维持连接，不是绕过 Android 系统权限重新启动 adbd。

### Windows 登录自动守护（新增）

在 `windows` 文件夹中双击 `安装开机自动守护.bat`，即可为当前 Windows 用户创建登录任务。任务会在用户登录后隐藏启动 PowerShell 守护程序；不需要管理员权限。再次登录 Windows 时，会自动恢复检测。

- 已登记的 `IP:5555` 会保存到 `%LOCALAPPDATA%\WirelessAdbAssistant\endpoints.txt`，电脑重新登录后会继续尝试连接。
- 守护输出会追加保存到 `%LOCALAPPDATA%\WirelessAdbAssistant\守护日志.txt`。
- 如需取消登录自动启动，双击 `取消开机自动守护.bat`。
- 任务只在当前用户登录后运行；Windows 登录前不会运行。若电脑关机或睡眠，守护也会暂停。
- 保存的 IP 如果因路由器 DHCP 变化而改变，需要重新插 USB 让脚本读取新地址并执行 `adb tcpip 5555`。
- 自动登录任务只恢复电脑端监测和重连；不能在平板 adbd 已停止时远程启动它。
- 仓库的 Windows CI 会使用 Windows PowerShell 5.1 检查脚本语法，并检查守护脚本未包含关闭无线 ADB 的命令。

## 构建

GitHub Actions 自动构建 Debug APK。最低 Android 7.0（API 24），JDK 17，Android Gradle Plugin 8.2.2。
