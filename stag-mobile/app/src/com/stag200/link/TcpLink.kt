package com.stag200.link

import java.net.Socket

/**
 * Тестовый TCP-канал: принимает кадры от сервера-зеркала (Frida → TCP).
 * Только приём — команды шлёт Windows-программа, которая владеет адаптером.
 */
class TcpLink(
    private val cb: Link.Callback,
    private val host: String,
    private val port: Int
) : Link {

    @Volatile
    override var connected: Boolean = false
        private set

    private var socket: Socket? = null
    private var thread: Thread? = null
    private val assembler = FrameAssembler { cb.onFrame(it) }

    fun connect() {
        disconnect("переподключение")
        // кадры от сервера-зеркала приходят с байтом 0x84 (сервер переписывает старт)
        StagFrame.START = 0x84
        thread = Thread {
            var s: Socket? = null
            var lastErr: String? = null
            for (h in listOf(host, "10.0.2.2").distinct()) {
                try {
                    val x = Socket()
                    x.connect(java.net.InetSocketAddress(h, port), 2000)
                    x.tcpNoDelay = true
                    s = x
                    break
                } catch (e: Exception) {
                    lastErr = e.javaClass.simpleName + ": " + e.message
                }
            }
            if (s == null) {
                cb.onState("не удалось подключиться к TCP-зеркалу: $lastErr", false)
                return@Thread
            }
            try {
                socket = s
                connected = true
                cb.onState("подключено TCP (приём)", true)
                val inp = s.getInputStream()
                val buf = ByteArray(4096)
                while (connected) {
                    val n = try { inp.read(buf) } catch (e: Exception) { -1 }
                    if (n <= 0) break
                    val chunk = buf.copyOf(n)
                    cb.onRx(chunk)
                    assembler.feed(chunk)
                }
            } catch (e: Exception) {
                connected = false
                cb.onState("TCP-связь прервана", false)
            }
            closeQuietly()
            cb.onState("отключено", false)
        }.also { it.isDaemon = true; it.start() }
    }

    /** Только приём — команды не отправляем. */
    /** Отправка команд (переключение топлива и т.п.) в TCP-канал. */
    override fun send(bytes: ByteArray): Boolean {
        val s = socket ?: return false
        return try {
            val out = s.getOutputStream()
            out.write(bytes)
            out.flush()
            cb.onTx(bytes)
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun tick() {
        assembler.tick()
    }

    override fun disconnect(reason: String) {
        if (connected) cb.onState(reason, false)
        connected = false
        closeQuietly()
    }

    private fun closeQuietly() {
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        connected = false
    }
}
