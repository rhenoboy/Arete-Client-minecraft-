# Installs the launcher the way a player does, opens it and removes it again
$ErrorActionPreference = 'Stop'

$setup = Get-ChildItem target/release/*-setup.exe | Select-Object -First 1
Start-Process $setup.FullName -ArgumentList '/S' -Wait

$folder = Join-Path $env:LOCALAPPDATA 'Arete Client'
$exe = Join-Path $folder 'arete-client.exe'
$app = Start-Process $exe -PassThru

$deadline = (Get-Date).AddSeconds(30)
while (-not $app.HasExited -and $app.MainWindowHandle -eq 0 -and (Get-Date) -lt $deadline) {
    Start-Sleep -Milliseconds 250
    $app.Refresh()
}
if ($app.HasExited) { throw "The launcher closed by itself with code $($app.ExitCode)" }
if ($app.MainWindowHandle -eq 0) { throw 'The launcher did not open a window' }

Start-Sleep -Seconds 10
if ($app.HasExited) { throw "The launcher closed by itself with code $($app.ExitCode)" }
Write-Host "'$($app.MainWindowTitle)' opens and keeps running"
Stop-Process -InputObject $app -Force
$app.WaitForExit()

# The uninstaller goes on in a copy of itself, so its own exit says nothing
Start-Process (Join-Path $folder 'uninstall.exe') -ArgumentList '/S' -Wait
$deadline = (Get-Date).AddSeconds(30)
while ((Test-Path $exe) -and (Get-Date) -lt $deadline) { Start-Sleep -Milliseconds 250 }
if (Test-Path $exe) { throw 'The uninstaller left the launcher behind' }
