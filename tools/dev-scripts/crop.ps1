# Stacks rectangles cut from a PNG into one smaller PNG, so only the numbers are read.
# -Regions "x,y,w,h;x,y,w,h" in source pixels; a negative y counts from the bottom edge.
param([Parameter(Mandatory)][string]$In, [Parameter(Mandatory)][string]$Out, [Parameter(Mandatory)][string]$Regions)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing
if (-not [System.IO.Path]::IsPathRooted($Out)) { $Out = Join-Path (Get-Location) $Out }
$src = [System.Drawing.Bitmap]::FromFile((Resolve-Path $In))
$rects = foreach ($part in $Regions.Split(';')) {
    $v = $part.Split(',') | ForEach-Object { [int]$_ }
    $y = if ($v[1] -lt 0) { $src.Height + $v[1] } else { $v[1] }
    New-Object System.Drawing.Rectangle $v[0], $y, $v[2], $v[3]
}
[int]$width = ($rects | Measure-Object -Property Width -Maximum).Maximum
[int]$height = ($rects | Measure-Object -Property Height -Sum).Sum
$dst = New-Object System.Drawing.Bitmap $width, $height
$g = [System.Drawing.Graphics]::FromImage($dst)
$top = 0
foreach ($rc in $rects) {
    $g.DrawImage($src, (New-Object System.Drawing.Rectangle 0, $top, $rc.Width, $rc.Height), $rc, 'Pixel')
    $top += $rc.Height
}
$src.Dispose()
$dst.Save($Out)
"saved $Out"
