package com.stag200.link

/**
 * Протокол STAG-200 GoFast (вскрыт по записи обмена приложения Stag 200 Easy).
 *
 * Кадр (оба направления):
 *   <старт> 00 00 <len> <cmd> <данные…> <cks>
 *   len = cmd+данные+cks, cks = сумма предыдущих байт & 0xFF.
 *
 * Стартовый байт сессии НЕ фиксирован: при подключении приложение шлёт приветствие
 *    AC 00 00 04 00 00 <S> <cks>
 * и дальше весь обмен идёт со стартовым байтом <S> (ЭБУ его возвращает в ответах).
 * Поэтому START — переменная, устанавливается после рукопожатия.
 */
object StagFrame {

    var START = 0x84

    /** Приветствие: выбирает байт сессии S и возвращает кадр приветствия. */
    fun greeting(session: Int): ByteArray {
        val s = session and 0xFF
        val out = byteArrayOf(0xAC.toByte(), 0, 0, 0x04, 0x00, 0x00, s.toByte(), 0)
        var sum = 0
        for (i in 0 until out.size - 1) sum += out[i].toInt() and 0xFF
        out[out.size - 1] = (sum and 0xFF).toByte()
        return out
    }

    fun build(cmd: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val len = data.size + 2
        val out = ByteArray(4 + len)
        out[0] = START.toByte()
        out[1] = 0
        out[2] = 0
        out[3] = len.toByte()
        out[4] = cmd.toByte()
        System.arraycopy(data, 0, out, 5, data.size)
        var sum = 0
        for (i in 0 until out.size - 1) sum += out[i].toInt() and 0xFF
        out[out.size - 1] = (sum and 0xFF).toByte()
        return out
    }

    fun fromHex(s: String): ByteArray {
        val clean = s.replace(Regex("[^0-9A-Fa-f]"), "")
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    /** Опрос живых параметров (то, что шлёт приложение ~10 раз/с). */
    fun monitor(): ByteArray =
        build(0x14, fromHex("10 78 CB 0F 0F 0F 01 20 04 C1 01 00 00 00 00 00 00"))

    /** Диагностический текст (ответ содержит ASCII: «Stack: …%» и т.п.). */
    fun diagnostics(): ByteArray =
        build(0x14, fromHex("10 80 24 00 00 00 00 00 00 00 00 00 00 00 00 80 00"))

    /** Число ошибок. */
    fun errors(): ByteArray = build(0x40, byteArrayOf(0x00))

    /** Пинг/echo. */
    fun ping(): ByteArray = build(0x34, byteArrayOf(0x05))

    /** Переключение газ/бензин (captured: 52 00 00 03 30 00 85). */
    fun switchFuel(): ByteArray = build(0x30, byteArrayOf(0x00))

    /**
     * Стартовая последовательность после рукопожатия (как делает Stag 200 Easy):
     * прошивка → параметры/калибровки (0x04) → карта (0x6A/0x49/0x23).
     * Без неё ЭБУ не отвечает на монитор 0x14.
     */
    fun startup(): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        out.add(build(0x52, byteArrayOf(0x00)))
        out.add(build(0x03, byteArrayOf(0x00)))
        out.add(build(0x49, byteArrayOf(0x0E.toByte())))
        out.add(build(0x04, byteArrayOf(0x00)))
        out.add(build(0x04, byteArrayOf(0x01)))
        out.add(build(0x04, fromHex("03 01 39 40 42 90 9E CD 39 41 A1 F8 CA 78 16 B5 51 79 A9 90 D2 40 0E 1D C9 31 51 08 1A E8 C6 C5 A1 29")))
        out.add(build(0x04, fromHex("04 01")))
        out.add(build(0x04, fromHex("05 01 39 D3 FF 8F FF ED D9 61 69 63 4F 3F 4F DD 09 71 99 F3 9F AF 9F CD 39 41 C9 83 6F DF 6F 3D 69 51 B4 CA 69 BA 7E B6 AE 42 A7 2B 22 97 4D E1 BE FA 9D 7F C3 F4 D9 B5 ED 6E 35 36 D6 F9 7A B9 01 3D")))
        out.add(build(0x4D, byteArrayOf(0x00)))
        out.add(build(0x16, fromHex("00 01")))
        out.add(build(0x33, fromHex("02 7B")))
        out.add(build(0x33, fromHex("03 7D")))
        for (i in 1..4) out.add(build(0x6A, byteArrayOf(i.toByte())))
        for (i in 1..10) out.add(build(0x49, byteArrayOf(i.toByte())))
        out.add(build(0x23, fromHex("01 FF")))
        return out
    }

    fun u16be(b: ByteArray, off: Int): Int =
        if (off + 1 < b.size) ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF) else 0

    fun u16le(b: ByteArray, off: Int): Int =
        if (off + 1 < b.size) (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) else 0

    fun hex(bytes: ByteArray, limit: Int = Int.MAX_VALUE): String {
        val n = minOf(bytes.size, limit)
        val sb = StringBuilder(n * 3)
        for (i in 0 until n) {
            val v = bytes[i].toInt() and 0xFF
            if (v < 16) sb.append('0')
            sb.append(Integer.toHexString(v).uppercase()).append(' ')
        }
        if (n < bytes.size) sb.append("…(+${bytes.size - n})")
        return sb.toString().trim()
    }

    /** Разбор живых параметров из ответа cmd 0x94 (len 84, 78 байт данных). */
    data class Live(
        val map: Int,         // MAP, 0.01 бар (25 = 0.25 бар)
        val gasPressure: Int, // давление газа, 0.01 бар (151 = 1.51 бар)
        val tGas: Int,        // температура газа, °C (байт 6)
        val tRed: Int,        // температура редуктора, °C (байт 8)
        val rpm: Int,         // об/мин, u16 BE на 9..10
        val volt: Int,        // мВ, u16 BE на 11..12
        val injPetrol: List<Int>, // времена впрыска бензина (смещения 19,23,27,31)
        val injGas: List<Int>,    // времена впрыска газа (смещения 51,55,59,63)
        val onGas: Boolean        // байт 75: 0 = бензин, 1 = газ
    )

    fun parseLive(data: ByteArray): Live {
        val injPetrol = (0 until 4).map { u16be(data, 19 + it * 4) }
        val injGas = (0 until 4).map { u16be(data, 51 + it * 4) }
        return Live(
            map = u16le(data, 2),
            gasPressure = u16le(data, 4),
            tGas = data[6].toInt() and 0xFF,
            tRed = data[8].toInt() and 0xFF,
            rpm = u16be(data, 9),
            volt = u16be(data, 11),
            injPetrol = injPetrol,
            injGas = injGas,
            onGas = data.size > 75 && (data[75].toInt() and 0xFF) == 0x01
        )
    }
}
