# 无线 ADB 电脑端守护程序（兼容 Windows PowerShell 5.1）
# USB 在线时执行 adb tcpip 5555；USB 拔出后持续监测并重连。
# 本脚本绝不执行 adb usb、adb disconnect 或 stop adbd。
$ErrorActionPreference = "Continue"

function Find-Adb {
    $cmd = Get-Command adb.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $candidates = @(
        "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe",
        "$env:ANDROID_HOME\platform-tools\adb.exe",
        "$env:ANDROID_SDK_ROOT\platform-tools\adb.exe"
    )
    foreach ($p in $candidates) {
        if ($p -and (Test-Path $p)) { return $p }
    }
    return $null
}

function Save-Endpoint([string]$Endpoint) {
    if ($Endpoint -notmatch "^\d{1,3}(?:\.\d{1,3}){3}:5555$") { return }
    if (-not $script:wirelessEndpoints.Contains($Endpoint) -or $script:wirelessEndpoints.Count -ne 1) {
        # 本助手当前按单台平板设计：新地址替换旧地址，避免 DHCP 变更后永久重试过期 IP。
        $script:wirelessEndpoints.Clear()
        [void]$script:wirelessEndpoints.Add($Endpoint)
        @($Endpoint) | Set-Content -Path $script:endpointFile -Encoding ASCII
        Write-Host "已更新无线地址：$Endpoint" -ForegroundColor Cyan
    }
}

function Get-WifiIp([string]$Serial) {
    $route = (& $script:adb -s $Serial shell ip route get 8.8.8.8 2>$null | Out-String)
    if ($route -match "\bsrc\s+(\d{1,3}(?:\.\d{1,3}){3})") {
        return $Matches[1]
    }
    $iface = (& $script:adb -s $Serial shell ip -f inet addr show wlan0 2>$null | Out-String)
    if ($iface -match "inet\s+(\d{1,3}(?:\.\d{1,3}){3})/") {
        $ifaceIp = $Matches[1]
        if ($ifaceIp -ne "0.0.0.0" -and $ifaceIp -notmatch "^169.254.") {
            return $ifaceIp
        }
    }
    foreach ($name in @("dhcp.wlan0.ipaddress", "dhcp.wifi.ipaddress")) {
        $fallback = (& $script:adb -s $Serial shell getprop $name 2>$null | Out-String).Trim()
        if ($fallback -match "^\d{1,3}(?:\.\d{1,3}){3}$" -and $fallback -ne "0.0.0.0") {
            return $fallback
        }
    }
    return $null
}

$script:adb = Find-Adb
if (-not $script:adb) {
    Write-Host "未找到 adb.exe。请安装 Android SDK Platform-Tools，并将 platform-tools 加入 PATH。" -ForegroundColor Red
    Read-Host "按回车退出"
    exit 1
}

$script:dataDir = Join-Path $env:LOCALAPPDATA "WirelessAdbAssistant"
$script:endpointFile = Join-Path $script:dataDir "endpoints.txt"
$script:logFile = Join-Path $script:dataDir "守护日志.txt"
if (-not (Test-Path $script:dataDir)) {
    New-Item -ItemType Directory -Path $script:dataDir -Force | Out-Null
}
try { Start-Transcript -Path $script:logFile -Append | Out-Null } catch {}

Write-Host ""
Write-Host "无线 ADB 电脑端守护程序" -ForegroundColor Cyan
Write-Host "USB 连接时自动执行 adb tcpip 5555。"
Write-Host "USB 拔出后仍持续监测已保存的 IP:5555，每 5 秒检查一次。"
Write-Host "断线时只尝试 adb connect，不会关闭设备端无线 ADB。"
Write-Host "按 Ctrl+C 退出。ADB：$script:adb"
Write-Host ""

