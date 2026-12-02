#!/bin/bash
# Собирает подписанный APK выпуска и публикует его в GitHub Releases.
set -e
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export JAVA_HOME="$(/usr/libexec/java_home -v 17 2>/dev/null || /usr/libexec/java_home)"
KEY="$HOME/.kirikana/release.jks"

command -v gh >/dev/null || { echo "Нужен GitHub CLI: brew install gh && gh auth login"; exit 1; }
gh auth status >/dev/null 2>&1 || { echo "Войдите в GitHub: gh auth login"; exit 1; }

VERSION=$(sed -n "s/.*versionName '\(.*\)'.*/\1/p" android/app/build.gradle)
TAG="v$VERSION"
if gh release view "$TAG" >/dev/null 2>&1; then
  echo "Выпуск $TAG уже есть. Поднимите versionCode и versionName в android/app/build.gradle."; exit 1
fi

if [ ! -f "$KEY" ]; then
  echo "Создаю ключ выпуска $KEY (один раз). Придумайте пароль и сохраните его и сам файл ключа в надёжном месте:"
  echo "без них нельзя будет выпустить обновление, которое встанет поверх."
  mkdir -p "$HOME/.kirikana" && chmod 700 "$HOME/.kirikana"
  read -rsp "Пароль для нового ключа (минимум 6 символов): " P1; echo
  read -rsp "Повторите пароль: " P2; echo
  [ "$P1" = "$P2" ] || { echo "Пароли не совпали"; exit 1; }
  keytool -genkeypair -keystore "$KEY" -alias kirikana -keyalg RSA -keysize 4096 -validity 36500 \
    -storepass "$P1" -keypass "$P1" -dname "CN=KiriKana, O=mrcslabs"
  security add-generic-password -U -a "$USER" -s kirikana-release -w "$P1"
  echo "Пароль сохранён в Связке ключей (запись «kirikana-release»)."
  export KIRIKANA_KEY_PASSWORD="$P1"
else
  KIRIKANA_KEY_PASSWORD=$(security find-generic-password -a "$USER" -s kirikana-release -w 2>/dev/null || true)
  if [ -z "$KIRIKANA_KEY_PASSWORD" ]; then
    read -rsp "Пароль ключа выпуска: " KIRIKANA_KEY_PASSWORD; echo
    security add-generic-password -U -a "$USER" -s kirikana-release -w "$KIRIKANA_KEY_PASSWORD"
    echo "Пароль сохранён в Связке ключей, больше вводить не нужно."
  fi
  export KIRIKANA_KEY_PASSWORD
fi

(cd android && ./gradlew -q :app:assembleRelease)
APK="android/app/build/outputs/apk/release/KiriKana-$VERSION.apk"
cp android/app/build/outputs/apk/release/app-release.apk "$APK"

gh release create "$TAG" "$APK" --title "КириКана $VERSION" --notes "Установка: скачайте KiriKana-$VERSION.apk на телефон Android, установите (разрешите установку из этого источника), откройте приложение «КириКана» и нажмите «Включить» и «Выбрать»."
echo "Готово. Постоянная ссылка на последнюю версию:"
echo "https://github.com/$(gh repo view --json nameWithOwner -q .nameWithOwner)/releases/latest"
