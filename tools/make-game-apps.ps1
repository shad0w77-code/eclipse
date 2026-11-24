<#
.SYNOPSIS
  Gera e instala os "mini-apps" do Eclipse: um app na gaveta para cada jogo marcado com
  "Criar app na gaveta" dentro do Eclipse.

.EXAMPLE
  .\tools\make-game-apps.ps1                            # celular ligado por USB
  .\tools\make-game-apps.ps1 -Serial 192.168.1.100:5555 # TV / stick (aparece em "Seus apps")
  .\tools\make-game-apps.ps1 -ManterMarcados            # nao apaga as marcacoes no celular depois

.NOTES
  Cada mini-app abre o jogo pelo Eclipse. Para remover, desinstale-o como qualquer app.
#>
param(
    [string]$Serial,
    [Alias('PcCloudPackage')][string]$AppPackage = 'com.limelight.eclipse',
    [switch]$ManterMarcados
)

# adb and Gradle print progress on stderr; Windows PowerShell would turn that into errors with
# 'Stop', so failures are detected through $LASTEXITCODE instead.
$ErrorActionPreference = 'Continue'
Add-Type -AssemblyName System.Drawing

$repo = Split-Path -Parent $PSScriptRoot
$stubRoot = Join-Path $PSScriptRoot 'gamestub'
$genRes = Join-Path $stubRoot 'generated\res'
$outDir = Join-Path $stubRoot 'out'
if (-not $env:JAVA_HOME) {
    $jdk = @("$env:ProgramFiles\Microsoft", "$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java") |
        Where-Object { Test-Path $_ } |
        ForEach-Object { Get-ChildItem $_ -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue } |
        Sort-Object Name -Descending |
        Select-Object -First 1
    if ($jdk) {
        $env:JAVA_HOME = $jdk.FullName
    } elseif (-not (Get-Command java -ErrorAction SilentlyContinue)) {
        throw 'JDK 17 nao encontrado. Defina JAVA_HOME ou adicione o Java 17 ao PATH.'
    }
}

if (-not $env:ANDROID_HOME) {
    if ($env:ANDROID_SDK_ROOT -and (Test-Path $env:ANDROID_SDK_ROOT)) {
        $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT
    } else {
        $localProps = Join-Path $repo 'local.properties'
        if (Test-Path $localProps) {
            $sdkLine = Get-Content $localProps | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
            if ($sdkLine) {
                $sdkPath = ($sdkLine -split '=', 2)[1].Trim() -replace '\\\\', '\' -replace '\\:', ':'
                if (Test-Path $sdkPath) { $env:ANDROID_HOME = $sdkPath }
            }
        }
    }
    if (-not $env:ANDROID_HOME) {
        $defaultSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
        if (Test-Path $defaultSdk) { $env:ANDROID_HOME = $defaultSdk }
    }
}

$adb = $null
if ($env:ANDROID_HOME) {
    $candidate = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
    if (Test-Path $candidate) { $adb = $candidate }
}
if (-not $adb) {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { $adb = $cmd.Source }
}
if (-not $adb) {
    throw 'adb.exe nao encontrado. Configure ANDROID_HOME, sdk.dir em local.properties ou adicione platform-tools ao PATH.'
}
$adbArgs = @(); if ($Serial) { $adbArgs = @('-s', $Serial) }
$utf8 = New-Object Text.UTF8Encoding($false)

function Invoke-Adb { & $adb @adbArgs @args 2>&1 | ForEach-Object { "$_" } }

function ConvertTo-XmlText([string]$s) {
    $s = [Security.SecurityElement]::Escape($s)
    # aapt treats these specially inside <string>
    return ($s -replace "'", "\'" -replace '"', '\"' -replace '@', '\@' -replace '\?', '\?')
}

