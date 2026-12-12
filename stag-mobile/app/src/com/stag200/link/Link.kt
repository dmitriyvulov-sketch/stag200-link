package com.stag200.link

import java.io.InputStream

/** Единый интерфейс канала к ЭБУ (Bluetooth SPP или USB-serial). */
interface Link {
    val connected: Boolean
    fun send(bytes: ByteArray): Boolean
    fun tick()
    fun disconnect(reason: String = "отключено")

    interface Callback {
        fun onState(text: String, connected: Boolean)
        fun onRx(bytes: ByteArray)
        fun onTx(bytes: ByteArray)
        fun onFrame(frame: ByteArray)
    }
}

/** Читает ровно [len] байт с таймаутом; false при ошибке/таймауте. */
fun readExactly(input: InputStream, buf: ByteArray, off: Int, len: Int, timeoutMs: Long): Boolean {
    var got = 0
    val deadline = System.currentTimeMillis() + timeoutMs
    while (got < len) {
        if (System.currentTimeMillis() >= deadline) return false
        val n = try { input.read(buf, off + got, len - got) } catch (e: Exception) { -1 }
        if (n <= 0) {
            Thread.sleep(10)
            continue
        }
        got += n
    }
    return true
}

/** Сборка кадров из потока байт: кадры начинаются с 0x84, len в байте [3]. */
class FrameAssembler(private val onFrame: (ByteArray) -> Unit) {
    private val acc = ArrayList<Byte>(4096)
    private var lastRxAt = 0L

    fun feed(chunk: ByteArray) {
        synchronized(acc) {
            for (b in chunk) acc.add(b)
            lastRxAt = System.currentTimeMillis()
            drain()
        }
    }

    fun tick() {
        synchronized(acc) {
            if (acc.isNotEmpty() && System.currentTimeMillis() - lastRxAt >= 60) {
                val raw = ByteArray(acc.size) { acc[it] }
                acc.clear()
                onFrame(raw)
            }
            drain()
        }
    }

    private fun drain() {
        while (true) {
            if (acc.isEmpty()) return
            if ((acc[0].toInt() and 0xFF) != StagFrame.START) {
                acc.removeAt(0)
                continue
            }
            if (acc.size < 4) return
            val len = acc[3].toInt() and 0xFF
            val total = 4 + len
            if (total < 6 || total > 1024) {
                acc.removeAt(0)
                continue
            }
            if (acc.size < total) return
            val frame = ByteArray(total) { acc[it] }
            repeat(total) { acc.removeAt(0) }
            onFrame(frame)
        }
    }
}
