$ErrorActionPreference = "Stop"

$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$jdkCandidates = @(
    $env:JAVA_HOME,
    "C:\Program Files\Android\Android Studio\jbr",
    "C:\Program Files\Unity\Hub\Editor\6000.0.38f1\Editor\Data\PlaybackEngines\AndroidPlayer\OpenJDK",
    "C:\Program Files\Unity\Hub\Editor\2022.3.61f1\Editor\Data\PlaybackEngines\AndroidPlayer\OpenJDK"
) | Where-Object { $_ -and (Test-Path -LiteralPath (Join-Path $_ "bin\java.exe")) }

if (-not $jdkCandidates) {
    throw "No se encontró un JDK 17. Define JAVA_HOME y vuelve a ejecutar."
}

$env:JAVA_HOME = $jdkCandidates[0]
Push-Location $projectRoot
try {
    & ".\gradlew.bat" testDebugUnitTest assembleDebug --console=plain
    if ($LASTEXITCODE -ne 0) {
        throw "La compilación terminó con código $LASTEXITCODE."
    }

    $apk = Join-Path $projectRoot "app\build\outputs\apk\debug\app-debug.apk"
    Write-Host ""
    Write-Host "APK creado:" -ForegroundColor Green
    Write-Host $apk
} finally {
    Pop-Location
}
