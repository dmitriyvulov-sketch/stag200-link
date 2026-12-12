package com.stag200.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Bluetooth SPP (RFCOMM) канал к адаптеру STAG.
 * Все операции ввода-вывода — в отдельном потоке.
 */
class BtSpp(private val cb: Link.Callback) : Link {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val IDLE_FLUSH_MS = 60L
    }

    @Volatile
    private var socket: BluetoothSocket? = null
    @Volatile
    private var input: InputStream? = null
    @Volatile
    private var output: OutputStream? = null
    @Volatile
    override var connected: Boolean = false
        private set

    private var thread: Thread? = null
    private val acc = ArrayList<Byte>(4096)
    private var lastRxAt = 0L

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice) {
        disconnect("переподключение")
        thread = Thread {
            var sock: BluetoothSocket? = null
            var lastError: Exception? = null
            // Клоны HC-05/BM78 часто не отвечают на secure RFCOMM — пробуем три способа.
            for (attempt in 0..2) {
                try {
                    val s = when (attempt) {
                        0 -> device.createRfcommSocketToServiceRecord(SPP_UUID)
                        1 -> device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
                        else -> createChannel1Socket(device)
                    }
                    cb.onState("соединение (способ ${attempt + 1})…", false)
                    s.connect()
                    sock = s
                    break
                } catch (e: Exception) {
                    lastError = e
                    try { sock?.close() } catch (_: Exception) {}
                    sock = null
                }
            }
            if (sock == null) {
                connected = false
                cb.onState(Errors.describe(lastError?.message), false)
                return@Thread
            }
            try {
                socket = sock
                input = sock.inputStream
                output = sock.outputStream
                connected = true
                cb.onState("подключено: ${device.name ?: device.address}", true)
                // Рукопожатие и стартовая последовательность: без них реальный
                // ЭБУ не отвечает на запрос монитора 0x14.
                try {
                    if (handshake()) {
                        StagFrame.startup().forEach { frame ->
                            try { output?.write(frame) } catch (_: Exception) {}
                            Thread.sleep(30)
                        }
                        cb.onState("ЭБУ готов", true)
                    } else {
                        cb.onState("нет ответа на рукопожатие", true)
                    }
                } catch (_: Exception) {
                }
                readLoop(sock)
            } catch (e: Exception) {
                connected = false
                cb.onState(Errors.describe(e.message), false)
                closeQuietly()
            }
        }.also { it.isDaemon = true; it.start() }
    }

    @SuppressLint("MissingPermission", "DiscouragedPrivateApi")
    private fun createChannel1Socket(device: BluetoothDevice): BluetoothSocket {
        // Последний шанс: RFCOMM-канал 1 (так подключаются многие BT-модули ГБО).
        val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
        return m.invoke(device, 1) as BluetoothSocket
    }

    /** Рукопожатие: приветствие AC…, ответ ЭБУ задаёт стартовый байт сессии. */
    private fun handshake(): Boolean {
        val s = kotlin.random.Random.nextInt(1, 256)
        val inp = input ?: return false
        val out = output ?: return false
        return try {
            out.write(StagFrame.greeting(s))
            out.flush()
            val head = ByteArray(4)
            if (!readExactly(inp, head, 0, 4, 3000)) return false
            val start = head[0].toInt() and 0xFF
            val len = head[3].toInt() and 0xFF
            if (len < 1 || len > 1024) return false
            val rest = ByteArray(len)
            if (!readExactly(inp, rest, 0, len, 3000)) return false
            StagFrame.START = start
            cb.onState("сессия установлена (старт-байт 0x%02X)".format(start), false)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun readLoop(sock: BluetoothSocket) {
        val buf = ByteArray(4096)
        val inp = input ?: return
        while (connected && socket === sock) {
            val n = try {
                inp.read(buf)
            } catch (e: IOException) {
                if (connected) cb.onState(Errors.describe(e.message), false)
                connected = false
                break
            }
            if (n <= 0) continue
            val chunk = buf.copyOf(n)
            synchronized(acc) {
                cb.onRx(chunk)
                for (b in chunk) acc.add(b)
                lastRxAt = System.currentTimeMillis()
                drainLocked()
            }
        }
        closeQuietly()
        cb.onState("отключено", false)
    }

    /** Разбор накопленного буфера на кадры; вызывается также по таймеру простоя. */
    override fun tick() {
        synchronized(acc) {
            if (acc.isNotEmpty() && System.currentTimeMillis() - lastRxAt >= IDLE_FLUSH_MS) {
                val raw = ByteArray(acc.size) { acc[it] }
                acc.clear()
                cb.onFrame(raw)
            }
            drainLocked()
        }
    }

    private fun drainLocked() {
        while (true) {
            if (acc.isEmpty()) return
            val first = acc[0].toInt() and 0xFF
            if (first == StagFrame.START) {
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
                cb.onFrame(frame)
            } else {
                // мусорный байт вне кадра — пропускаем, не задерживая разбор
                acc.removeAt(0)
            }
        }
    }

    override fun send(bytes: ByteArray): Boolean {
        val out = output ?: return false
        return try {
            out.write(bytes)
            out.flush()
            cb.onTx(bytes)
            true
        } catch (e: IOException) {
            connected = false
            cb.onState(Errors.describe(e.message), false)
            false
        }
    }

    override fun disconnect(reason: String) {
        if (connected) cb.onState(reason, false)
        connected = false
        closeQuietly()
        synchronized(acc) { acc.clear() }
    }

    private fun closeQuietly() {
        try { input?.close() } catch (_: Exception) {}
        try { output?.close() } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
        input = null
        output = null
        socket = null
        connected = false
    }

    @SuppressLint("MissingPermission")
    fun bondedDevices(): List<BluetoothDevice> {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return emptyList()
        return try {
            adapter.bondedDevices?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
}
