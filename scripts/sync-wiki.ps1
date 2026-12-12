<#
  把 wiki 内容同步到 GitHub 与 Gitee 两个 wiki 仓库。

  - 图片尺寸由文件本身决定（docs/screenshots 里的 240px），不使用 HTML 限宽
  - GitHub：Markdown 相对路径，渲染器解析到 wiki 仓库内的图片
  - Gitee：Markdown + 主仓库 raw 绝对地址（Gitee wiki 不托管仓库图片）
#>
param(
    [string]$GithubWiki = "D:\dev\BinTier-For-Android.wiki",
    [string]$GiteeWiki = "D:\dev\BinTier-For-Android-gitee.wiki",
    [string]$Source = "",
    [string]$Message = "docs: 同步 wiki",
    [string]$GiteeRawBase = "https://gitee.com/Ru_Liu/BinTier-For-Android/raw/master/docs/screenshots"
)

$ErrorActionPreference = "Stop"
foreach ($p in @($GithubWiki, $GiteeWiki)) {
    if (-not (Test-Path (Join-Path $p ".git"))) { throw "不是 wiki 仓库: $p" }
}
$src = if ($Source) { $Source } else { $GithubWiki }

function Read-Utf8([string]$path) {
    [System.IO.File]::ReadAllText($path, [System.Text.Encoding]::UTF8)
}

function Write-Utf8([string]$path, [string]$text) {
    $enc = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($path, $text, $enc)
}

function Convert-Markdown([string]$text, [string]$rawBase) {
    $t = [regex]::Replace($text, '<img src="images/([^"]+)"[^>]*alt="([^"]*)"[^>]*>', '![$2](images/$1)')
    $t = [regex]::Replace($t, '<img src="[^"]*/docs/screenshots/([^"]+)"[^>]*alt="([^"]*)"[^>]*>', '![$2](images/$1)')
    $t = $t -replace 'https://raw\.githubusercontent\.com/houdun-binge/BinTier-For-Android/master/docs/screenshots/', 'images/'
    $t = $t -replace 'https://github\.com/houdun-binge/BinTier-For-Android/raw/master/docs/screenshots/', 'images/'
    $t = $t -replace 'https://gitee\.com/Ru_Liu/BinTier-For-Android/raw/master/docs/screenshots/', 'images/'
    if ([string]::IsNullOrEmpty($rawBase)) { return $t }
    [regex]::Replace($t, '!\[([^\]]*)\]\(images/([^)]+)\)', ('![$1](' + $rawBase + '/$2)'))
}

function Push-Wiki([string]$dir) {
    Push-Location $dir
    git add -A
    if (git diff --cached --name-only) {
        git -c user.name="BinTier Dev" -c user.email="dev@bintier.local" commit -q -m $Message
        git push origin master
        Write-Host "pushed: $dir"
    } else {
        Write-Host "no change: $dir"
    }
    Pop-Location
}

$sameDir = ($src -eq $GithubWiki)

if (-not $sameDir) {
    Get-ChildItem $src -Filter *.md | ForEach-Object {
        Write-Utf8 (Join-Path $GithubWiki $_.Name) (Convert-Markdown (Read-Utf8 $_.FullName) "")
    }
    $imgDir = Join-Path $src "images"
    if (Test-Path $imgDir) {
        $dest = Join-Path $GithubWiki "images"
        New-Item -ItemType Directory -Force -Path $dest | Out-Null
        Copy-Item (Join-Path $imgDir "*.png") $dest -Force
    }
} else {
    Get-ChildItem $GithubWiki -Filter *.md | Where-Object { $_.Name -ne "首页.md" } | ForEach-Object {
        $converted = Convert-Markdown (Read-Utf8 $_.FullName) ""
        $html = [regex]::Replace($converted, '!\[([^\]]*)\]\(images/([^)]+)\)', '<img src="https://gitee.com/Ru_Liu/BinTier-For-Android/raw/master/docs/screenshots/$2" width="240" alt="$1">')
        Write-Utf8 $_.FullName $html
    }
}
Push-Wiki $GithubWiki

Get-ChildItem $GithubWiki -Filter *.md | Where-Object { $_.Name -ne "首页.md" } | ForEach-Object {
    $name = if ($_.Name -eq "Home.md") { "首页.md" } else { $_.Name }
    Write-Utf8 (Join-Path $GiteeWiki $name) (Convert-Markdown (Read-Utf8 $_.FullName) $GiteeRawBase)
}
Remove-Item -LiteralPath (Join-Path $GiteeWiki "Home.md") -ErrorAction SilentlyContinue
Push-Wiki $GiteeWiki