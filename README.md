# Muffle SCADA (Android)

Клиент для муфельной печи на ESP32 (проект `muffle_furnace`).

## Скачать APK

Готовые сборки — во вкладке [Releases](../../releases): файл **MuffleScada.apk**.

На планшете разрешите установку из неизвестных источников, откройте APK → Установить.  
Подробнее: `INSTALL_RU.txt`.

## Возможности

- Подключение к SoftAP `muffle_wifi` (по умолчанию `http://192.168.4.1`)
- Онлайн-температура и уставка
- START / PAUSE / STOP
- Выбор программы 1–99
- Живой график (факт + уставка)
- Голосовые оповещения (Android TTS)

Веб на ESP32 не меняется — приложение использует те же API:
`/api/status`, `/api/command`.

## Сборка

**Android Studio:** откройте папку `muffle_scada` → Sync → Run ▶ `app`.

**Из командной строки** (JDK из Android Studio):

```bat
set JAVA_HOME=C:\Program Files\Android\Android Studio\jbr
gradlew.bat assembleDebug
```

Готовый APK: `app\build\outputs\apk\debug\app-debug.apk`  
(копия: `muffle-scada-debug.apk` в корне проекта)

## Использование

1. На планшете подключитесь к Wi‑Fi **muffle_wifi**.
2. Запустите **Muffle SCADA**.
3. Если IP не `192.168.4.1` — укажите его в поле «IP печи».

## Требования

- Android 8.0+ (API 26)
- JDK 17 (идёт с Android Studio)
