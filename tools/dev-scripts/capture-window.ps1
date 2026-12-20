# Saves a PNG of the first Java window (never another program's) whose title contains -Title, then closes it unless
# -KeepOpen. PrintWindow works behind other windows. Used for desktop screenshots of demos and spikes.
param([Parameter(Mandatory)][string]$Title, [Parameter(Mandatory)][string]$Out, [switch]$KeepOpen)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
if (-not [System.IO.Path]::IsPathRooted($Out)) { $Out = Join-Path (Get-Location) $Out }
Add-Type @"
using System; using System.Runtime.InteropServices;
public class EmberWin {
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
  [DllImport("user32.dll")] public static extern bool PrintWindow(IntPtr h, IntPtr dc, uint f);
  public struct RECT { public int L, T, R, B; }
}
"@
[EmberWin]::SetProcessDPIAware() | Out-Null   # the window's real size on a scaled display, not the scaled one
$p = Get-Process | Where-Object { $_.ProcessName -like 'java*' -and $_.MainWindowTitle -like "*$Title*" } | Select-Object -First 1
if (-not $p) { Write-Error "No window titled *$Title*"; exit 1 }
$r = New-Object EmberWin+RECT
[EmberWin]::GetWindowRect($p.MainWindowHandle, [ref]$r) | Out-Null
$bmp = New-Object System.Drawing.Bitmap ($r.R - $r.L), ($r.B - $r.T)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$dc = $g.GetHdc()
[EmberWin]::PrintWindow($p.MainWindowHandle, $dc, 2) | Out-Null
$g.ReleaseHdc($dc)
$bmp.Save($Out)
"saved $Out"
if (-not $KeepOpen) { Stop-Process -Id $p.Id; "closed" }
