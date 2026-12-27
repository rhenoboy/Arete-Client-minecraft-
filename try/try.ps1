$ErrorActionPreference = 'Continue'
$sent = @()
$notes = @()
function Note($t) { Write-Host $t; $script:notes += $t }
function Send($path, $name) {
  if (-not (Test-Path $path)) { Note "no $name"; return }
  $b = [Convert]::ToBase64String([IO.File]::ReadAllBytes($path))
  [IO.File]::WriteAllText("$PWD\body.json", (@{ content = $b; encoding = 'base64' } | ConvertTo-Json))
  $sha = gh api -X POST "repos/$env:GITHUB_REPOSITORY/git/blobs" --input body.json --jq .sha
  $script:sent += "$name=$sha"
}
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
Add-Type @"
using System; using System.Runtime.InteropServices;
public class W {
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out R r);
  [DllImport("user32.dll")] public static extern bool MoveWindow(IntPtr h,int x,int y,int w,int hh,bool r);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool SetCursorPos(int x,int y);
  [DllImport("user32.dll")] public static extern void mouse_event(uint f,uint x,uint y,uint d,UIntPtr e);
  public struct R { public int L; public int T; public int Ri; public int B; }
}
"@
[W]::SetProcessDPIAware() | Out-Null
try { Set-DisplayResolution -Width 1920 -Height 1080 -Force -ErrorAction Stop | Out-Null } catch { Note "resolution: $_" }
Start-Sleep 1
$b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
Note "screen $($b.Width)x$($b.Height)"
function Shot($name) {
  $bmp = New-Object System.Drawing.Bitmap $b.Width, $b.Height
  $g = [System.Drawing.Graphics]::FromImage($bmp)
  $g.CopyFromScreen(0, 0, 0, 0, $bmp.Size)
  $bmp.Save("$PWD\$name.png"); $g.Dispose(); $bmp.Dispose()
  Send "$PWD\$name.png" "$name.png"
}

gh run download 52043094192 -R $env:GITHUB_REPOSITORY -n Arete-Client-Windows -D dl
$setup = Get-ChildItem dl -Recurse -Filter *-setup.exe | Select-Object -First 1
Note "setup $($setup.Name) $([math]::Round($setup.Length/1MB,1)) MB"
$t = Get-Date
$p = Start-Process $setup.FullName -ArgumentList '/S' -Wait -PassThru
Note "install exit $($p.ExitCode) in $([int]((Get-Date)-$t).TotalSeconds) s"
$u = Get-ItemProperty HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*, HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*, HKLM:\Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\* -ErrorAction SilentlyContinue | Where-Object DisplayName -like '*Arete*' | Select-Object -First 1
Note "entry name=$($u.DisplayName) version=$($u.DisplayVersion) publisher=$($u.Publisher) place=$($u.InstallLocation)"
$dir = "$($u.InstallLocation)".Trim('"')
$exe = Get-ChildItem $dir -Filter arete-client.exe | Select-Object -First 1
$v = $exe.VersionInfo
Note "exe $([math]::Round($exe.Length/1MB,1)) MB product=$($v.ProductName) company=$($v.CompanyName) about=$($v.FileDescription) copyright=$($v.LegalCopyright) version=$($v.FileVersion)"
Note "files: $((Get-ChildItem $dir | ForEach-Object Name) -join ', ')"
$links = Get-ChildItem "$env:APPDATA\Microsoft\Windows\Start Menu", "$env:ProgramData\Microsoft\Windows\Start Menu", "$env:USERPROFILE\Desktop", "$env:PUBLIC\Desktop" -Recurse -Filter *Arete* -ErrorAction SilentlyContinue
Note "links: $(($links | ForEach-Object FullName) -join ', ')"

$t = Get-Date
$app = Start-Process $exe.FullName -PassThru
for ($i = 0; $i -lt 60; $i++) { $app.Refresh(); if ($app.HasExited -or $app.MainWindowHandle -ne 0) { break }; Start-Sleep -Milliseconds 250 }
Note "window after $([math]::Round(((Get-Date)-$t).TotalSeconds,1)) s: title='$($app.MainWindowTitle)' exited=$($app.HasExited) code=$($app.ExitCode)"
Start-Sleep 5
Shot 'start'
function Place { $app.Refresh(); $r = New-Object W+R; [W]::GetWindowRect($app.MainWindowHandle, [ref]$r) | Out-Null; return $r }
if (-not $app.HasExited) {
  [W]::MoveWindow($app.MainWindowHandle, 0, 0, [math]::Min(1200, $b.Width), [math]::Min(800, $b.Height), $true) | Out-Null
  [W]::SetForegroundWindow($app.MainWindowHandle) | Out-Null
  Start-Sleep 2
  $r = Place; Note "window $($r.L),$($r.T) to $($r.Ri),$($r.B)"
  # From the bottom right corner, that is where Next, Finish and Play are
  function Click($dx, $dy, $wait) { $r = Place; [W]::SetCursorPos($r.Ri - $dx, $r.B - $dy) | Out-Null; Start-Sleep -Milliseconds 200; [W]::mouse_event(2, 0, 0, 0, [UIntPtr]::Zero); Start-Sleep -Milliseconds 60; [W]::mouse_event(4, 0, 0, 0, [UIntPtr]::Zero); Start-Sleep -Milliseconds $wait }
  Click 100 35 2500; Shot 'step2'
  Click 90 40 2500; Shot 'step3'
  Click 90 40 2500; Shot 'step4'
  Click 90 40 2500; Shot 'step5'
  Click 90 40 2500; Shot 'step6'
  Click 90 40 6000; Shot 'home'
  Click 100 35 3000; Shot 'play'
  $app.Refresh(); Note "alive=$(-not $app.HasExited) memory=$([int]($app.WorkingSet64/1MB)) MB private=$([int]($app.PrivateMemorySize64/1MB)) MB"
}
$log = Get-ChildItem "$env:APPDATA\Arete", "$env:LOCALAPPDATA\Arete" -Recurse -Filter *.log -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
Note "log $($log.FullName)"
if ($log) { Copy-Item $log.FullName log.txt; Send "$PWD\log.txt" 'log.txt' }
if (-not $app.HasExited) { Stop-Process -Id $app.Id -Force; Start-Sleep 2 }
$un = Join-Path $dir 'uninstall.exe'
if (Test-Path $un) { Start-Process $un -ArgumentList '/S' -Wait; Start-Sleep 4; Note "after uninstall the folder is there: $(Test-Path $exe.FullName)" }
Write-Host "::notice title=facts::$($notes -join ' %0A')"
Write-Host "::notice title=files::$($sent -join ' ')"
