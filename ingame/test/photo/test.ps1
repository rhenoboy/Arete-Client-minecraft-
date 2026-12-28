# Puts a photo on the clipboard and in the recycle bin with the program beside the game, and looks if Windows really has it
param([string] $Classes, [string] $Picture)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing, System.Windows.Forms

# Letters that are not in the old alphabet of Windows
$folder = Join-Path $env:RUNNER_TEMP ("photo " + [char]0x00E9 + [char]0x0416 + [char]0x6771)
New-Item -ItemType Directory -Force $folder | Out-Null
$photo = Join-Path $folder '2026-12-28_18.00.00.png'
$source = [System.Drawing.Bitmap]::new((Resolve-Path $Picture).Path)
$source.Save($photo, [System.Drawing.Imaging.ImageFormat]::Png)

function Order([string] $what) {
    $start = [System.Diagnostics.ProcessStartInfo]::new('java')
    foreach ($word in '-Xmx512m', '-XX:+UseSerialGC', '-XX:TieredStopAtLevel=1', '-Djava.awt.headless=false', '-cp', $Classes, 'io.github.rhenoboy.arete.photo.Main') { $start.ArgumentList.Add($word) }
    $start.RedirectStandardInput = $true
    $start.RedirectStandardOutput = $true
    $watch = [System.Diagnostics.Stopwatch]::StartNew()
    $program = [System.Diagnostics.Process]::Start($start)
    $line = [System.Text.Encoding]::UTF8.GetBytes("$what`t$photo`n")
    $program.StandardInput.BaseStream.Write($line, 0, $line.Length)
    $program.StandardInput.Close()
    $answer = $program.StandardOutput.ReadLine()
    if (-not $program.WaitForExit(20000)) { throw "$what does not stop" }
    Write-Host "$what`: $answer after $($watch.ElapsedMilliseconds) ms"
    if ($answer -ne 'done') { throw "$what failed" }
}

[System.Windows.Forms.Clipboard]::Clear()
Order 'copy'
# The program has stopped by now, so this is Windows' own copy
$copied = [System.Windows.Forms.Clipboard]::GetImage()
if ($null -eq $copied) { throw 'There is no picture on the clipboard' }
if ($copied.Width -ne $source.Width -or $copied.Height -ne $source.Height) { throw "Wrong size: $($copied.Width) x $($copied.Height)" }
$checked = 0
for ($x = 0; $x -lt $source.Width; $x += 97) {
    for ($y = 0; $y -lt $source.Height; $y += 89) {
        $a = $source.GetPixel($x, $y); $b = $copied.GetPixel($x, $y)
        if ($a.R -ne $b.R -or $a.G -ne $b.G -or $a.B -ne $b.B) { throw "Another color at $x, $y`: $a and $b" }
        $checked++
    }
}
Write-Host "The clipboard has the same picture, $checked pixels checked. Formats: $([System.Windows.Forms.Clipboard]::GetDataObject().GetFormats() -join ', ')"

Order 'trash'
if (Test-Path $photo) { throw 'The photo is still there' }
$bin = (New-Object -ComObject Shell.Application).NameSpace(10).Items() | Where-Object { $_.Name -like '2026-12-28_18.00.00*' }
if ($null -eq $bin) { throw 'The photo is not in the recycle bin' }
Write-Host 'The photo is in the recycle bin'
