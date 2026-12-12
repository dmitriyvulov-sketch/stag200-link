package com.stag200.link

import android.content.Context

/**
 * Локализация интерфейса: русский / английский.
 *
 * Выбор языка сохраняется в SharedPreferences("stag") ключ "lang".
 * Использование: Str.s("Давление газа") → "Gas pressure" (если выбран English).
 * Если перевода нет — возвращается исходная строка (русская).
 */
object Str {

    private var english = false

    /** Вызвать один раз при старте экрана: lang = "en" | "ru". */
    fun init(context: Context) {
        val lang = context.getSharedPreferences("stag", Context.MODE_PRIVATE)
            .getString("lang", "ru")
        english = lang == "en"
    }

    fun isEnglish(): Boolean = english

    /** Переводстроки (или исходная строка, если перевода нет). */
    fun s(ru: String): String = if (!english) ru else MAP[ru] ?: ru

    /** Формат с переводом: Str.f("%d об/мин", 850). */
    fun f(ru: String, vararg args: Any): String = String.format(s(ru), *args)

    private val MAP: Map<String, String> = mapOf(
        // ── главный экран
        "Давление газа" to "Gas pressure",
        "Давление (MAP)" to "Pressure (MAP)",
        "MAP (кПа)" to "MAP (kPa)",
        "Темп. газа" to "Gas temp.",
        "Темп. газа (°C)" to "Gas temp. (°C)",
        "Темп. редуктора" to "Reducer temp.",
        "Темп. редуктора (°C)" to "Reducer temp. (°C)",
        "Напряжение" to "Voltage",
        "Напряжение (В)" to "Voltage (V)",
        "Обороты" to "RPM",
        "0 об/мин" to "0 rpm",
        "об/мин" to "rpm",
        "Бензин" to "Petrol",
        "Бензин…" to "Petrol…",
        "Газ" to "Gas",
        "Газ…" to "Gas…",
        "бензин" to "petrol",
        "газ" to "gas",
        "Подключить" to "Connect",
        "Подключено" to "Connected",
        "не подключено" to "not connected",
        "Нет соединения" to "No connection",
        "Обновить" to "Refresh",
        "Ошибки ГБО: нет" to "LPG errors: none",
        "Ошибки ГБО: —" to "LPG errors: —",
        "Ошибки ГБО" to "LPG errors",
        "Сообщения ЭБУ: —" to "ECU messages: —",
        "Сообщения ЭБУ:" to "ECU messages:",
        "Ошибки и как их устранить" to "Errors and how to fix them",

        // ── статусы подключения
        "Связь с адаптером потеряна" to "Connection to adapter lost",
        "Адаптер не отвечает" to "Adapter not responding",
        "Адаптер не найден (USB)" to "Adapter not found (USB)",
        "Адаптер отключился (например, при выключении зажигания). Включите зажигание и подключитесь снова." to
                "Adapter disconnected (e.g. ignition turned off). Turn the ignition on and connect again.",
        "Соединение сброшено" to "Connection reset",
        "Порт занят" to "Port busy",
        "Bluetooth выключен" to "Bluetooth is off",
        "Bluetooth в телефоне не найден" to "Bluetooth not found on the phone",
        "Включите Bluetooth и повторите" to "Turn Bluetooth on and try again",
        "Включите Bluetooth на телефоне." to "Turn Bluetooth on your phone on.",
        "Нет разрешения на Bluetooth" to "No Bluetooth permission",
        "Разрешите доступ к «Устройствам поблизости» в настройках приложения." to
                "Allow \"Nearby devices\" access in the app settings.",
        "Закройте другие приложения, которые могут использовать Bluetooth/USB, и повторите." to
                "Close other apps that may use Bluetooth/USB and try again.",
        "Проверьте питание адаптера и что он сопряжён с телефоном (Настройки телефона → Bluetooth), затем переподключите." to
                "Check the adapter power and that it is paired with the phone (Phone settings → Bluetooth), then reconnect.",
        "Проверьте, что включено зажигание и адаптер BLU2P5 подключён к разъёму ГБО. Поднесите телефон ближе и нажмите «Подключить» ещё раз." to
                "Make sure the ignition is ON and the BLU2P5 adapter is plugged into the LPG connector. Move the phone closer and press Connect again.",
        "ЭБУ должен быть под питанием (зажигание включено). Проверьте, что адаптер подключён к диагностическому разъёму контроллера." to
                "The ECU must be powered (ignition ON). Check that the adapter is plugged into the controller diagnostic socket.",
        "Сначала подключитесь к адаптеру (BT/USB)" to "Connect to the adapter first (BT/USB)",
        "Нет спаренных устройств — выберите в настройках (⚙)" to "No paired devices — choose one in settings (⚙)",
        "Нет спаренных устройств: спарьте адаптер STAG в настройках Bluetooth" to
                "No paired devices: pair the STAG adapter in Bluetooth settings",

        // ── настройки
        "Настройки" to "Settings",
        "Способ подключения" to "Connection type",
        "Способ подключения:" to "Connection type:",
        "Выберите адаптер STAG" to "Select the STAG adapter",
        "Bluetooth (адаптер BLU2P5)" to "Bluetooth (BLU2P5 adapter)",
        "USB (кабель OTG)" to "USB (OTG cable)",
        "TCP (эмулятор)" to "TCP (emulator)",
        "TCP (эмулятор, тест)" to "TCP (emulator, test)",
        "TCP-зеркало 127.0.0.1:20002 (только приём)" to "TCP mirror 127.0.0.1:20002 (receive only)",
        "USB-устройство" to "USB device",
        "USB-устройство не найдено (нужен OTG + CH340/FTDI/CP210x)" to "USB device not found (OTG + CH340/FTDI/CP210x required)",
        "USB-устройство не найдено (нужен OTG-кабель + CH340/FTDI/CP210x)" to
                "USB device not found (OTG cable + CH340/FTDI/CP210x required)",
        "Проверьте OTG-кабель и подключение к разъёму диагностики ГБО. Попробуйте другой кабель/чип (CH340, FTDI, CP210x)." to
                "Check the OTG cable and the connection to the LPG diagnostic socket. Try another cable/chip (CH340, FTDI, CP210x).",
        "Как подключиться?" to "How to connect?",
        "О программе" to "About",
        "Карта топлива" to "Fuel map",
        "Карта топлива (MAP × время впрыска)" to "Fuel map (MAP × injection time)",
        "выше синей — смесь богатая, ниже — бедная" to "above the blue curve — rich mixture, below — lean",
        "синий — бензин (P1–P4) · зелёный — газ (G1–G4)" to "blue — petrol (P1–P4) · green — gas (G1–G4)",

        // ── журнал
        "Журнал обмена (отладка)" to "Exchange log (debug)",
        "ЖУРНАЛ ОБМЕНА" to "EXCHANGE LOG",
        "Очистить" to "Clear",
        "Копия" to "Copy",
        "Отправить журнал" to "Send log",
        "Отпр." to "Send",
        "Позже" to "Later",
        "Понятно" to "OK",
        "Закрыть" to "Close",
        "Отмена" to "Cancel",
        "ОК" to "OK",
        "Новый" to "New",
        "Послать" to "Send",
        "Скан" to "Scan",
        "кадр HEX, напр. 84 00 00 03 40 00" to "HEX frame, e.g. 84 00 00 03 40 00",
        "Не понял HEX:" to "Invalid HEX:",
        "лог скопирован в буфер" to "log copied to clipboard",
        "журнал очищен" to "log cleared",
        "журнал пуст" to "log is empty",
        "приложение закрыто" to "app closed",
        "остановлено" to "stopped",
        "скан завершён" to "scan finished",
        "нет связи с ЭБУ" to "no ECU connection",
        "переключение уже выполняется…" to "switch already in progress…",
        "не удалось отправить команду переключения" to "failed to send the switch command",
        "запрос доступа к USB…" to "requesting USB access…",
        "разрешение на USB не получено" to "USB permission not granted",
        "выбран USB — ищем устройство…" to "USB selected — searching for device…",
        "выбран USB — подключаюсь…" to "USB selected — connecting…",
        "способ подключения можно выбрать в ⚙" to "connection type can be changed in ⚙",
        "Нет данных (0 об/мин, «—»)" to "No data (0 rpm, \"—\")",

        // ── журнал: префиксы событий
        "→ автоподключение" to "→ auto-connect",
        "→ запрос ошибок и сообщений ЭБУ" to "→ requesting ECU errors and messages",
        "→ опрос STAG-200: монитор 0x14, ошибки 0x40" to "→ polling STAG-200: monitor 0x14, errors 0x40",
        "→ переключение на " to "→ switching to ",
        "→ скан команд 0x00…0x1F (по 150 мс)" to "→ scanning commands 0x00…0x1F (150 ms each)",
        "Отпечаток привязан к ключу, которым подписана сборка." to
                "The fingerprint is tied to the key the build is signed with.",
        "Отпечаток подписи (SHA-256):" to "Signature fingerprint (SHA-256):"
    )
}
