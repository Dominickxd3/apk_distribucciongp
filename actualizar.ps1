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
$adb = Get-Adb
$serial = Select-Dispositivo $adb $Serial
$modelo = (& $adb -s $serial shell getprop ro.product.model 2>$null)
Write-Host "Celular: $serial $modelo" -ForegroundColor Cyan

if (-not $SinCompilar) {
    & (Join-Path $PSScriptRoot 'compilar.ps1')
    if (-not $?) { throw 'No se instaló porque la compilación falló.' }
}
$apk = Get-ApkDebug

$instalada = (& $adb -s $serial shell pm list packages $Global:PaqueteApp) -match [regex]::Escape("package:$Global:PaqueteApp")
if ($instalada) { Write-Host 'La app ya está instalada: se actualizará conservando sus datos.' }
else { Write-Host 'Primera instalación en este celular.' }

Write-Host 'Instalando...' -ForegroundColor Cyan
$salida = & $adb -s $serial install -r $apk 2>&1
$salida | ForEach-Object { Write-Host "  $_" }
if (($salida -join "`n") -notmatch 'Success') {
    if (($salida -join "`n") -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE') {
        throw ('La app instalada está firmada con otra clave. NO se desinstaló para no borrar sus datos. ' +
            'Si se acepta perder los datos locales, desinstálala manualmente y repite.')
    }
    throw 'La instalación falló.'
}

& $adb -s $serial shell monkey -p $Global:PaqueteApp -c android.intent.category.LAUNCHER 1 | Out-Null
Write-Host 'GP Rutas instalada y abierta.' -ForegroundColor Green
