package com.stag200.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import java.io.File
import java.util.UUID

/**
 * Сниффер CAN через ELM327/vLinker.
 * Подключается по Bluetooth напрямую, шлёт ATSP6/ATH1/ATMA и показывает,
 * какие ID и байты меняются. Лог пишется в файл (забирается по adb).
 */
class SnifferActivity : ComponentActivity() {

    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private lateinit var out: TextView
    private var socket: BluetoothSocket? = null
    private var running = false
    private val logLines = StringBuilder()
    private var logFile: File? = null
    private val last = HashMap<Int, ByteArray>()

    @SuppressLint("MissingPermission")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1220"))
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        val title = TextView(this).apply {
            text = "Сниффер CAN (vLinker)"
            setTextColor(Color.WHITE)
            textSize = 17f
            setPadding(0, 0, 0, dp(8))
        }
        root.addView(title)

        val btn = Button(this).apply {
            text = "Подключить"
            isAllCaps = false
            setOnClickListener { connect() }
        }
        root.addView(btn)

        val clear = Button(this).apply {
            text = "Очистить"
            isAllCaps = false
            setOnClickListener { out.text = ""; logLines.clear() }
        }
        root.addView(clear)

        val scan = Button(this).apply {
            text = "Скан GEM (двери/свет)"
            isAllCaps = false
            setOnClickListener { scanGem() }
        }
        root.addView(scan)

        out = TextView(this).apply {
            setTextColor(Color.parseColor("#B8D8E8"))
            textSize = 10f
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            addView(out)
        }
        root.addView(scroll)

        setContentView(root)
        logFile = File(getExternalFilesDir(null), "can_sniffer.txt").also {
            it.writeText("=== сниффер ${java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.US).format(java.util.Date())} ===\n")
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun say(s: String) {
        runOnUiThread {
            out.append(s + "\n")
            val sc = out.parent as? ScrollView
            sc?.post { sc.fullScroll(ScrollView.FOCUS_DOWN) }
        }
        logLines.append(s).append('\n')
        logFile?.appendText(s + "\n")
    }

    @SuppressLint("MissingPermission")
    private fun connect() {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return say("нет Bluetooth")
        val bonded = adapter.bondedDevices ?: emptySet()
        val dev: BluetoothDevice? = bonded.firstOrNull {
            val n = (it.name ?: "").lowercase()
            n.contains("vlinker") || n.contains("obd") || n.contains("elm")
        } ?: bonded.firstOrNull()
        if (dev == null) return say("нет сопряжённых устройств")

        say("подключаюсь к ${dev.name} (${dev.address})")
        Thread {
            var tries = 0
            while (tries < 5) {
                tries++
                try {
                    connectOnce(dev)
                } catch (e: Exception) {
                    say("попытка $tries: ${e.message}")
                }
                try { socket?.close() } catch (_: Exception) {}
                socket = null
                running = false
                if (tries < 5) {
                    try { Thread.sleep(4000) } catch (_: Exception) {}
                    say("переподключение ($tries/5)…")
                }
            }
            say("остановлено после 5 попыток — нажмите «Подключить» ещё раз")
        }.start()
    }

    @SuppressLint("MissingPermission")
    private fun connectOnce(dev: BluetoothDevice) {
        val s = try {
            dev.createInsecureRfcommSocketToServiceRecord(SPP)
        } catch (_: Exception) {
            dev.createRfcommSocketToServiceRecord(SPP)
        }
        s.connect()
        socket = s
        say("канал открыт")
        val inp = s.inputStream
        val op = s.outputStream

        // инициализация ELM
        for (cmd in listOf("ATZ", "ATE0", "ATL0", "ATS1", "ATH1", "ATSP6", "ATAL")) {
            op.write((cmd + "\r").toByteArray())
            Thread.sleep(if (cmd == "ATZ") 1200 else 350)
            val r = readAvailable(inp)
            say("$cmd → ${r.trim()}")
        }

        op.write("ATMA\r".toByteArray())
        say("мониторинг запущен")
        running = true
        val buf = StringBuilder()
        while (running) {
            val b = inp.read()
            if (b < 0) break
            val ch = b.toChar()
            if (ch == '\r') {
                val line = buf.toString().trim()
                buf.setLength(0)
                if (line.isNotEmpty()) handleLine(line)
            } else if (ch.code in 32..126) {
                buf.append(ch)
            }
            if (buf.length > 200) buf.setLength(0)
        }
    }

    /** Сканер параметров модуля GEM (адрес 726): перебор PID 22 xx 00. */
    private fun scanGem() {
        val s = socket ?: return say("сначала «Подключить»")
        Thread {
            try {
                val inp = s.inputStream
                val op = s.outputStream
                say("=== СКАН GEM ===")
                for (cmd in listOf("ATH1", "ATS1", "ATSH 726", "ATSP6", "ATST 20")) {
                    op.write((cmd + "\r").toByteArray())
                    Thread.sleep(300)
                    readAvailable(inp)
                }
                var found = 0
                for (hi in 0x00..0xFF) {
                    val req = String.format(java.util.Locale.US, "22 %02X 00", hi)
                    op.write((req + "\r").toByteArray())
                    Thread.sleep(70)
                    val r = readAvailable(inp).trim()
                    if (r.isEmpty() || r.contains("NO DATA") || r.contains("?")) continue
                    found++
                    say("PID $req → $r")
                }
                say("=== найдено ответов: $found ===")
            } catch (e: Exception) {
                say("скан: ${e.message}")
            }
        }.start()
    }

    private fun readAvailable(inp: java.io.InputStream): String {        val sb = StringBuilder()
        try {
            while (inp.available() > 0) {
                val b = inp.read()
                if (b < 0) break
                if (b == '\r'.code || b == '\n'.code) sb.append(' ')
                else sb.append(b.toChar())
            }
        } catch (_: Exception) {
        }
        return sb.toString()
    }

    private fun handleLine(raw: String) {
        if (raw.startsWith("AT") || raw.contains("STOPPED") || raw.contains("SEARCHING")) return
        val parts = raw.split(" ").filter { it.isNotBlank() }
        if (parts.size < 2) return
        val id = parts[0].toIntOrNull(16) ?: return
        val data = ByteArray(parts.size - 1)
        for (i in 1 until parts.size) {
            val v = parts[i].toIntOrNull(16) ?: return
            data[i - 1] = v.toByte()
        }
        // первый байт — длина (при ATH1)
        val payload = if (data.isNotEmpty() && data[0].toInt() == data.size - 1)
            data.copyOfRange(1, data.size) else data

        val prev = last[id]
        if (prev != null && !prev.contentEquals(payload)) {
            val n = minOf(prev.size, payload.size)
            for (i in 0 until n) {
                if (prev[i] != payload[i]) {
                    val s = String.format(
                        java.util.Locale.US,
                        "%s  ID %03X  байт[%d]  %02X → %02X",
                        java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(java.util.Date()),
                        id, i, prev[i], payload[i]
                    )
                    say(s)
                }
            }
        }
        last[id] = payload
    }

    override fun onDestroy() {
        running = false
        try { socket?.close() } catch (_: Exception) {}
        super.onDestroy()
    }
}