function New-StubIcon([string]$coverPath, [string]$name, [string]$outPng) {
    $size = 432
    $bmp = New-Object Drawing.Bitmap $size, $size
    $g = [Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'; $g.InterpolationMode = 'HighQualityBicubic'; $g.TextRenderingHint = 'AntiAliasGridFit'
    $g.Clear([Drawing.Color]::Transparent)
    # Launchers show roughly the centered 72 of 108 units; keep the art inside that area
    $inner = [int]($size * 0.70); $off = [int](($size - $inner) / 2)
    if ($coverPath -and (Test-Path $coverPath)) {
        $img = [Drawing.Image]::FromFile($coverPath)
        $side = [Math]::Min($img.Width, $img.Height)
        $src = New-Object Drawing.Rectangle ([int](($img.Width - $side) / 2)), ([int](($img.Height - $side) / 2)), $side, $side
        $dst = New-Object Drawing.Rectangle $off, $off, $inner, $inner
        $g.DrawImage($img, $dst, $src, [Drawing.GraphicsUnit]::Pixel)
        $img.Dispose()
    } else {
        # No box art: big initial in Eclipse cyan
        $letter = if ($name) { $name.Substring(0, 1).ToUpper() } else { '?' }
        $font = New-Object Drawing.Font('Segoe UI Semibold', 150, [Drawing.FontStyle]::Bold, [Drawing.GraphicsUnit]::Pixel)
        $brush = New-Object Drawing.SolidBrush ([Drawing.ColorTranslator]::FromHtml('#22D3EE'))
        $fmt = New-Object Drawing.StringFormat; $fmt.Alignment = 'Center'; $fmt.LineAlignment = 'Center'
        $g.DrawString($letter, $font, $brush, (New-Object Drawing.RectangleF 0, 0, $size, $size), $fmt)
    }
    $g.Dispose()
    $bmp.Save($outPng, [Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
}

function New-StubBanner([string]$coverPath, [string]$name, [string]$outPng) {
    # TV launchers show a 320x180 dp banner; draw it at xhdpi (640x360)
    $w = 640; $h = 360
    $bmp = New-Object Drawing.Bitmap $w, $h
    $g = [Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'; $g.InterpolationMode = 'HighQualityBicubic'; $g.TextRenderingHint = 'AntiAliasGridFit'
    $rect = New-Object Drawing.Rectangle 0, 0, $w, $h
    $bg = New-Object Drawing.Drawing2D.LinearGradientBrush $rect, ([Drawing.ColorTranslator]::FromHtml('#121B2E')), ([Drawing.ColorTranslator]::FromHtml('#0B1220')), 0.0
    $g.FillRectangle($bg, $rect)
    $textLeft = 36
    if ($coverPath -and (Test-Path $coverPath)) {
        $img = [Drawing.Image]::FromFile($coverPath)
        # Box art fills the banner height on the left (cropped to at most 55% of the width)
        $dh = $h; $dw = [int]($img.Width * $dh / $img.Height)
        if ($dw -gt [int]($w * 0.55)) { $dw = [int]($w * 0.55) }
        $srcW = [int]($dw * $img.Height / $dh)
        $src = New-Object Drawing.Rectangle ([int](($img.Width - $srcW) / 2)), 0, $srcW, $img.Height
        $g.DrawImage($img, (New-Object Drawing.Rectangle 0, 0, $dw, $dh), $src, [Drawing.GraphicsUnit]::Pixel)
        $img.Dispose()
        $textLeft = $dw + 28
    }
    $fmt = New-Object Drawing.StringFormat; $fmt.Alignment = 'Near'; $fmt.LineAlignment = 'Center'; $fmt.Trimming = 'EllipsisWord'
    $titleFont = New-Object Drawing.Font('Segoe UI Semibold', 46, [Drawing.FontStyle]::Bold, [Drawing.GraphicsUnit]::Pixel)
    $tagFont = New-Object Drawing.Font('Segoe UI', 28, [Drawing.FontStyle]::Regular, [Drawing.GraphicsUnit]::Pixel)
    $white = New-Object Drawing.SolidBrush ([Drawing.Color]::White)
    $cyan = New-Object Drawing.SolidBrush ([Drawing.ColorTranslator]::FromHtml('#22D3EE'))
    $tw = $w - $textLeft - 28
    $g.DrawString($name, $titleFont, $white, (New-Object Drawing.RectangleF $textLeft, 40, $tw, 220), $fmt)
    $g.DrawString('Eclipse', $tagFont, $cyan, (New-Object Drawing.RectangleF $textLeft, 270, $tw, 50), $fmt)
    $g.Dispose()
    $bmp.Save($outPng, [Drawing.Imaging.ImageFormat]::Png)
    $bmp.Dispose()
}

# The NDK isn't involved here, but keep using the space-free path like the other scripts
$buildRoot = $repo
if ($repo -match ' ') {
    $parent = Split-Path -Parent $repo
    $junction = Join-Path ([IO.Path]::GetPathRoot($parent)) ((Split-Path -Leaf $parent) -replace '\s+', '')
    if (Test-Path $junction) {
        $buildRoot = Join-Path $junction (Split-Path -Leaf $repo)
    }
}
$gradlew = Join-Path $buildRoot 'gradlew.bat'
$stubBuildRoot = Join-Path $buildRoot 'tools\gamestub'

# 1) Fetch the games marked on the phone
$remote = "/sdcard/Android/data/$AppPackage/files/gamestubs"
$work = Join-Path $env:TEMP 'eclipse_gamestubs'
if (Test-Path $work) { Remove-Item $work -Recurse -Force }
New-Item -ItemType Directory -Force $work | Out-Null
Write-Host '==> Buscando jogos marcados no aparelho...' -ForegroundColor Cyan
Invoke-Adb pull $remote $work | Out-Null
$games = Get-ChildItem (Join-Path $work 'gamestubs') -Directory -ErrorAction SilentlyContinue
if (-not $games) {
    Write-Host 'Nenhum jogo marcado. No Eclipse, segure um jogo e escolha "Criar app na gaveta".' -ForegroundColor Yellow
    return
}

New-Item -ItemType Directory -Force $outDir | Out-Null
$ok = 0
foreach ($dir in $games) {
    $info = Get-Content (Join-Path $dir.FullName 'game.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    $pkg = "com.eclipse.game.$($info.id)"
    Write-Host "==> $($info.appName)  ($pkg)" -ForegroundColor Cyan

    # 2) Generate the per-game resources
    if (Test-Path $genRes) { Remove-Item $genRes -Recurse -Force }
    New-Item -ItemType Directory -Force "$genRes\values", "$genRes\drawable-nodpi", "$genRes\drawable-xhdpi", "$genRes\mipmap-anydpi-v26" | Out-Null
    # Eclipse never streams HDR
    $hdr = 'false'
    $values = @"
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="stub_app_name">$(ConvertTo-XmlText $info.appName)</string>
    <string name="stub_game_name">$(ConvertTo-XmlText $info.appName)</string>
    <string name="stub_target_package">$(ConvertTo-XmlText $info.targetPackage)</string>
    <string name="stub_host_name">$(ConvertTo-XmlText $info.hostName)</string>
    <string name="stub_host_uuid">$(ConvertTo-XmlText $info.hostUuid)</string>
    <string name="stub_app_uuid">$(ConvertTo-XmlText $info.appUuid)</string>
    <string name="stub_app_id">$(ConvertTo-XmlText $info.appId)</string>
    <bool name="stub_hdr">$hdr</bool>
    <color name="stub_icon_bg">#0B1220</color>
</resources>
"@
    [IO.File]::WriteAllText("$genRes\values\stub.xml", $values, $utf8)
    New-StubIcon (Join-Path $dir.FullName 'cover.png') $info.appName "$genRes\drawable-nodpi\stub_icon_fg.png"
    New-StubBanner (Join-Path $dir.FullName 'cover.png') $info.appName "$genRes\drawable-xhdpi\stub_banner.png"
    $icon = @"
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/stub_icon_bg"/>
    <foreground android:drawable="@drawable/stub_icon_fg"/>
</adaptive-icon>
"@
    [IO.File]::WriteAllText("$genRes\mipmap-anydpi-v26\ic_launcher.xml", $icon, $utf8)

    # 3) Build and install
    & $gradlew -p $stubBuildRoot assembleRelease "-PstubPackage=$pkg" --console=plain -q 2>&1 |
        ForEach-Object { "$_" } | Where-Object { $_ -match 'error|FAILED' } | Write-Host
    if ($LASTEXITCODE -ne 0) { Write-Host "    Falha no build de $($info.appName)" -ForegroundColor Red; continue }
    $apk = Join-Path $stubRoot 'build\outputs\apk\release\gamestub-release.apk'
    $dest = Join-Path $outDir "$pkg.apk"
    Copy-Item $apk $dest -Force
    Invoke-Adb install -r $dest | Out-Null
    if ($LASTEXITCODE -ne 0) { Write-Host "    Falha ao instalar $($info.appName)" -ForegroundColor Red; continue }
    Write-Host '    Instalado (gaveta do celular / "Seus apps" na TV)' -ForegroundColor Green
    $ok++

    if (-not $ManterMarcados) {
        Invoke-Adb shell rm -rf "$remote/$($info.id)" | Out-Null
    }
}

Write-Host "==> Pronto: $ok de $($games.Count) jogo(s) instalados." -ForegroundColor Green
