<#
.SYNOPSIS
    Renders Megh's launcher PNGs and TV banners with GDI+ from the mark's
    geometry (see megh-mark.svg). Windows PowerShell; ASCII-only on purpose.
#>
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$root = Split-Path $PSScriptRoot -Parent
$night = [Drawing.Color]::FromArgb(255, 0x12, 0x0D, 0x2E)
$indigo = [Drawing.Color]::FromArgb(255, 0x5B, 0x3D, 0xF5)
$lilac = [Drawing.Color]::FromArgb(235, 0x9A, 0x86, 0xFF)

$fonts = New-Object Drawing.Text.PrivateFontCollection
$fonts.AddFontFile((Join-Path $PSScriptRoot "fonts\Sora-SemiBold.ttf"))

function New-Canvas([int]$w, [int]$h) {
    $bmp = New-Object Drawing.Bitmap($w, $h, [Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.TextRenderingHint = [Drawing.Text.TextRenderingHint]::AntiAliasGridFit
    return @{ Bitmap = $bmp; Graphics = $g }
}

# The mark, in its 100x100 design space.
function Draw-Mark($g, [double]$x, [double]$y, [double]$scale) {
    function Circle($brush, $cx, $cy, $r) {
        $g.FillEllipse($brush, [float]($x + ($cx - $r) * $scale), [float]($y + ($cy - $r) * $scale), [float](2 * $r * $scale), [float](2 * $r * $scale))
    }
    $i = New-Object Drawing.SolidBrush($indigo)
    $l = New-Object Drawing.SolidBrush($lilac)
    Circle $i 57 47 21
    Circle $l 36 58 15
    Circle $l 72 60 12
    $points = @(
        (New-Object Drawing.PointF([float]($x + 49 * $scale), [float]($y + 49 * $scale))),
        (New-Object Drawing.PointF([float]($x + 49 * $scale), [float]($y + 67 * $scale))),
        (New-Object Drawing.PointF([float]($x + 64 * $scale), [float]($y + 58 * $scale)))
    )
    $g.FillPolygon([Drawing.Brushes]::White, [Drawing.PointF[]]$points)
    $i.Dispose(); $l.Dispose()
}

function Save-Icon([int]$size, [string[]]$paths) {
    $c = New-Canvas $size $size
    $r = $size * 0.22
    $p = New-Object Drawing.Drawing2D.GraphicsPath
    $p.AddArc(0, 0, 2 * $r, 2 * $r, 180, 90)
    $p.AddArc($size - 2 * $r - 1, 0, 2 * $r, 2 * $r, 270, 90)
    $p.AddArc($size - 2 * $r - 1, $size - 2 * $r - 1, 2 * $r, 2 * $r, 0, 90)
    $p.AddArc(0, $size - 2 * $r - 1, 2 * $r, 2 * $r, 90, 90)
    $p.CloseFigure()
    $b = New-Object Drawing.SolidBrush($night)
    $c.Graphics.FillPath($b, $p)
    Draw-Mark $c.Graphics 0 0 ($size / 100.0)
    foreach ($path in $paths) {
        New-Item -ItemType Directory -Force (Split-Path $path) | Out-Null
        $c.Bitmap.Save($path, [Drawing.Imaging.ImageFormat]::Png)
    }
    $b.Dispose(); $p.Dispose(); $c.Graphics.Dispose(); $c.Bitmap.Dispose()
}

# Mark and wordmark in a 320x180 design space, drawn [w] wide from (x, y).
function Draw-Lockup($g, [double]$x, [double]$y, [double]$w) {
    $k = $w / 320.0
    Draw-Mark $g ($x + 26 * $k) ($y + 42 * $k) $k
    $font = New-Object Drawing.Font($fonts.Families[0], [float](46 * $k), [Drawing.FontStyle]::Regular, [Drawing.GraphicsUnit]::Pixel)
    $format = [Drawing.StringFormat]::GenericTypographic
    $size = $g.MeasureString("megh", $font, 1000, $format)
    $g.DrawString("megh", $font, [Drawing.Brushes]::White, [float]($x + 122 * $k), [float]($y + (180 * $k - $size.Height) / 2 + 4 * $k), $format)
    $font.Dispose()
}

function Save-Banner([int]$w, [int]$h, [string[]]$paths) {
    $c = New-Canvas $w $h
    $c.Graphics.Clear($night)
    Draw-Lockup $c.Graphics 0 0 $w
    foreach ($path in $paths) {
        New-Item -ItemType Directory -Force (Split-Path $path) | Out-Null
        $c.Bitmap.Save($path, [Drawing.Imaging.ImageFormat]::Png)
    }
    $c.Graphics.Dispose(); $c.Bitmap.Dispose()
}

# Fire TV draws sideloaded apps from the square launcher icon, cropped to
# fill a 16:9 tile, and ignores the banner. So the TV's icon is the banner
# centred on a full-bleed square: the crop leaves exactly the banner.
function Save-TvIcon([int]$size, [string]$path) {
    $c = New-Canvas $size $size
    $c.Graphics.Clear($night)
    Draw-Lockup $c.Graphics 0 ($size * (1 - 9 / 16.0) / 2) $size
    New-Item -ItemType Directory -Force (Split-Path $path) | Out-Null
    $c.Bitmap.Save($path, [Drawing.Imaging.ImageFormat]::Png)
    $c.Graphics.Dispose(); $c.Bitmap.Dispose()
}

$densities = @{ mdpi = 48; hdpi = 72; xhdpi = 96; xxhdpi = 144; xxxhdpi = 192 }
foreach ($d in $densities.GetEnumerator()) {
    Save-Icon $d.Value @((Join-Path $root "companion\src\main\res\mipmap-$($d.Key)\ic_launcher.png"))
    # Twice the usual size: Fire TV stretches it across a tile about 340px wide.
    Save-TvIcon (2 * $d.Value) (Join-Path $root "tv\src\main\res\mipmap-$($d.Key)\ic_launcher.png")
}
Save-Icon 512 @((Join-Path $PSScriptRoot "megh-icon.png"))

# Android TV banner: 320x180 at xhdpi; a sharper copy for 4K launchers.
Save-Banner 320 180 @((Join-Path $root "tv\src\main\res\drawable-xhdpi\banner.png"))
Save-Banner 640 360 @((Join-Path $root "tv\src\main\res\drawable-xxxhdpi\banner.png"), (Join-Path $PSScriptRoot "megh-lockup.png"))
"done"
