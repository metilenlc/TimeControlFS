# Changelog / История изменений

All notable changes to Time Control FS are documented in this file.

Все существенные изменения Time Control FS документируются в этом файле.

## [1.0.0]

### Русский

Первый стабильный релиз Time Control FS.

#### Функциональность

- Прибавление системного времени Android на интервал от 1 минуты до 24 часов 59 минут.
- Три независимых регулятора часов и минут.
- Управление регуляторами нажатием, удержанием и свайпами.
- Повторное применение выбранного интервала.
- Отображение системного времени, даты и общего накопленного сдвига.
- Управление автоматическим определением времени.
- Восстановление времени с обнулением общего сдвига и регуляторов.
- Сохранение состояния между запусками приложения.
- Поддержка разделённого экрана.
- Оптимизация интерфейса для совместного использования с Fallout Shelter.
- Журнал диагностики.
- Раздел «О программе» с информацией о разработчике.

#### Безопасность и стабильность

- Выполнение привилегированных операций через Shizuku без root-доступа.
- Типизированный интерфейс AIDL с ограниченным набором разрешённых операций.
- Исключение механизма выполнения произвольных shell-команд.
- Проверка параметров изменения времени.
- Обработка потери соединения с Shizuku и восстановление подключения.
- Обработка ошибок привилегированных операций.
- Предупреждение при неподтверждённом результате изменения времени.
- Подтверждение включения автоматического времени перед обнулением общего сдвига.
- Устранение ошибки запуска release-сборки путём отключения оптимизации R8.

#### Совместимость и тестирование

- Минимальная версия Android: 11 (API 30).
- Target SDK: 37.
- Shizuku API: 13.1.5.
- Практическое тестирование на OnePlus 15 под управлением Android 17.
- Успешное функциональное тестирование подписанной release-сборки.

#### Документация

- Полная документация на русском и английском языках.
- Инструкции по установке, использованию и сборке из исходников.
- Скриншоты главного экрана и режима разделённого экрана.
- Описание известных ограничений и мер предосторожности.

---

### English

The first stable release of Time Control FS.

#### Features

- Advance Android system time by intervals ranging from 1 minute to 24 hours and 59 minutes.
- Three independent hour and minute controls.
- Tap, press-and-hold, and swipe control gestures.
- Repeated application of the selected interval.
- Display of system time, date, and cumulative time offset.
- Automatic time detection control.
- Time restoration with cumulative offset and interval control reset.
- Persistent application state between launches.
- Android split-screen support.
- Interface optimized for use alongside Fallout Shelter.
- Diagnostic log.
- About dialog with developer information.

#### Security and Stability

- Privileged operations through Shizuku without root access.
- Typed AIDL interface with a restricted set of permitted operations.
- Removal of arbitrary shell command execution.
- Time adjustment parameter validation.
- Shizuku connection loss handling and reconnection.
- Privileged operation error handling.
- Warnings when the outcome of a time adjustment is unconfirmed.
- Confirmation of automatic time detection before resetting the cumulative offset.
- Release startup crash resolved by disabling R8 optimization.

#### Compatibility and Testing

- Minimum Android version: 11 (API 30).
- Target SDK: 37.
- Shizuku API: 13.1.5.
- Practical testing on OnePlus 15 running Android 17.
- Successful functional testing of the signed release build.

#### Documentation

- Complete Russian and English documentation.
- Installation, usage, and source build instructions.
- Main screen and split-screen screenshots.
- Known limitations and safety precautions.
