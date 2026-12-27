# Measures the FPS of an instance on this computer, with what the player has now and with other settings next to it.
# Nothing of the player's is changed: options.txt is put back, the test world goes away again.
#   powershell -ExecutionPolicy Bypass -File measure.ps1 -Mod arete-fps.jar -Starts starts.json
param(
    [Parameter(Mandatory)][string]$Mod,
    [Parameter(Mandatory)][string]$Starts,
    [string]$Folder = '26.3 Fabric',
    [string]$Exe = "$env:LOCALAPPDATA\Arete Client\arete-client.exe",
    [string]$Data = "$env:APPDATA\Arete\AreteClient",
    [string]$Out = (Split-Path -Parent (Resolve-Path $Starts)),
    [int]$MaxSeconds = 600
)
$ErrorActionPreference = 'Stop'
$utf8 = New-Object System.Text.UTF8Encoding($false)
$Mod = (Resolve-Path $Mod).Path
if ("$Mod$Out" -match '\s') { throw 'Put the files in a folder without spaces in its name.' }

function Get-Game { Get-Process -Name javaw, java -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowTitle -like '*Minecraft*' } }
if (Get-Game) { throw 'Minecraft is open. Nothing was started.' }

$game = Join-Path $Data '.minecraft'
$options = Join-Path $game 'options.txt'
$world = Join-Path $game 'saves\arete-bench'
$before = if (Test-Path $options) { [IO.File]::ReadAllBytes($options) }
$wasOpen = [bool](Get-Process -Name arete-client -ErrorAction SilentlyContinue)
if (Test-Path $world) { throw "$world is already there. Look at it first." }

# Every mod except Fabric's own, to see what the game does without them
function Get-ModIds {
    $list = Get-Content -Raw -Encoding UTF8 (Join-Path $Data "clusters\$Folder\arete\mods.json") | ConvertFrom-Json
    $ids = foreach ($mod in $list.mods) {
        if ($mod.ids -contains 'fabric-api') { continue }
        foreach ($id in $mod.ids) {
            if ($id -ne 'mixinextras' -and ($id -notlike 'fabric-*' -or $id -eq 'fabric-language-kotlin')) { $id }
        }
    }
    ($ids | Sort-Object -Unique) -join ','
}

# As large as somebody plays, and in front
Add-Type -Namespace Arete -Name Window -MemberDefinition @'
[DllImport("user32.dll")] public static extern bool ShowWindowAsync(IntPtr window, int how);
[DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr window);
'@

function Stop-Arete {
    Get-Process -Name arete-client -ErrorAction SilentlyContinue | Stop-Process -Force
    Start-Sleep -Milliseconds 800
}

try {
    foreach ($start in (Get-Content -Raw -Encoding UTF8 $Starts | ConvertFrom-Json)) {
        $result = Join-Path $Out "$($start.name).result.json"
        $planFile = Join-Path $Out "$($start.name).plan.json"
        if (Test-Path $result) { Remove-Item $result }
        $start.plan | Add-Member -NotePropertyName out -NotePropertyValue $result -Force
        [IO.File]::WriteAllText($planFile, ($start.plan | ConvertTo-Json -Depth 8), $utf8)

        $java = "$($start.java)"
        if ($start.withoutMods) { $java = "$java -Dfabric.debug.disableModIds=$(Get-ModIds)".Trim() }
        Stop-Arete
        $env:JAVA_TOOL_OPTIONS = "-Dfabric.addMods=$Mod -Darete.bench=$planFile"
        $env:ARETE_JVM_ARGS = $java
        $begin = Get-Date
        Write-Output "$($begin.ToString('HH:mm:ss')) start $($start.name)"
        Start-Process -FilePath $Exe -ArgumentList "--launch `"$Folder`""

        $state = 'too slow'
        $process = $null
        while (((Get-Date) - $begin).TotalSeconds -lt $MaxSeconds) {
            Start-Sleep -Seconds 2
            if ($process) {
                if ($process.HasExited) { $state = 'closed'; break }
            }
            elseif ($process = Get-Game | Select-Object -First 1) {
                [void][Arete.Window]::ShowWindowAsync($process.MainWindowHandle, 3)
                [void][Arete.Window]::SetForegroundWindow($process.MainWindowHandle)
            }
            elseif (((Get-Date) - $begin).TotalSeconds -gt 240) { $state = 'no game window'; break }
        }
        if ($process -and -not $process.HasExited) { Stop-Process -InputObject $process -Force }
        # Arete puts things away after a game
        Start-Sleep -Seconds 6
        $done = (Test-Path $result) -and ((Get-Content -Raw $result) -match '"done"')
        Write-Output "$((Get-Date).ToString('HH:mm:ss')) $($start.name): $state, finished: $done"
        if (Test-Path $result) {
            foreach ($row in (Get-Content -Raw -Encoding UTF8 $result | ConvertFrom-Json).rows) {
                Write-Output ("{0,-12} {1,-9} fps {2,7} low {3,7} p99 {4,7} ms max {5,7} ms" -f $row.run, $row.scene, $row.fps, $row.low1, $row.p99ms, $row.maxms)
            }
        }
    }
}
finally {
    Remove-Item Env:JAVA_TOOL_OPTIONS, Env:ARETE_JVM_ARGS -ErrorAction SilentlyContinue
    Stop-Arete
    if ($before) { [IO.File]::WriteAllBytes($options, $before) }
    if (Test-Path $world) { Remove-Item -Recurse -Force $world }
    if ($wasOpen) { Start-Process -FilePath $Exe }
}
