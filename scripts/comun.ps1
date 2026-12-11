# Funciones compartidas por compilar.ps1, actualizar.ps1 y logs.ps1.
# Compatible con Windows PowerShell 5.1.

$ErrorActionPreference = 'Stop'
$Global:RaizProyecto = Split-Path -Parent $PSScriptRoot
$Global:PaqueteApp = 'com.grupopecuario.gpscamiones'
$Global:Adb = $null

function Get-SdkAndroid {
    $candidatos = @()
    $local = Join-Path $Global:RaizProyecto 'local.properties'
    if (Test-Path $local) {
        $linea = Get-Content $local | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($linea) { $candidatos += ($linea -replace '^sdk\.dir=', '' -replace '\\\\', '\' -replace '\\:', ':') }
    }
    if ($env:ANDROID_HOME) { $candidatos += $env:ANDROID_HOME }
    if ($env:ANDROID_SDK_ROOT) { $candidatos += $env:ANDROID_SDK_ROOT }
    $candidatos += (Join-Path $env:LOCALAPPDATA 'Android\Sdk')
    foreach ($c in $candidatos) { if ($c -and (Test-Path $c)) { return $c } }
    return $null
}

function Get-Adb {
    $sdk = Get-SdkAndroid
    if ($sdk) {
        $ruta = Join-Path $sdk 'platform-tools\adb.exe'
        if (Test-Path $ruta) { $Global:Adb = $ruta; return $ruta }
    }
    $enPath = Get-Command adb -ErrorAction SilentlyContinue
    if ($enPath) { $Global:Adb = $enPath.Source; return $enPath.Source }
    throw 'No se encontró adb. Instala "Android SDK Platform-Tools" desde Android Studio.'
}

# Ejecuta adb sin que sus mensajes informativos en stderr detengan el script (PowerShell 5.1).
function Invoke-Adb {
    if (-not $Global:Adb) { Get-Adb | Out-Null }
    $anterior = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        return (& $Global:Adb @args 2>&1 | ForEach-Object { "$_" })
    } finally {
        $ErrorActionPreference = $anterior
    }
}

function Set-JavaHome {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { return }
    $jbr = 'C:\Program Files\Android\Android Studio\jbr'
    if (Test-Path (Join-Path $jbr 'bin\java.exe')) {
        $env:JAVA_HOME = $jbr
        return
    }
    if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
        throw 'No se encontró Java. Instala Android Studio o define JAVA_HOME.'
    }
}

# Devuelve el serial del único celular autorizado, o el elegido con -Serial.
function Select-Dispositivo([string]$Serial) {
    $dispositivos = @()
    foreach ($l in (Invoke-Adb devices)) {
        if ($l -notmatch "`t") { continue }
        $partes = $l -split '\s+'
        $dispositivos += [pscustomobject]@{ Serial = $partes[0]; Estado = $partes[1] }
    }
    if ($dispositivos.Count -eq 0) {
        throw 'No hay celulares conectados. Conecta el celular por USB y activa la Depuración USB.'
    }
    foreach ($d in ($dispositivos | Where-Object { $_.Estado -eq 'unauthorized' })) {
        Write-Warning "El celular $($d.Serial) no autorizó esta PC: acepta el aviso 'Permitir depuración USB' en su pantalla."
    }
    $listos = @($dispositivos | Where-Object { $_.Estado -eq 'device' })
    if ($Serial) {
        if (-not ($listos | Where-Object { $_.Serial -eq $Serial })) {
            throw "El celular $Serial no está conectado o no está autorizado."
        }
        return $Serial
    }
    if ($listos.Count -eq 0) { throw 'Ningún celular conectado está autorizado para depuración USB.' }
    if ($listos.Count -eq 1) { return $listos[0].Serial }

    Write-Host 'Hay varios celulares conectados:' -ForegroundColor Yellow
    for ($i = 0; $i -lt $listos.Count; $i++) {
        $modelo = Invoke-Adb -s $listos[$i].Serial shell getprop ro.product.model
        Write-Host ("  [{0}] {1}  {2}" -f ($i + 1), $listos[$i].Serial, $modelo)
    }
    $opcion = Read-Host 'Número del celular (o ejecuta el script con -Serial <serial>)'
    $n = 0
    if (-not [int]::TryParse($opcion, [ref]$n) -or $n -lt 1 -or $n -gt $listos.Count) { throw 'Opción no válida.' }
    return $listos[$n - 1].Serial
}

function Get-ApkDebug {
    $apk = Join-Path $Global:RaizProyecto 'app\build\outputs\apk\debug\app-debug.apk'
    if (-not (Test-Path $apk)) { throw "No se encontró el APK en $apk. Ejecuta compilar.ps1." }
    return $apk
}
