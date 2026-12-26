# 删除当前 Windows 用户的登录自动启动任务
$taskName = "Wireless ADB Assistant"
try {
    Stop-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
    Unregister-ScheduledTask -TaskName $taskName -Confirm:$false -ErrorAction SilentlyContinue
    Write-Host "已取消登录自动启动任务。不会向平板发送关闭无线 ADB 的命令。" -ForegroundColor Green
} catch {
    Write-Host "取消失败：$($_.Exception.Message)" -ForegroundColor Red
    exit 1
}
