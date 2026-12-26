# Remove the current user's Windows logon watchdog task.
$taskName = "Wireless ADB Assistant"
try {
    Stop-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
    Unregister-ScheduledTask -TaskName $taskName -Confirm:$false -ErrorAction SilentlyContinue
    Write-Host "The logon auto-start task was removed. Device wireless ADB was not disabled." -ForegroundColor Green
} catch {
    $message = $_.Exception.Message
    Write-Host ("Unable to remove task: " + $message) -ForegroundColor Red
    exit 1
}
