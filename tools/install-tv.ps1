<#
.SYNOPSIS
  Compila o PC Cloud (release) e instala numa TV/TV stick pela rede via ADB.

.EXAMPLE
  .\tools\install-tv.ps1 -Ip 192.168.1.100
  .\tools\install-tv.ps1 -Ip 192.168.1.100 -SemBuild   # so instala o ultimo APK compilado

.NOTES
  Na TV: ative Opcoes do desenvolvedor > Depuracao ADB (e "Depuracao pela rede", se existir).
  Na primeira conexao, confirme o aviso "Permitir depuracao" que aparece na tela da TV.
#>
param(
    [Parameter(Mandatory = $true)][string]$Ip,
    [int]$Porta = 5555,
    [switch]$SemBuild
)

# adb and Gradle print progress on stderr; Windows PowerShell would turn that into errors with
# 'Stop', so failures are detected through $LASTEXITCODE instead.
$ErrorActionPreference = 'Continue'

# O ndk-build nao aceita espacos no caminho, entao compilamos por uma juncao sem espacos.
$repo = Split-Path -Parent $PSScriptRoot
if ($repo -match ' ') {
    $parent = Split-Path -Parent $repo
    $junction = Join-Path ([IO.Path]::GetPathRoot($parent)) ((Split-Path -Leaf $parent) -replace '\s+', '')
    if (-not (Test-Path $junction)) {
        New-Item -ItemType Junction -Path $junction -Target $parent | Out-Null
    }
    $buildRoot = Join-Path $junction (Split-Path -Leaf $repo)
} else {
    $buildRoot = $repo
}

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

if (-not $SemBuild) {
    Write-Host '==> Compilando PC Cloud (release)...' -ForegroundColor Cyan
    Push-Location $buildRoot
    try {
        [Environment]::CurrentDirectory = $buildRoot
        & .\gradlew.bat assembleNonRoot_gameRelease --console=plain -q
        if ($LASTEXITCODE -ne 0) { throw 'Falha no build. Rode o gradlew sem -q para ver o erro.' }
    } finally {
        Pop-Location
    }
}

$target = "${Ip}:$Porta"
Write-Host "==> Conectando em $target..." -ForegroundColor Cyan
& $adb connect $target | Write-Host
$state = (& $adb -s $target get-state 2>$null)
if ($state -ne 'device') {
    throw "A TV nao autorizou a conexao (estado: '$state'). Confirme o aviso de depuracao na tela da TV e rode de novo."
}

$model = (& $adb -s $target shell getprop ro.product.model).Trim()
$abi = (& $adb -s $target shell getprop ro.product.cpu.abi).Trim()
Write-Host "    Aparelho: $model ($abi)"

$apkDir = Join-Path $buildRoot 'app\build\outputs\apk\nonRoot_game\release'
$apk = Get-ChildItem $apkDir -Filter "*-$abi-release.apk" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $apk) {
    $apk = Get-ChildItem $apkDir -Filter '*-armeabi-v7a-release.apk' -ErrorAction SilentlyContinue | Select-Object -First 1
}
if (-not $apk) { throw "Nenhum APK encontrado em $apkDir. Rode sem -SemBuild." }

Write-Host "==> Instalando $($apk.Name)..." -ForegroundColor Cyan
& $adb -s $target install -r $apk.FullName
if ($LASTEXITCODE -ne 0) { throw 'Falha na instalacao.' }

Write-Host '==> Pronto! Abra o PC Cloud na TV.' -ForegroundColor Green
