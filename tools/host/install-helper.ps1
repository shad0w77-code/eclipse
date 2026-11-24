<#
.SYNOPSIS
  Instala o Eclipse Helper: inicia junto com o Windows (no seu login, escondido) e libera a
  porta UDP no firewall. Pede administrador uma vez (por causa do firewall).

.EXAMPLE
  .\tools\host\install-helper.ps1
  .\tools\host\install-helper.ps1 -Remover
#>
param([int]$Port = 48100, [switch]$Remover)

$isAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $isAdmin) {
    $argList = "-NoProfile -ExecutionPolicy Bypass -File `"$PSCommandPath`" -Port $Port"
    if ($Remover) { $argList += ' -Remover' }
    Start-Process powershell.exe -Verb RunAs -ArgumentList $argList -Wait
    return
}

$taskName = 'Eclipse Helper'
$ruleName = 'Eclipse Helper (UDP)'
$helper = Join-Path $PSScriptRoot 'eclipse-helper.ps1'

# Stop a running copy (including legacy PC Cloud Helper) before (re)installing or removing
Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" |
    Where-Object { $_.CommandLine -like '*eclipse-helper.ps1*' -or $_.CommandLine -like '*pccloud-helper.ps1*' } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
Unregister-ScheduledTask -TaskName $taskName -Confirm:$false -ErrorAction SilentlyContinue
Unregister-ScheduledTask -TaskName 'PC Cloud Helper' -Confirm:$false -ErrorAction SilentlyContinue
Remove-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue
Remove-NetFirewallRule -DisplayName 'PC Cloud Helper (UDP)' -ErrorAction SilentlyContinue

if ($Remover) {
    Write-Host 'Eclipse Helper removido.' -ForegroundColor Green
    return
}

# Firewall: only this UDP port, on every network profile (the PC's LAN is marked Public)
New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Protocol UDP -LocalPort $Port `
    -Action Allow -Profile Any | Out-Null

# Start at logon of the current user, hidden, restarting if it ever stops
$user = (Get-CimInstance Win32_ComputerSystem).UserName
$action = New-ScheduledTaskAction -Execute 'powershell.exe' `
    -Argument "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$helper`" -Port $Port"
$trigger = New-ScheduledTaskTrigger -AtLogOn -User $user
$settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
    -ExecutionTimeLimit ([TimeSpan]::Zero) -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1)
$principal = New-ScheduledTaskPrincipal -UserId $user -LogonType Interactive -RunLevel Limited
Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger -Settings $settings `
    -Principal $principal | Out-Null
Start-ScheduledTask -TaskName $taskName

Write-Host "Eclipse Helper instalado e rodando (UDP $Port)." -ForegroundColor Green
