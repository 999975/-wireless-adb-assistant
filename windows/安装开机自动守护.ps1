# 为当前 Windows 用户安装登录自动启动任务（无需管理员权限）
$ErrorActionPreference = "Stop"
$scriptPath = Join-Path $PSScriptRoot "自动开启无线ADB.ps1"
if (-not (Test-Path $scriptPath)) {
    Write-Host "找不到守护脚本：$scriptPath" -ForegroundColor Red
    exit 1
}
try {
    $taskName = "Wireless ADB Assistant"
    $user = "$env:USERDOMAIN\$env:USERNAME"
    $arguments = '-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File "' + $scriptPath + '"'
    $action = New-ScheduledTaskAction -Execute "powershell.exe" -Argument $arguments
    $trigger = New-ScheduledTaskTrigger -AtLogOn -User $user
    $principal = New-ScheduledTaskPrincipal -UserId $user -LogonType Interactive -RunLevel Limited
    $settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit ([TimeSpan]::Zero) -MultipleInstances IgnoreNew -RestartCount 10 -RestartInterval (New-TimeSpan -Minutes 1)
    Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger -Principal $principal -Settings $settings -Description "USB 在线时启用 TCP 5555，拔线后持续守护无线 ADB" -Force | Out-Null
    Start-ScheduledTask -TaskName $taskName
    Write-Host "安装成功：登录 Windows 后会自动启动无线 ADB 守护。" -ForegroundColor Green
    Write-Host "当前用户任务已立即启动。日志：$env:LOCALAPPDATA\WirelessAdbAssistant\守护日志.txt"
} catch {
    Write-Host "安装失败：$($_.Exception.Message)" -ForegroundColor Red
    Write-Host "请确认 Windows 支持任务计划程序，并允许当前用户创建登录任务。"
    exit 1
}