$handledUsb = New-Object "System.Collections.Generic.HashSet[string]" ([System.StringComparer]::OrdinalIgnoreCase)
$script:wirelessEndpoints = New-Object "System.Collections.Generic.HashSet[string]" ([System.StringComparer]::OrdinalIgnoreCase)
$usbIpBySerial = @{}
if (Test-Path $script:endpointFile) {
    foreach ($saved in (Get-Content $script:endpointFile -ErrorAction SilentlyContinue)) {
        $saved = $saved.Trim()
        if ($saved -match "^\d{1,3}(?:\.\d{1,3}){3}:5555$") {
            [void]$script:wirelessEndpoints.Add($saved)
            Write-Host "已恢复保存的无线地址：$saved"
        }
    }
}
if ($script:wirelessEndpoints.Count -gt 0) {
    Write-Host "已恢复无线地址：$(@($script:wirelessEndpoints)[0])"
}
$nextWirelessCheck = Get-Date

while ($true) {
    $raw = & $script:adb devices 2>&1
    $presentUsb = New-Object "System.Collections.Generic.HashSet[string]" ([System.StringComparer]::OrdinalIgnoreCase)
    foreach ($line in $raw) {
        if ($line -match "^\s*(\S+)\s+device(?:\s|$)") {
            $serial = $Matches[1]
            if ($serial -notmatch ":" -and $serial -notmatch "^emulator-") {
                [void]$presentUsb.Add($serial)
            }
        }
    }

    foreach ($old in @($handledUsb)) {
        if (-not $presentUsb.Contains($old)) {
            [void]$handledUsb.Remove($old)
            $usbIpBySerial.Remove($old)
            Write-Host "[$(Get-Date -Format "HH:mm:ss")] USB 已拔出：$old；电脑继续守护无线连接。" -ForegroundColor Cyan
        }
    }

    foreach ($serial in $presentUsb) {
        if (-not $handledUsb.Contains($serial)) {
            [void]$handledUsb.Add($serial)
            Write-Host "[$(Get-Date -Format "HH:mm:ss")] USB ADB 已连接：$serial" -ForegroundColor Yellow
            # 必须在切换 TCP 模式前读取 Wi-Fi IP，因为 adbd 重启时 USB 通道可能断开。
            $ipBeforeTcpip = Get-WifiIp $serial
            Write-Host "正在执行 adb tcpip 5555……"
            $result = & $script:adb -s $serial tcpip 5555 2>&1
            $exitCode = $LASTEXITCODE
            $result | ForEach-Object { Write-Host $_ }
            if ($exitCode -eq 0) {
                Write-Host "已向设备发送 tcpip 5555。" -ForegroundColor Green
                if ($ipBeforeTcpip) {
                    $usbIpBySerial[$serial] = $ipBeforeTcpip
                    Save-Endpoint "$($ipBeforeTcpip):5555"
                }
            } else {
                Write-Host "tcpip 5555 执行失败，请检查 USB 调试和 RSA 授权。" -ForegroundColor Red
            }
        }

        # Wi-Fi 尚未就绪时，后续循环继续尝试读取 IP。
        if (-not $usbIpBySerial.ContainsKey($serial)) {
            $ip = Get-WifiIp $serial
            if ($ip) {
                $usbIpBySerial[$serial] = $ip
                Save-Endpoint "$($ip):5555"
            }
        }
    }

    if ((Get-Date) -ge $nextWirelessCheck) {
        foreach ($endpoint in @($script:wirelessEndpoints)) {
            $state = (& $script:adb -s $endpoint get-state 2>&1 | Out-String).Trim()
            if ($state -eq "device") {
                Write-Host "[$(Get-Date -Format "HH:mm:ss")] 状态：无线 ADB 已连接（$endpoint）" -ForegroundColor Green
                continue
            }

            Write-Host "[$(Get-Date -Format "HH:mm:ss")] 状态：无线 ADB 未连接，正在重试（$endpoint）" -ForegroundColor Yellow
            $connectResult = & $script:adb connect $endpoint 2>&1
            $connectResult | ForEach-Object { Write-Host $_ }
            $verify = (& $script:adb -s $endpoint get-state 2>&1 | Out-String).Trim()
            if ($verify -eq "device") {
                Write-Host "无线 ADB 已恢复：$endpoint" -ForegroundColor Green
            } else {
                Write-Host "暂时无法连接 $endpoint。若平板 adbd 已停止或 IP 已变化，需要 USB 重新执行 adb tcpip 5555 并更新地址。" -ForegroundColor Yellow
            }
        }
        $nextWirelessCheck = (Get-Date).AddSeconds(5)
    }

    Start-Sleep -Seconds 2
}
