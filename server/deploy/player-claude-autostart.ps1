# Installs the Windows scheduled task that runs player-claude-watchdog.mjs at logon and hourly,
# which is what starts the Player Claude daemon and restarts it if it dies.
# Usage: pwsh server/deploy/player-claude-autostart.ps1 install|uninstall|status [-Repo <checkout>]
param(
    [Parameter(Mandatory = $true, Position = 0)]
    [ValidateSet('install', 'uninstall', 'status')]
    [string]$Command,
    [string]$Repo = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
)
$ErrorActionPreference = 'Stop'
$name = 'ClaudeSMP Player Claude watchdog'

if ($Command -eq 'install') {
    $node = (Get-Command node).Source
    $script = Join-Path $Repo 'server\deploy\player-claude-watchdog.mjs'
    # conhost --headless: without it a console window flashes up on every run.
    $action = New-ScheduledTaskAction -Execute 'conhost.exe' -Argument "--headless `"$node`" `"$script`"" -WorkingDirectory $Repo
    $user = "$env:USERDOMAIN\$env:USERNAME"
    $every = New-ScheduledTaskTrigger -Once -At (Get-Date) -RepetitionInterval (New-TimeSpan -Hours 1)
    $logon = New-ScheduledTaskTrigger -AtLogOn -User $user
    # Server Supervisor starts at logon too; give it time so the daemon lands in its dashboard.
    $logon.Delay = 'PT2M'
    $settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable -MultipleInstances IgnoreNew -ExecutionTimeLimit (New-TimeSpan -Minutes 5)
    # Interactive, as the logged-on user: a notification needs the desktop session.
    $principal = New-ScheduledTaskPrincipal -UserId $user -LogonType Interactive -RunLevel Limited
    $null = Register-ScheduledTask -TaskName $name -Action $action -Trigger @($logon, $every) -Settings $settings -Principal $principal -Force
    Write-Output "installed '$name' for $Repo"
}
elseif ($Command -eq 'uninstall') {
    Unregister-ScheduledTask -TaskName $name -Confirm:$false
    Write-Output "removed '$name' (a running daemon keeps running; stop it in Server Supervisor)"
}
else {
    $task = Get-ScheduledTask -TaskName $name -ErrorAction SilentlyContinue
    if (-not $task) { Write-Output "'$name' is not installed"; exit 1 }
    $info = $task | Get-ScheduledTaskInfo
    Write-Output "'$name': $($task.State), last run $($info.LastRunTime) (result $($info.LastTaskResult)), next $($info.NextRunTime)"
    Write-Output "runs: $($task.Actions[0].Execute) $($task.Actions[0].Arguments)"
}
