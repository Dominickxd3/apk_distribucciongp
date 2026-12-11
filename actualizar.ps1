# Compila, instala por ADB y abre GP Rutas en el celular conectado.
# Conserva los datos del celular (SQLite, sesión, evidencias): instala con "adb install -r"
# sobre la app existente, con el mismo applicationId. Nunca desinstala.
#
# Uso:  .\actualizar.ps1                     un solo celular conectado
#       .\actualizar.ps1 -Serial R58N123ABC   elegir celular si hay varios
#       .\actualizar.ps1 -SinCompilar         instalar el último APK ya compilado
param(
    [string]$Serial,
    [switch]$SinCompilar
)

. (Join-Path $PSScriptRoot 'scripts\comun.ps1')
Get-Adb | Out-Null
$serial = Select-Dispositivo $Serial
$modelo = Invoke-Adb -s $serial shell getprop ro.product.model
Write-Host "Celular: $serial $modelo" -ForegroundColor Cyan

if (-not $SinCompilar) {
    & (Join-Path $PSScriptRoot 'compilar.ps1')
}
$apk = Get-ApkDebug

$instalada = (Invoke-Adb -s $serial shell pm list packages $Global:PaqueteApp) -match [regex]::Escape("package:$Global:PaqueteApp")
if ($instalada) { Write-Host 'La app ya está instalada: se actualizará conservando sus datos.' }
else { Write-Host 'Primera instalación en este celular.' }

Write-Host 'Instalando...' -ForegroundColor Cyan
$salida = Invoke-Adb -s $serial install -r $apk
$salida | ForEach-Object { Write-Host "  $_" }
$texto = $salida -join "`n"
if ($texto -notmatch 'Success') {
    if ($texto -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
        throw ('La app instalada está firmada con otra clave. NO se desinstaló para no borrar sus datos. ' +
            'Si se acepta perder los datos locales, desinstálala manualmente y repite.')
    }
    throw 'La instalación falló.'
}

Invoke-Adb -s $serial shell am start -n "$Global:PaqueteApp/.LoginActivity" | Out-Null
Write-Host 'GP Rutas instalada y abierta.' -ForegroundColor Green
