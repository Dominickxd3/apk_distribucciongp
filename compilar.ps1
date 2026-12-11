# Genera el APK de desarrollo (debug) de GP Rutas.
# Uso:  .\compilar.ps1            compila
#       .\compilar.ps1 -Pruebas   además ejecuta las pruebas unitarias
param([switch]$Pruebas)

. (Join-Path $PSScriptRoot 'scripts\comun.ps1')
Set-JavaHome
Push-Location $Global:RaizProyecto
try {
    $tareas = @('assembleDebug')
    if ($Pruebas) { $tareas = @('testDebugUnitTest') + $tareas }
    Write-Host "Compilando ($($tareas -join ', '))..." -ForegroundColor Cyan
    & .\gradlew.bat @tareas --console=plain
    if ($LASTEXITCODE -ne 0) { throw "La compilación falló (código $LASTEXITCODE)." }
    $apk = Get-ApkDebug
    $info = Get-Item $apk
    Write-Host ("APK listo: {0} ({1:N1} MB, {2})" -f $info.FullName, ($info.Length / 1MB), $info.LastWriteTime) -ForegroundColor Green
} finally {
    Pop-Location
}
