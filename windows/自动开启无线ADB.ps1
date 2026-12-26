# 无线 ADB 自动开启监视器（Windows）
# USB ADB 设备首次出现时执行 adb tcpip 5555。
# USB 拔出时不执行 adb usb / stop adbd，5555 保持开启。
$ErrorActionPreference = "Continue"
function Find-Adb {
    $cmd = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $candidates = @("$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe", "$env:ANDROID_HOME\platform-tools\adb.exe", "$env:ANDROID_SDK_ROOT\platform-tools\adb.exe")
    foreach ($p in $candidates) { if ($p -and (Test-Path $p)) { return $p } }
    return $null
}
$adb = Find-Adb
if (-not $adb) {
    Write-Host "未找到 adb.exe。请安装 Android SDK Platform-Tools，并将 platform-tools 加入 PATH。" -ForegroundColor Red
    Read-Host "按回车退出"
    exit 1
}
Write-Host "无线 ADB 自动开启监视器" -ForegroundColor Cyan
Write-Host "检测到 USB ADB 设备时自动切换到 TCP 5555；USB 拔出后不会关闭 5555。"
Write-Host "按 Ctrl+C 退出。ADB 工具：$adb"
$handled = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
while ($true) {
    $raw = & $adb devices 2>&1
    $present = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
    foreach ($line in $raw) {
        if ($line -match '^\s*(\S+)\s+device(?:\s|$)') {
            $serial = $Matches[1]
            if ($serial -notmatch ':' -and $serial -notmatch '^emulator-') { [void]$present.Add($serial) }
        }
    }
    foreach ($old in @($handled)) {
        if (-not $present.Contains($old)) { [void]$handled.Remove($old) }
    }
    foreach ($serial in $present) {
        if ($handled.Contains($serial)) { continue }
        [void]$handled.Add($serial)
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 检测到 USB ADB 设备：$serial" -ForegroundColor Yellow
        $route = (& $adb -s $serial shell ip route get 8.8.8.8 2>$null | Out-String)
        $ip = $null
        if ($route -match '\bsrc\s+(\d{1,3}(?:\.\d{1,3}){3})') { $ip = $Matches[1] }
        if (-not $ip) {
            $fallback = (& $adb -s $serial shell getprop dhcp.wlan0.ipaddress 2>$null | Out-String).Trim()
            if ($fallback -match '^\d{1,3}(?:\.\d{1,3}){3}$' -and $fallback -ne '0.0.0.0') { $ip = $fallback }
        }
        Write-Host "正在请求设备开启 TCP ADB 5555……"
        $result = & $adb -s $serial tcpip 5555 2>&1
        $exit = $LASTEXITCODE
        $result | ForEach-Object { Write-Host $_ }
        if ($exit -eq 0) {
            Write-Host "已向设备发送 tcpip 5555 命令。" -ForegroundColor Green
            Start-Sleep -Seconds 3
            if ($ip) {
                $endpoint = "$($ip):5555"
                Write-Host "尝试连接 $endpoint 并验证……"
                $connectResult = & $adb connect $endpoint 2>&1
                $connectResult | ForEach-Object { Write-Host $_ }
                $state = (& $adb -s $endpoint get-state 2>&1 | Out-String).Trim()
                if ($state -eq "device") {
                    Write-Host "验证成功：无线 ADB 已可通过 $endpoint 连接。" -ForegroundColor Green
                } else {
                    Write-Host "命令已发送，但暂未验证到无线连接。请确认 Wi-Fi 已连接，并在助手中检测 5555 监听状态。" -ForegroundColor Yellow
                }
            } else {
                Write-Host "命令已发送；未能自动读取 Wi-Fi IP。请在平板助手中查看连接地址并检测端口。" -ForegroundColor Yellow
            }
        } else {
            Write-Host "启动失败。请确认平板已开启 USB 调试并允许此电脑的 RSA 调试授权。" -ForegroundColor Red
        }
        Write-Host ""
    }
    Start-Sleep -Seconds 2
}
