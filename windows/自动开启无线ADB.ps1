# 无线 ADB 电脑端守护程序（Windows PowerShell 5.1）
# USB 在线时自动执行 adb tcpip 5555；USB 拔出后继续守护已发现的 IP:5555。
# 只检测/重连，不执行 adb usb、adb disconnect、stop adbd 等关闭操作。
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

function Get-WifiIp([string]$Serial) {
    $route = (& $script:adb -s $Serial shell ip route get 8.8.8.8 2>$null | Out-String)
    if ($route -match '\bsrc\s+(\d{1,3}(?:\.\d{1,3}){3})') {
        return $Matches[1]
    }
    $fallback = (& $script:adb -s $Serial shell getprop dhcp.wlan0.ipaddress 2>$null | Out-String).Trim()
    if ($fallback -match '^\d{1,3}(?:\.\d{1,3}){3}$' -and $fallback -ne '0.0.0.0') {
        return $fallback
    }
    return $null
}

$script:adb = Find-Adb
$script:dataDir = Join-Path $env:LOCALAPPDATA "WirelessAdbAssistant"
$script:endpointFile = Join-Path $script:dataDir "endpoints.txt"
$script:logFile = Join-Path $script:dataDir "守护日志.txt"
if (-not (Test-Path $script:dataDir)) {
    New-Item -ItemType Directory -Path $script:dataDir -Force | Out-Null
}
try { Start-Transcript -Path $script:logFile -Append | Out-Null } catch {}
if (-not $script:adb) {
    Write-Host "未找到 adb.exe。请安装 Android SDK Platform-Tools，并将 platform-tools 加入 PATH。" -ForegroundColor Red
    Read-Host "按回车退出"
    exit 1
}

Write-Host ""
Write-Host "无线 ADB 电脑端守护程序" -ForegroundColor Cyan
Write-Host "1. USB 连接时自动执行 adb tcpip 5555。"
Write-Host "2. USB 拔出后，程序继续运行并每 5 秒检查无线 ADB。"
Write-Host "3. 无线连接断开时自动 adb connect；绝不主动关闭设备端 5555。"
Write-Host "4. 如果设备重启或 adbd 停止，需重新 USB 执行 tcpip 5555。"
Write-Host "按 Ctrl+C 才会退出。ADB：$script:adb"
Write-Host ""

$handledUsb = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
$wirelessEndpoints = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
# 从本地配置恢复上次登记的无线地址，电脑重新登录后也能继续尝试连接。
if (Test-Path $script:endpointFile) {
    foreach ($saved in Get-Content $script:endpointFile -ErrorAction SilentlyContinue) {
        $saved = $saved.Trim()
        if ($saved -match '^\d{1,3}(?:\.\d{1,3}){3}:5555$nextWirelessCheck = Get-Date

while ($true) {
    # 发现 USB ADB 设备：重新启用 TCP 5555，并记住无线地址。
    $raw = & $script:adb devices 2>&1
    $presentUsb = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
    foreach ($line in $raw) {
        if ($line -match '^\s*(\S+)\s+device(?:\s|$)') {
            $serial = $Matches[1]
            if ($serial -notmatch ':' -and $serial -notmatch '^emulator-') {
                [void]$presentUsb.Add($serial)
            }
        }
    }

    foreach ($old in @($handledUsb)) {
        if (-not $presentUsb.Contains($old)) {
            [void]$handledUsb.Remove($old)
            Write-Host "[$(Get-Date -Format 'HH:mm:ss')] USB 已拔出：$old；无线守护继续运行。" -ForegroundColor Cyan
        }
    }

    foreach ($serial in $presentUsb) {
        if ($handledUsb.Contains($serial)) { continue }
        [void]$handledUsb.Add($serial)
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 检测到 USB ADB：$serial" -ForegroundColor Yellow

        $ip = Get-WifiIp $serial
        Write-Host "正在执行 adb tcpip 5555……"
        $result = & $script:adb -s $serial tcpip 5555 2>&1
        $exitCode = $LASTEXITCODE
        $result | ForEach-Object { Write-Host $_ }

        if ($exitCode -eq 0) {
            Write-Host "已向设备发送 tcpip 5555。" -ForegroundColor Green
            if ($ip) {
                $endpoint = "$($ip):5555"
                [void]$wirelessEndpoints.Add($endpoint)
                @($wirelessEndpoints) | Set-Content -Path $script:endpointFile -Encoding ASCII
                Write-Host "已登记并保存无线地址：$endpoint"
            } else {
                Write-Host "暂时无法读取 Wi-Fi IP。请保持脚本运行；重新插入 USB 后会再次读取。" -ForegroundColor Yellow
            }
        } else {
            Write-Host "tcpip 5555 执行失败。请检查 USB 调试和 RSA 授权。" -ForegroundColor Red
        }
        Write-Host ""
    }

    # 无论 USB 是否仍连接，都持续检查已经登记的无线地址。
    if ((Get-Date) -ge $nextWirelessCheck) {
        foreach ($endpoint in $wirelessEndpoints) {
            $state = (& $script:adb -s $endpoint get-state 2>&1 | Out-String).Trim()
            if ($state -eq "device") {
                Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 无线 ADB 正常：$endpoint" -ForegroundColor Green
                continue
            }

            Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 无线连接未就绪，尝试重连：$endpoint" -ForegroundColor Yellow
            $connectResult = & $script:adb connect $endpoint 2>&1
            $connectResult | ForEach-Object { Write-Host $_ }
            $verify = (& $script:adb -s $endpoint get-state 2>&1 | Out-String).Trim()
            if ($verify -eq "device") {
                Write-Host "无线 ADB 已恢复：$endpoint" -ForegroundColor Green
            } else {
                Write-Host "仍无法连接 $endpoint。若平板 adbd 已停止，电脑无法仅靠网络重新启动它；请重新 USB 执行 adb tcpip 5555。" -ForegroundColor Yellow
            }
        }
        $nextWirelessCheck = (Get-Date).AddSeconds(5)
    }

    Start-Sleep -Seconds 2
}
) {
            [void]$wirelessEndpoints.Add($saved)
            Write-Host "已恢复上次保存的无线地址：$saved"
        }
    }
}
$nextWirelessCheck = Get-Date

