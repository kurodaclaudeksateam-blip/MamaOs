# MamaOS - Optimizador por ADB (Windows PowerShell)
# Requisitos: platform-tools (adb) en el PATH y el teléfono con "Depuración USB" o "Depuración inalámbrica" activa.
#   1. Ajustes > Acerca del teléfono > tocar 7 veces "Número de compilación"  (activa Opciones de desarrollador)
#   2. Ajustes > Sistema > Opciones de desarrollador > Depuración USB (o inalámbrica: adb pair IP:PUERTO, adb connect IP:PUERTO)
#   3. Instalar MamaOS:  adb install app-debug.apk
#   4. Ejecutar:  powershell -ExecutionPolicy Bypass -File tools\optimizar.ps1
param([switch]$SinDeviceOwner, [switch]$SinBloatware)

$ErrorActionPreference = "Continue"
$PKG = "com.mamaos"
function Run($cmd) { Write-Host "> adb $cmd" -ForegroundColor Cyan; & adb @($cmd -split ' ') }

Write-Host "== Dispositivo ==" -ForegroundColor Yellow
adb devices
adb shell getprop ro.product.model

Write-Host "== Permisos especiales para MamaOS ==" -ForegroundColor Yellow
Run "shell pm grant $PKG android.permission.WRITE_SECURE_SETTINGS"
Run "shell appops set $PKG WRITE_SETTINGS allow"
Run "shell appops set $PKG RUN_ANY_IN_BACKGROUND allow"
Run "shell dumpsys deviceidle whitelist +$PKG"
Run "shell pm grant $PKG android.permission.ACCESS_FINE_LOCATION"
Run "shell pm grant $PKG android.permission.ACCESS_BACKGROUND_LOCATION"
Run "shell pm grant $PKG android.permission.POST_NOTIFICATIONS"
Run "shell pm grant $PKG android.permission.CALL_PHONE"
Run "shell appops set $PKG USE_FULL_SCREEN_INTENT allow"

Write-Host "== Velocidad y legibilidad ==" -ForegroundColor Yellow
Run "shell settings put global window_animation_scale 0.5"
Run "shell settings put global transition_animation_scale 0.5"
Run "shell settings put global animator_duration_scale 0.5"
Run "shell settings put system font_scale 1.3"
Run "shell settings put system screen_off_timeout 300000"
Run "shell settings put secure high_text_contrast_enabled 1"
Run "shell settings put global wifi_scan_always_enabled 0"

if (-not $SinBloatware) {
  Write-Host "== Desactivar apps innecesarias (reversible) ==" -ForegroundColor Yellow
  # Solo se desactivan para el usuario 0; para restaurar: adb shell cmd package install-existing <paquete>
  $bloat = @(
    "com.facebook.appmanager","com.facebook.services","com.facebook.system",
    "com.samsung.android.bixby.agent","com.samsung.android.app.spage","com.samsung.android.game.gamehome",
    "com.miui.analytics","com.miui.msa.global","com.xiaomi.mipicks",
    "com.google.android.apps.tachyon","com.netflix.partner.activation",
    "com.motorola.demo","com.huawei.himovie.overseas"
  )
  $installed = adb shell pm list packages | ForEach-Object { $_ -replace '^package:','' }
  foreach ($p in $bloat) { if ($installed -contains $p) { Run "shell pm disable-user --user 0 $p" } }
  Run "shell pm trim-caches 4G"
}

if (-not $SinDeviceOwner) {
  Write-Host "== Protección: bloquear instalaciones sin aprobación de Control ==" -ForegroundColor Yellow
  Write-Host "Requiere que NO haya cuentas en el teléfono (Ajustes > Cuentas: quitar Google/Samsung temporalmente)."
  Run "shell dpm set-device-owner $PKG/.senior.MamaDeviceAdmin"
  Write-Host "Si falló por 'already has accounts', quita las cuentas, repite y luego vuelve a agregarlas."
}

Write-Host "== Pantalla de inicio ==" -ForegroundColor Yellow
Run "shell pm enable $PKG/$PKG.HomeAlias"
Run "shell cmd package set-home-activity $PKG/$PKG.HomeAlias"

Write-Host "Listo. Abre MamaOS > Ajustes > 'Aplicar optimizaciones ahora'." -ForegroundColor Green
