param(
    [int[]]$Ports = @(8081, 9000),
    [string]$Serial = $env:ANDROID_SERIAL,
    [switch]$Watch
)

$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$target = if ($Serial) { @('-s', $Serial) } else { @() }

function Set-Reverse {
    $existing = (& $adb @target reverse --list 2>$null) -join "`n"
    foreach ($port in $Ports) {
        if ($existing -notmatch "tcp:$port tcp:$port") {
            & $adb @target reverse "tcp:$port" "tcp:$port" | Out-Null
            if ($LASTEXITCODE -eq 0) {
                Write-Host "$(Get-Date -Format HH:mm:ss) reverse tcp:$port restored"
            }
        }
    }
}

if (-not $Watch) {
    Set-Reverse
    & $adb @target reverse --list
    return
}

while ($true) {
    & $adb @target wait-for-device
    Set-Reverse
    Start-Sleep -Seconds 2
}