while ($true) {
    # 发现 USB ADB 设备：重新启用 TCP 5555，并记住无线地址。
    $raw = & $script:adb devices 2>&1
    $presentUsb = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
    foreach ($line in $raw) {
        if ($line -match '^\s*(\S+)\s+device(?:\s|$)') {
            $serial = $Matches[1]
            if ($serial -notmatch ':' -and $serial -notmatch '^emulator-') {
                [void]$presentUsb.Add($serial)
            }
        }
    }

    foreach ($old in @($handledUsb)) {
        if (-not $presentUsb.Contains($old)) {
            [void]$handledUsb.Remove($old)
            Write-Host "[$(Get-Date -Format 'HH:mm:ss')] USB 已拔出：$old；无线守护继续运行。" -ForegroundColor Cyan
        }
    }

    foreach ($serial in $presentUsb) {
        if ($handledUsb.Contains($serial)) { continue }
        [void]$handledUsb.Add($serial)
        Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 检测到 USB ADB：$serial" -ForegroundColor Yellow

        $ip = Get-WifiIp $serial
        Write-Host "正在执行 adb tcpip 5555……"
        $result = & $script:adb -s $serial tcpip 5555 2>&1
        $exitCode = $LASTEXITCODE
        $result | ForEach-Object { Write-Host $_ }

        if ($exitCode -eq 0) {
            Write-Host "已向设备发送 tcpip 5555。" -ForegroundColor Green
            if ($ip) {
                $endpoint = "$($ip):5555"
                [void]$wirelessEndpoints.Add($endpoint)
                Write-Host "已登记无线地址：$endpoint"
            } else {
                Write-Host "暂时无法读取 Wi-Fi IP。请保持脚本运行；重新插入 USB 后会再次读取。" -ForegroundColor Yellow
            }
        } else {
            Write-Host "tcpip 5555 执行失败。请检查 USB 调试和 RSA 授权。" -ForegroundColor Red
        }
        Write-Host ""
    }

    # 无论 USB 是否仍连接，都持续检查已经登记的无线地址。
    if ((Get-Date) -ge $nextWirelessCheck) {
        foreach ($endpoint in $wirelessEndpoints) {
            $state = (& $script:adb -s $endpoint get-state 2>&1 | Out-String).Trim()
            if ($state -eq "device") {
                Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 无线 ADB 正常：$endpoint" -ForegroundColor Green
                continue
            }

            Write-Host "[$(Get-Date -Format 'HH:mm:ss')] 无线连接未就绪，尝试重连：$endpoint" -ForegroundColor Yellow
            $connectResult = & $script:adb connect $endpoint 2>&1
            $connectResult | ForEach-Object { Write-Host $_ }
            $verify = (& $script:adb -s $endpoint get-state 2>&1 | Out-String).Trim()
            if ($verify -eq "device") {
                Write-Host "无线 ADB 已恢复：$endpoint" -ForegroundColor Green
            } else {
                Write-Host "仍无法连接 $endpoint。若平板 adbd 已停止，电脑无法仅靠网络重新启动它；请重新 USB 执行 adb tcpip 5555。" -ForegroundColor Yellow
            }
        }
        $nextWirelessCheck = (Get-Date).AddSeconds(5)
    }

    Start-Sleep -Seconds 2
}

