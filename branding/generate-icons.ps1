<#
.SYNOPSIS
    Renders Megh's launcher PNGs and TV banners with GDI+ from the mark's
    geometry (see megh-mark.svg). Windows PowerShell; ASCII-only on purpose.
#>
param([switch]$TvOnly)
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

# Fire OS 6 places sideloaded icons in a square over a grey rectangular tile.
# A transparent canvas keeps the shape of the mark without a second background.
function Draw-TvTile($c, [double]$w, [double]$h, [switch]$Launcher) {
    $g = $c.Graphics
    if ($Launcher) {
        $k = $w * 2.2 / 320
        $g.TranslateTransform($w * 28 / 320, $h * 46 / 320)
    } else {
        $g.Clear([Drawing.Color]::Black)
        $k = $w / 320
        $g.TranslateTransform(100 * $k, ($h - 100 * $k) / 2)
    }
    $g.ScaleTransform($k, $k)
    $pen = [Drawing.Pen]::new([Drawing.Color]::White, 14)
    $pen.StartCap = $pen.EndCap = [Drawing.Drawing2D.LineCap]::Round
    $mark = [Drawing.Drawing2D.GraphicsPath]::new()
    $mark.AddLine(10, 75, 29, 32)
    $mark.AddBezier(29, 32, 35, 18, 46, 18, 52, 32)
    $mark.AddLine(52, 32, 71, 75)
    $mark.StartFigure()
    $mark.AddBezier(70, 32, 76, 18, 87, 18, 93, 32)
    $mark.AddLine(93, 32, 111, 75)
    $mark.StartFigure()
    $mark.AddLine(34, 75, 42, 56)
    $g.DrawPath($pen, $mark)
    $mark.Dispose()
    $pen.Dispose()
}

function Save-Banner([int]$w, [int]$h, [string[]]$paths) {
    $c = New-Canvas $w $h
    $c.Graphics.Clear($night)
    if ($paths[0] -like "*banner.png") { Draw-TvTile $c $w $h }
    else { Draw-Lockup $c.Graphics 0 0 $w }
    foreach ($path in $paths) {
        New-Item -ItemType Directory -Force (Split-Path $path) | Out-Null
        $c.Bitmap.Save($path, [Drawing.Imaging.ImageFormat]::Png)
    }
    $c.Graphics.Dispose(); $c.Bitmap.Dispose()
}

$densities = @{ mdpi = 48; hdpi = 72; xhdpi = 96; xxhdpi = 144; xxxhdpi = 192 }
foreach ($d in $densities.GetEnumerator()) {
    if (-not $TvOnly) {
        Save-Icon $d.Value @((Join-Path $root "companion\src\main\res\mipmap-$($d.Key)\ic_launcher.png"))
    }
    $width = [int]($d.Value * 160 / 48)
    $c = New-Canvas $width $width
    Draw-TvTile $c $width $width -Launcher
    $icon = Join-Path $root "tv\src\main\res\mipmap-$($d.Key)\ic_launcher.png"
    New-Item -ItemType Directory -Force (Split-Path $icon) | Out-Null
    $c.Bitmap.Save($icon, [Drawing.Imaging.ImageFormat]::Png)
    $c.Graphics.Dispose(); $c.Bitmap.Dispose()
}
if (-not $TvOnly) { Save-Icon 512 @((Join-Path $PSScriptRoot "megh-icon.png")) }

# Appstore uses an opaque 1280 x 720 image for Fire TV rows.
$store = New-Canvas 1280 720
Draw-TvTile $store 1280 720
$store.Graphics.Dispose()
$opaque = $store.Bitmap.Clone([Drawing.Rectangle]::new(0,0,1280,720), [Drawing.Imaging.PixelFormat]::Format24bppRgb)
$opaque.Save((Join-Path $PSScriptRoot "megh-fire-tv.png"), [Drawing.Imaging.ImageFormat]::Png)
$opaque.Dispose(); $store.Bitmap.Dispose()

# Android TV banner: 320x180 at xhdpi; a sharper copy for 4K launchers.
Save-Banner 320 180 @((Join-Path $root "tv\src\main\res\drawable-xhdpi\banner.png"))
Save-Banner 640 360 @((Join-Path $root "tv\src\main\res\drawable-xxxhdpi\banner.png"))
if (-not $TvOnly) { Save-Banner 640 360 @((Join-Path $PSScriptRoot "megh-lockup.png")) }
"done"
