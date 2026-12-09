#!/usr/bin/env bash
# MamaOS - Optimizador por ADB (Linux/macOS). Ver tools/optimizar.ps1 para instrucciones.
set -u
PKG=com.mamaos
run() { echo "> adb $*"; adb "$@"; }
adb devices
run shell pm grant $PKG android.permission.WRITE_SECURE_SETTINGS
run shell appops set $PKG WRITE_SETTINGS allow
run shell appops set $PKG RUN_ANY_IN_BACKGROUND allow
run shell dumpsys deviceidle whitelist +$PKG
run shell pm grant $PKG android.permission.ACCESS_FINE_LOCATION
run shell pm grant $PKG android.permission.ACCESS_BACKGROUND_LOCATION
run shell appops set $PKG USE_FULL_SCREEN_INTENT allow
run shell settings put global window_animation_scale 0.5
run shell settings put global transition_animation_scale 0.5
run shell settings put global animator_duration_scale 0.5
run shell settings put system font_scale 1.3
run shell settings put system screen_off_timeout 300000
run shell settings put secure high_text_contrast_enabled 1
[ "${1:-}" = "--sin-device-owner" ] || run shell dpm set-device-owner $PKG/.senior.MamaDeviceAdmin
run shell pm enable $PKG/$PKG.HomeAlias
run shell cmd package set-home-activity $PKG/$PKG.HomeAlias
echo "Listo."
