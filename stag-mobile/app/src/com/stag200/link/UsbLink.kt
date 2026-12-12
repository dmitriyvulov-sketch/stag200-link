package com.stag200.link

import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber

/**
 * USB-serial канал к ЭБУ (CH340/FTDI/CP210x/CDC — через usb-serial-for-android).
 * Скорость 9600 (порт GoFast).
 */
class UsbLink(private val cb: Link.Callback, private val usbManager: UsbManager) : Link {

    @Volatile
    override var connected: Boolean = false
        private set

    private var port: UsbSerialPort? = null
    private var thread: Thread? = null
    private val assembler = FrameAssembler { cb.onFrame(it) }

    fun connect(driver: UsbSerialDriver) {
        disconnect("переподключение")
        thread = Thread {
            try {
                val conn = usbManager.openDevice(driver.device) ?: run {
                    cb.onState("не удалось открыть USB-устройство", false)
                    return@Thread
                }
                val p = driver.ports[0]
                p.open(conn)
                p.setParameters(9600, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
                port = p
                connected = true
                val name = driver.device.productName ?: ("%04X:%04X".format(
                    driver.device.vendorId, driver.device.productId))
                cb.onState("подключено USB: $name", true)
                readLoop(p)
            } catch (e: Exception) {
                connected = false
                cb.onState(Errors.describe(e.message), false)
                closeQuietly()
            }
        }.also { it.isDaemon = true; it.start() }
    }

    /** Рукопожатие: приветствие AC…, ответ ЭБУ задаёт стартовый байт сессии. */
    private fun handshake(p: UsbSerialPort): Boolean {
        val s = kotlin.random.Random.nextInt(1, 256)
        return try {
            p.write(StagFrame.greeting(s), 1000)
            val head = ByteArray(4)
            if (!readUsbExactly(p, head, 4, 3000)) return false
            val start = head[0].toInt() and 0xFF
            val len = head[3].toInt() and 0xFF
            if (len < 1 || len > 1024) return false
            val rest = ByteArray(len)
            if (!readUsbExactly(p, rest, len, 3000)) return false
            StagFrame.START = start
            cb.onState("сессия установлена (старт-байт 0x%02X)".format(start), false)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun readUsbExactly(p: UsbSerialPort, buf: ByteArray, len: Int, timeoutMs: Long): Boolean {
        var got = 0
        val deadline = System.currentTimeMillis() + timeoutMs
        while (got < len) {
            if (System.currentTimeMillis() >= deadline) return false
            val tmp = ByteArray(len - got)
            val n = try { p.read(tmp, 200) } catch (e: Exception) { -1 }
            if (n > 0) {
                System.arraycopy(tmp, 0, buf, got, n)
                got += n
            }
        }
        return true
    }

    private fun readLoop(p: UsbSerialPort) {        val buf = ByteArray(4096)
        while (connected) {
            val n = try {
                p.read(buf, 200)
            } catch (e: Exception) {
                if (connected) cb.onState(Errors.describe(e.message), false)
                connected = false
                break
            }
            if (n > 0) {
                val chunk = buf.copyOf(n)
                cb.onRx(chunk)
                assembler.feed(chunk)
            }
        }
        closeQuietly()
        cb.onState("отключено", false)
    }

    override fun send(bytes: ByteArray): Boolean {
        val p = port ?: return false
        return try {
            p.write(bytes, 1000)
            cb.onTx(bytes)
            true
        } catch (e: Exception) {
            connected = false
            cb.onState(Errors.describe(e.message), false)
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
        try { port?.close() } catch (_: Exception) {}
        port = null
        connected = false
    }

    companion object {
        fun drivers(usbManager: UsbManager): List<UsbSerialDriver> = try {
            UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        } catch (e: Exception) {
            emptyList()
        }
    }
}
