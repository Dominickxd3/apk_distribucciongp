# Muestra en vivo los registros relevantes de GP Rutas (GPS, paradas, alertas, sincronización).
# Uso:  .\logs.ps1                  solo la app, desde ahora
#       .\logs.ps1 -Serial XXXX      elegir celular
#       .\logs.ps1 -Todo             incluir avisos de Android (permisos, servicios)
param(
    [string]$Serial,
    [switch]$Todo
)

. (Join-Path $PSScriptRoot 'scripts\comun.ps1')
Get-Adb | Out-Null
$serial = Select-Dispositivo $Serial

$appPid = Invoke-Adb -s $serial shell pidof $Global:PaqueteApp
if ($appPid) { Write-Host "Proceso de la app: $appPid" -ForegroundColor Cyan }
else { Write-Warning 'La app no está en ejecución; se mostrarán sus registros cuando arranque.' }

$filtro = @('GPSCamiones:V', 'GPRutas:V', 'AndroidRuntime:E')
if ($Todo) { $filtro += @('ActivityManager:W', 'PackageManager:W', 'LocationManagerService:W') }
$filtro += '*:S'
Write-Host 'Mostrando registros (Ctrl+C para salir)...' -ForegroundColor Cyan
$ErrorActionPreference = 'Continue'
& $Global:Adb -s $serial logcat -v time -T 1 @filtro
