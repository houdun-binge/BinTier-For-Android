<#
  从桌面端的 512x512 图标生成 Android 各密度资源。

  用法：./scripts/make-icons.ps1 -Source D:\...\icons\icon.png

  - 传统图标 ic_launcher.png：铺满画布，带底色
  - 自适应图标：前景层留出安全区（内容约占 62%），背景层用纯色
#>
param(
    [Parameter(Mandatory = $true)][string]$Source,
    [string]$Background = "#E8F6FA"
)

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$root = Split-Path -Parent $PSScriptRoot
$res = Join-Path $root "app\src\main\res"
$src = [System.Drawing.Image]::FromFile((Resolve-Path $Source).Path)

function New-Canvas([int]$size, [double]$scale) {
    $bmp = New-Object System.Drawing.Bitmap $size, $size
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.Clear([System.Drawing.ColorTranslator]::FromHtml($Background))
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $side = [int]($size * $scale)
    $off = [int](($size - $side) / 2)
    $g.DrawImage($src, (New-Object System.Drawing.Rectangle $off, $off, $side, $side))
    $g.Dispose()
    return $bmp
}

# density -> [launcher px, adaptive foreground px]
$densities = [ordered]@{
    "mdpi"    = @(48, 108)
    "hdpi"    = @(72, 162)
    "xhdpi"   = @(96, 216)
    "xxhdpi"  = @(144, 324)
    "xxxhdpi" = @(192, 432)
}

foreach ($name in $densities.Keys) {
    $dir = Join-Path $res "mipmap-$name"
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $launcherPx, $fgPx = $densities[$name]

    $launcher = New-Canvas $launcherPx 0.92
    $launcher.Save((Join-Path $dir "ic_launcher.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $launcher.Dispose()

    # 圆形图标：传统启动器里用圆形遮罩，这里给同一张铺满图
    $round = New-Canvas $launcherPx 0.92
    $round.Save((Join-Path $dir "ic_launcher_round.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $round.Dispose()

    $fg = New-Canvas $fgPx 0.62
    $fg.Save((Join-Path $dir "ic_launcher_foreground.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $fg.Dispose()
}

$anydpi = Join-Path $res "mipmap-anydpi-v26"
New-Item -ItemType Directory -Force -Path $anydpi | Out-Null
$xml = @"
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
"@
Set-Content -Path (Join-Path $anydpi "ic_launcher.xml") -Value $xml -Encoding utf8
Set-Content -Path (Join-Path $anydpi "ic_launcher_round.xml") -Value $xml -Encoding utf8

$values = Join-Path $res "values"
New-Item -ItemType Directory -Force -Path $values | Out-Null
$colors = @"
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="ic_launcher_background">$Background</color>
</resources>
"@
Set-Content -Path (Join-Path $values "ic_launcher_background.xml") -Value $colors -Encoding utf8

$src.Dispose()
Write-Host "图标已生成到 $res"
