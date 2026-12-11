<#
  把 wiki 内容同步到 GitHub 与 Gitee 两个 wiki 仓库。

  以 GitHub wiki 的写法为准（<img width> 控制尺寸），推 Gitee 前自动转成
  Markdown 图片语法——Gitee 的 wiki 渲染器不认裸 HTML 的 img。

  用法：
    ./scripts/sync-wiki.ps1                # 用默认路径
    ./scripts/sync-wiki.ps1 -Message "docs: xxx"
    ./scripts/sync-wiki.ps1 -Source D:\some\dir   # 从别处导入 md
#>
param(
    [string]$GithubWiki = "D:\dev\BinTier-For-Android.wiki",
    [string]$GiteeWiki = "D:\dev\BinTier-For-Android-gitee.wiki",
    [string]$Source = "",
    [string]$Message = "docs: 同步 wiki",
    [int]$ImageWidth = 240,
    # Gitee 的 wiki 不托管仓库里的图片，只能用主仓库的 raw 地址
    [string]$GiteeRawBase = "https://gitee.com/Ru_Liu/BinTier-For-Android/raw/master/docs/screenshots",
    # GitHub wiki 里相对路径不可控尺寸，改用 HTML img + 主仓库 raw 地址
    [string]$GithubRawBase = "https://github.com/houdun-binge/BinTier-For-Android/raw/master/docs/screenshots"
)

$ErrorActionPreference = "Stop"
foreach ($p in @($GithubWiki, $GiteeWiki)) {
    if (-not (Test-Path (Join-Path $p ".git"))) { throw "不是 wiki 仓库: $p" }
}
$src = if ($Source) { $Source } else { $GithubWiki }

# GitHub wiki 只重写 Markdown 的相对图片路径，裸 HTML 的 <img> 不会被处理，
# 所以两边统一用 Markdown；图片尺寸靠 320px 的源文件本身控制。
function Convert-Markdown([string]$text, [string]$rawBase) {
    # 先把历史遗留的 <img> 和已注入的绝对地址都还原成相对路径，再按目标替换，
    # 这样来回转换不会串。
    $t = [regex]::Replace($text, '<img src="images/([^"]+)"[^>]*alt="([^"]*)"[^>]*>', '![$2](images/$1)')
    $t = $t -replace 'https://raw\.githubusercontent\.com/houdun-binge/BinTier-For-Android/master/docs/screenshots/', 'images/'
    $t = $t -replace 'https://gitee\.com/Ru_Liu/BinTier-For-Android/raw/master/docs/screenshots/', 'images/'
    if ([string]::IsNullOrEmpty($rawBase)) { return $t }
    [regex]::Replace($t, '!\[([^\]]*)\]\(images/([^)]+)\)', ('![$1](' + $rawBase + '/$2)'))
}

# Windows PowerShell 5.1 的 Get-Content/Set-Content 默认按 ANSI 读写，中文会变乱码。
# 统一走 .NET 的 UTF-8（无 BOM），两个版本的 PowerShell 行为一致。
function Read-Utf8([string]$path) {
    [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8)
}

function Write-Utf8([string]$path, [string]$text) {
    $enc = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($path, $text, $enc)
}

function Sync-Wiki([string]$dir, [scriptblock]$transform) {
    Get-ChildItem $src -Filter *.md | ForEach-Object {
        $text = Read-Utf8 $_.FullName
        if ($src -ne $dir) {
            $text = $transform.Invoke($text)
            Write-Utf8 (Join-Path $dir $_.Name) $text
        }
    }
    $imgDir = Join-Path $src "images"
    if (Test-Path $imgDir) {
        $destImg = Join-Path $dir "images"
        New-Item -ItemType Directory -Force -Path $destImg | Out-Null
        Copy-Item (Join-Path $imgDir "*.png") $destImg -Force
    }

    Push-Location $dir
    git add -A
    $staged = git diff --cached --name-only
    if ($staged) {
        git -c user.name="BinTier Dev" -c user.email="dev@bintier.local" commit -q -m $Message
        git push origin master
        Write-Host "pushed: $dir"
    } else {
        Write-Host "no change: $dir"
    }
    Pop-Location
}

# GitHub：源目录本身就是 HTML 写法，只补齐格式（幂等）
Get-ChildItem $GithubWiki -Filter *.md | ForEach-Object {
    # GitHub：Markdown 转成带 width 的 HTML img，尺寸可控
    $text = Convert-Markdown (Read-Utf8 $_.FullName) ""
    $text = [regex]::Replace(
        $text,
        '!\[([^\]]*)\]\(images/([^)]+)\)',
        ('<img src="' + $GithubRawBase + '/$2" width="' + $ImageWidth + '" alt="$1">')
    )
    Write-Utf8 $_.FullName $text
}
Push-Location $GithubWiki
git add -A
if (git diff --cached --name-only) {
    git -c user.name="BinTier Dev" -c user.email="dev@bintier.local" commit -q -m $Message
    git push origin master
    Write-Host "pushed: $GithubWiki"
} else { Write-Host "no change: $GithubWiki" }
Pop-Location

# Gitee：从 GitHub 版本转成 Markdown 图片
Get-ChildItem $GithubWiki -Filter *.md | ForEach-Object {
    $text = Convert-Markdown (Read-Utf8 $_.FullName) $GiteeRawBase
    # Gitee 的首页叫「首页.md」，GitHub 叫 Home.md，同内容不同名
    $name = if ($_.Name -eq "Home.md") { "首页.md" } else { $_.Name }
    Write-Utf8 (Join-Path $GiteeWiki $name) $text
}
Remove-Item -LiteralPath (Join-Path $GiteeWiki "Home.md") -ErrorAction SilentlyContinue
$destImg = Join-Path $GiteeWiki "images"
New-Item -ItemType Directory -Force -Path $destImg | Out-Null
Copy-Item (Join-Path $GithubWiki "images\*.png") $destImg -Force
Push-Location $GiteeWiki
git add -A
if (git diff --cached --name-only) {
    git -c user.name="BinTier Dev" -c user.email="dev@bintier.local" commit -q -m $Message
    git push origin master
    Write-Host "pushed: $GiteeWiki"
} else { Write-Host "no change: $GiteeWiki" }
Pop-Location
