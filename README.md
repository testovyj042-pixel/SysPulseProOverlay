# SysPulse Pro Overlay

Плавающий системный монитор поверх всех окон для Android 8.0+ (API 26+).
Показывает FPS, загрузку CPU по ядрам и частоты, GPU, температуру SoC и батареи, ток и мощность батареи, RAM и сеть.
Интерфейс на Jetpack Compose и Material Design 3.

## Режимы телеметрии

| Режим | Что нужно | Что доступно |
|---|---|---|
| 🟢 Root / KernelSU / Magisk | Root через `su` | Полная телеметрия: `/proc/stat`, cpufreq, GPU (Adreno `kgsl`, Mali), термозоны, FPS через SurfaceFlinger |
| 🔵 Shizuku | Приложение Shizuku запущено, выдано разрешение | Те же данные через `dumpsys` и `top -n 1` без root |
| 🟡 Обычный | Ничего | RAM, батарея, ток, мощность, сеть, FPS приложения (Choreographer) |

Привилегированная shell-сессия открывается один раз и переиспользуется. Каждый опрос (по умолчанию каждые 750 мс) отправляет один пакетный скрипт `app/src/main/assets/telemetry.sh`. У каждого вызова есть таймаут. При зависании процесс закрывается, и приложение переходит в обычный режим.

## Структура

```
app/src/main/java/com/syspulse/pro/
├── SysPulseApp.kt            Application: создаёт сервисы и запускает опрос
├── core/                     Модели, настройки оверлея (SharedPreferences)
├── telemetry/
│   ├── TelemetryProvider.kt  Выбор движка, цикл опроса, история значений
│   ├── PersistentShell.kt    Постоянная su/Shizuku-сессия с таймаутами
│   ├── Parsers.kt            Парсеры /proc/stat, cpufreq, GPU, FPS, top
│   ├── SystemReader.kt       RAM, батарея, сеть, FpsCounter (Choreographer)
│   └── ShizukuManager.kt     Разрешения и binder Shizuku
├── service/
│   ├── OverlayService.kt     Foreground-сервис и окно TYPE_APPLICATION_OVERLAY
│   └── OverlayLifecycleOwner.kt  Lifecycle/ViewModel/SavedState для ComposeView
├── tile/MonitorTileService.kt    Плитка в шторке (быстрое включение)
└── ui/
    ├── MainActivity.kt, MainScreen.kt  Главный экран
    ├── OverlayContent.kt     Содержимое плавающего окна
    ├── Charts.kt             Графики на Canvas
    ├── Format.kt             Форматирование метрик
    └── theme/Theme.kt        Material 3, динамические цвета на Android 12+
```

## Возможности

- Переключатель «Запустить плавающий монитор» с проверкой `SYSTEM_ALERT_WINDOW`.
- Метрики оверлея: FPS, CPU % + МГц, GPU %, темп SoC/батареи, RAM, ток (мА/Вт), сеть (↓/↑).
- Стиль: компактная строка для угла экрана или расширенная карточка с мини-графиками.
- Прозрачность фона 10–100 %, размер шрифта 8–20 sp.
- Сквозное нажатие (`FLAG_NOT_TOUCHABLE`), чтобы оверлей не мешал нажимать кнопки в играх. Перетаскивание работает только при выключенной опции.
- Позиция оверлея сохраняется между запусками.
- Плитка Quick Settings для включения и выключения монитора во время игры.

## Сборка

### На GitHub (рекомендуется)

1. Создайте репозиторий и загрузите содержимое архива.
2. Загрузите `SysPulseProOverlay.zip` в корень репозитория (ветка `main`).
3. Workflow `unpack.yml` распакует архив в корень, удалит zip, сделает `gradlew` исполняемым, закоммитит изменения и запустит сборку.
4. Workflow `build.yml` соберёт `app-debug.apk` и опубликует его в **Releases** с тегом `v1.0.<номер запуска>` как `SysPulseProOverlay-v1.0.<номер запуска>.apk`.

Ручной запуск доступен через вкладку **Actions** (`workflow_dispatch`).

### Локально

Нужны JDK 17 и Android SDK (platform 35).

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Установка и настройка

1. Установите APK и откройте приложение.
2. Для режима Root нажмите **«Запросить Root (su)»** и подтвердите запрос в KernelSU или Magisk.
3. Для режима Shizuku запустите сервис Shizuku, нажмите **«Выдать Shizuku»** и разрешите доступ. Приложение подключится автоматически.
4. Нажмите переключатель монитора и выдайте разрешение «Поверх других окон», если оно запрошено.
5. Чтобы включать монитор из шторки, добавьте плитку **SysPulse** в быстрые настройки.

## Ограничения

- Без root Android не отдаёт приложениям `/proc/stat` и sysfs. Поэтому загрузка по ядрам и частоты без root недоступны.
- FPS в обычном режиме считает кадры самого приложения мониторинга, а не игры. Системный FPS по всем окнам доступен только в режимах Root и Shizuku через SurfaceFlinger.
- Пути sysfs (`kgsl`, `mali0`, `thermal_zone`) различаются между SoC и прошивками. Отсутствующие значения показываются как «—».
- Чтение с `su` и `dumpsys` может зависеть от прошивки и политики SELinux.

## Лицензия

Проект предоставляется как пример. Shizuku распространяется по его собственной лицензии.
