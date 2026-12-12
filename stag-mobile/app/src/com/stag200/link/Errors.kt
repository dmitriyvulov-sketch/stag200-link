package com.stag200.link

/** Превращает технический текст ошибки Bluetooth/USB в понятное описание. */
object Errors {
    fun describe(raw: String?): String {
        val s = (raw ?: "").lowercase()
        return when {
            s.contains("read failed") || s.contains("socket might closed") || s.contains("read ret") ->
                "Связь с адаптером потеряна. Проверьте зажигание и питание, затем подключитесь снова"
            s.contains("connection reset") || s.contains("broken pipe") || s.contains("socket closed") ->
                "Соединение сброшено. Подключитесь заново"
            s.contains("service discovery") || s.contains("sdp") || s.contains("uuid") ->
                "Адаптер не отвечает. Убедитесь, что он включён и сопряжён с телефоном"
            s.contains("permission") || s.contains("not allowed") || s.contains("eacces") ->
                "Нет разрешения на Bluetooth. Разрешите доступ в настройках приложения"
            s.contains("disabled") || s.contains("not enabled") || s.contains("turn on") ->
                "Bluetooth выключен. Включите Bluetooth на телефоне"
            s.contains("timeout") || s.contains("timed out") ->
                "Адаптер не отвечает (тайм-аут). Проверьте питание и подключитесь снова"
            s.contains("busy") || s.contains("in use") ->
                "Порт занят другим приложением. Закройте его и повторите"
            s.contains("no such device") || s.contains("not found") || s.contains("no device") ->
                "Устройство не найдено. Проверьте кабель/адаптер и повторите"
            s.contains("refused") ->
                "Адаптер отклонил подключение. Выключите и включите зажигание, затем повторите"
            else ->
                "Не удалось связаться с адаптером. Проверьте зажигание и питание, затем подключитесь снова"
        }
    }
}
