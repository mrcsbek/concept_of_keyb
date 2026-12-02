#!/bin/bash
# Собирает КириКану и ставит на телефон, подключённый по USB.
set -e
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export JAVA_HOME="$(/usr/libexec/java_home -v 17 2>/dev/null || /usr/libexec/java_home)"
cd "$(dirname "$0")/android"
./gradlew -q :app:assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk ../KiriKana.apk
echo "APK: ~/KiriKana/KiriKana.apk"
A="$ANDROID_HOME/platform-tools/adb"
if "$A" get-state >/dev/null 2>&1; then
  if ! "$A" install -r ../KiriKana.apk; then
    echo "Старая версия подписана другим ключом: удаляю её и ставлю заново"
    "$A" uninstall com.mrcslabs.kirikana >/dev/null || true
    "$A" install ../KiriKana.apk
  fi
  "$A" shell ime enable com.mrcslabs.kirikana/.KeyboardService
  "$A" shell ime set com.mrcslabs.kirikana/.KeyboardService
  echo "Готово: КириКана установлена и выбрана"
else
  echo "Телефон не виден по USB — открываю папку с APK"
  open -R ../KiriKana.apk
fi
