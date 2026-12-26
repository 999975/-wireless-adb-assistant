# 无线 ADB 助手

Android 7.0+ 的 Shizuku 辅助无线 ADB 管理工具。使用 Shizuku Shell UID（uid=2000），不需要 Root。

## 功能
- 检查 Shizuku Binder 与授权状态
- 设置 `service.adb.tcp.port=5555` 并尝试启动 adbd
- 读取 `init.svc.adbd`
- 检查 `/proc/net/tcp` 与 `/proc/net/tcp6` 中 5555 是否处于 LISTEN
- 显示 Wi-Fi IP 与连接地址
- 尝试关闭无线 ADB，并以真实监听状态复核

## 重要限制
Shell UID 通常不能执行需要 init/root 权限的 `start adbd`、`stop adbd`。属性设置成功不代表 adbd 已启动，也不代表 5555 正在监听。应用只会在检测到真实监听后报告端口已开放。

无线 ADB 会暴露设备调试入口。只在可信网络使用，并保留 Android ADB 密钥认证；本应用不绕过认证。

## 构建
GitHub Actions 自动构建 Debug APK。最低 Android 7.0（API 24），JDK 17，Android Gradle Plugin 8.2.2。
