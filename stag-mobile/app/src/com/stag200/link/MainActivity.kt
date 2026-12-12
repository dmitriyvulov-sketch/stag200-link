package com.stag200.link

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.method.ScrollingMovementMethod
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.hoho.android.usbserial.driver.UsbSerialDriver
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val USB_PERMISSION_ACTION = "com.stag200.link.USB_PERMISSION"

class MainActivity : Activity(), Link.Callback {
    private var fuelMap: FuelMapView? = null

    private lateinit var statusView: TextView
    private lateinit var connectButton: Button
    private lateinit var fuelButton: Button
    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var probeField: EditText
    private lateinit var debugRow: LinearLayout
    private lateinit var rpmText: TextView
    private lateinit var barGas: BarView
    private lateinit var barMap: BarView
    private lateinit var barTgas: BarView
    private lateinit var barTred: BarView
    private lateinit var barVolt: BarView
    private lateinit var injChart: InjChartView
    private lateinit var errorsText: TextView
    private lateinit var messagesText: TextView
    private val logBuilder = StringBuilder()
    private var lines = 0
    private var appendCount = 0

    private var bt: BtSpp? = null
    private var usb: UsbLink? = null
    private var link: Link? = null
    private var fuelOnGas = false // временно: машина сейчас на бензине (реальное состояние — из поля топлива, пока не расшифровано)
    private var lastInj: List<Float> = emptyList()
    private var lastFuelSwitchAt = 0L
    private val rpmHistory = ArrayDeque<Int>()
    private var pendingUsbDriver: UsbSerialDriver? = null
    private var monitorOn = false
    private var autoConnectDone = false
    private val ui = Handler(Looper.getMainLooper())
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val usbManager by lazy { getSystemService(Context.USB_SERVICE) as UsbManager }
    private val prefs by lazy { getSharedPreferences("stag", Context.MODE_PRIVATE) }

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val d = pendingUsbDriver
            if (granted && d != null) connectUsb(d) else append(Str.s("разрешение на USB не получено"))
        }
    }

    private var pollCount = 0
    private val poll = object : Runnable {
        override fun run() {
            val l = link
            if (monitorOn && l != null && l.connected) {
                pollCount++
                when {
                    pollCount % 25 == 0 -> l.send(StagFrame.diagnostics())
                    pollCount % 5 == 0 -> l.send(StagFrame.errors())
                    else -> l.send(StagFrame.monitor())
                }
                ui.postDelayed(this, 200)
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            link?.tick()
            ui.postDelayed(this, 80)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Str.init(this)                      // язык интерфейса: ru / en
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(buildUi())
        bt = BtSpp(this)
        val usbFilter = IntentFilter(USB_PERMISSION_ACTION)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbPermissionReceiver, usbFilter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(usbPermissionReceiver, usbFilter)
        }
        ensurePermissions()
        ui.post(tick)
        restoreLog()
        append("STAG-200 Link 0.3 · GoFast")
        if (missingPermissions().isEmpty()) {
            ui.postDelayed({ autoConnect() }, 500)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7) ui.postDelayed({ autoConnect() }, 400)
    }

    override fun onPause() {
        super.onPause()
        saveLog()
    }

    override fun onDestroy() {
        super.onDestroy()
        monitorOn = false
        ui.removeCallbacksAndMessages(null)
        link?.disconnect(Str.s("приложение закрыто"))
        try { unregisterReceiver(usbPermissionReceiver) } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------- UI

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F1115"))
            setPadding(dp(12), dp(12), dp(12), dp(8))
        }

        fuelButton = Button(this).apply {
            text = Str.s("Газ")
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(40)
            ).apply { topMargin = dp(8) }
            setOnClickListener { toggleFuel() }
        }
        updateFuelButton()
        root.addView(fuelButton)

        statusView = TextView(this).apply {
            text = Str.s("не подключено")
            setTextColor(Color.parseColor("#8A94A6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(2), dp(4), 0, 0)
        }
        root.addView(statusView)

        val toolRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        toolRow.addView(Button(this).apply {
            text = "⚙"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(dp(12), 0, dp(12), 0)
            background = roundButtonBg(Color.parseColor("#2A3140"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40))
            setOnClickListener { openSettings() }
        })
        root.addView(toolRow)

        debugRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val debugButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(4))
        }
        debugButtons.addView(button(Str.s("Скан")) { startScan() })
        debugButtons.addView(button(Str.s("Копия")) { copyLog() })
        debugButtons.addView(button(Str.s("Отпр.")) { shareLog() })
        debugButtons.addView(button(Str.s("Новый")) { clearLog() })
        debugRow.addView(debugButtons)
        val probeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(0), 0, dp(4))
        }
        probeField = EditText(this).apply {
            hint = Str.s("кадр HEX, напр. 84 00 00 03 40 00")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#5A6478"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        probeRow.addView(probeField)
        probeRow.addView(button(Str.s("Послать")) { sendProbe() })
        debugRow.addView(probeRow)

        val logLabel = TextView(this).apply {
            text = Str.s("ЖУРНАЛ ОБМЕНА")
            setTextColor(Color.parseColor("#8A94A6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(2), dp(6), 0, dp(2))
        }
        debugRow.addView(logLabel)
        logScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(170))
            setPadding(0, dp(4), 0, 0)
        }
        logView = TextView(this).apply {
            setTextColor(Color.parseColor("#7FE39A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            movementMethod = ScrollingMovementMethod()
        }
        logScroll.addView(logView)
        debugRow.addView(logScroll)
        root.addView(debugRow)

        val dashScroll = ScrollView(this).apply {
            setFillViewport(true)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val dash = LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT
            )
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(8))
        }

        rpmText = TextView(this).apply {
            text = Str.s("0 об/мин")
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(16), dp(12), dp(16))
        }
        dash.addView(card(rpmText))

        val bars = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(10))
        }
        barGas = BarView(this).also { it.set(Str.s("Давление газа"), "—", 0f) }
        barMap = BarView(this).also { it.set(Str.s("MAP (кПа)"), "—", 0f) }
        barTgas = BarView(this).also { it.set(Str.s("Темп. газа (°C)"), "—", 0f) }
        barTred = BarView(this).also { it.set(Str.s("Темп. редуктора (°C)"), "—", 0f) }
        barVolt = BarView(this).also { it.set(Str.s("Напряжение (В)"), "—", 0f) }
        for (b in listOf(barGas, barMap, barTgas, barTred, barVolt)) {
            bars.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(27)))
        }
        dash.addView(card(bars))

        injChart = InjChartView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(94))
        }
        dash.addView(card(injChart))


        val infoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(8))
        }
        errorsText = TextView(this).apply {
            setTextColor(Color.parseColor("#DDE3EE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            text = Str.s("Ошибки ГБО: —")
        }
        infoCard.addView(errorsText)
        messagesText = TextView(this).apply {
            setTextColor(Color.parseColor("#9FB3C8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.MONOSPACE
            text = Str.s("Сообщения ЭБУ: —")
            setPadding(0, dp(3), 0, 0)
        }
        infoCard.addView(messagesText)
        infoCard.addView(Button(this).apply {
            text = Str.s("Обновить")
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            background = roundButtonBg(Color.parseColor("#2A3140"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(32)
            ).apply { topMargin = dp(6) }
            setOnClickListener { readErrors() }
        })
        dash.addView(card(infoCard))

        // карта топлива — под блоком ошибок ГБО
        fuelMap = FuelMapView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(190)
            ).apply { topMargin = dp(8) }
            background = roundButtonBg(Color.parseColor("#0F141C"))
        }
        dash.addView(fuelMap)


        dashScroll.addView(dash)
        root.addView(dashScroll)

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        connectButton = Button(this).apply {
            text = Str.s("Подключить")
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            setTypeface(Typeface.DEFAULT_BOLD)
            background = roundButtonBg(Color.parseColor("#C62828"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(40)
            )
            setOnClickListener { onConnectClick() }
        }
        bottomBar.addView(connectButton)
        root.addView(bottomBar)

        return root
    }

    private fun button(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        b.setPadding(dp(6), 0, dp(6), 0)
        val lp = LinearLayout.LayoutParams(0, dp(29), 1f)
        lp.marginEnd = dp(4)
        b.layoutParams = lp
        b.setOnClickListener { onClick() }
        return b
    }

    /** Оформляет view как карточку: скруглённый фон + отступы. */
    private fun card(view: View): View {
        val bg = android.graphics.drawable.GradientDrawable()
        bg.setColor(Color.parseColor("#161A22"))
        bg.cornerRadius = dp(12).toFloat()
        view.background = bg
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            view.layoutParams?.height ?: LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(6), 0, dp(6)) }
        view.layoutParams = lp
        return view
    }

    private fun label(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#8A94A6"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        setPadding(0, dp(4), 0, dp(2))
    }

    // ------------------------------------------------------------ actions

    private fun missingPermissions(): List<String> {
        val needed = if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            emptyArray<String>()
        }
        return needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    }

    private fun ensurePermissions() {
        val missing = missingPermissions()
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 7)
    }

    private fun chooseDevice() {
        if (BluetoothAdapter.getDefaultAdapter() == null) {
            append(Str.s("Bluetooth в телефоне не найден"))
            return
        }
        if (!BluetoothAdapter.getDefaultAdapter().isEnabled) {
            append(Str.s("Включите Bluetooth и повторите"))
            return
        }
        val devices = bt?.bondedDevices() ?: emptyList()
        if (devices.isEmpty()) {
            append(Str.s("Нет спаренных устройств: спарьте адаптер STAG в настройках Bluetooth"))
            return
        }
        val names = devices.map { d -> "${d.name ?: "?"}\n${d.address}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(Str.s("Выберите адаптер STAG"))
            .setItems(names) { _, i -> connect(devices[i]) }
            .setNegativeButton(Str.s("Отмена"), null)
            .show()
    }

    private fun connect(device: BluetoothDevice) {
        prefs.edit().putString("mode", "bt")
            .putString("bt_addr", device.address)
            .putString("bt_name", device.name ?: "")
            .apply()
        stopAll()
        append("→ ${device.name ?: device.address}")
        link = bt
        bt?.connect(device)
    }

    private fun chooseUsbDevice() {
        val drivers = UsbLink.drivers(usbManager)
        if (drivers.isEmpty()) {
            append(Str.s("USB-устройство не найдено (нужен OTG-кабель + CH340/FTDI/CP210x)"))
            return
        }
        val labels = drivers.map { d ->
            val name = d.device.productName ?: "%04X:%04X".format(d.device.vendorId, d.device.productId)
            "$name  (${d.javaClass.simpleName})"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(Str.s("USB-устройство"))
            .setItems(labels) { _, i -> requestUsbPermission(drivers[i]) }
            .setNegativeButton(Str.s("Отмена"), null)
            .show()
    }

    private fun requestUsbPermission(driver: UsbSerialDriver) {
        pendingUsbDriver = driver
        stopAll()
        val pi = PendingIntent.getBroadcast(this, 0, Intent(USB_PERMISSION_ACTION), PendingIntent.FLAG_MUTABLE)
        usbManager.requestPermission(driver.device, pi)
        append(Str.s("запрос доступа к USB…"))
    }

    private fun connectUsb(driver: UsbSerialDriver) {
        val u = UsbLink(this, usbManager)
        usb = u
        link = u
        append("→ USB ${driver.device.productName ?: driver.device.deviceName}")
        u.connect(driver)
    }

    // ------------------------------------------- подключение / настройки

    private fun onConnectClick() {
        if (link?.connected == true) {
            stopAll()
            return
        }
        when (connectionMode()) {
            "usb" -> connectUsbByMode()
            "tcp" -> connectTcp()
            else -> connectBtByMode()
        }
    }

    /** Запросить ошибки и сообщения ЭБУ вручную. */
    private fun readErrors() {
        val l = link
        if (l == null || !l.connected) {
            append(Str.s("Нет соединения"))
            return
        }
        l.send(StagFrame.errors())
        l.send(StagFrame.diagnostics())
        append(Str.s("→ запрос ошибок и сообщений ЭБУ"))
    }

    /** При запуске: спросить способ (один раз), затем подключаться автоматически. */
    private fun autoConnect() {
        if (link?.connected == true) return
        if (autoConnectDone) return
        if (prefs.getString("mode", null) == null) {
            askConnectionMethod()
            return
        }
        if (connectionMode() != "tcp" && missingPermissions().isNotEmpty()) return
        autoConnectDone = true
        append(Str.s("→ автоподключение"))
        onConnectClick()
    }

    private fun askConnectionMethod() {
        AlertDialog.Builder(this)
            .setTitle(Str.s("Как подключиться?"))
            .setItems(
                arrayOf(Str.s("Bluetooth (адаптер BLU2P5)"), Str.s("USB (кабель OTG)"), Str.s("TCP (эмулятор, тест)"))
            ) { _, i ->
                when (i) {
                    0 -> {
                        prefs.edit().putString("mode", "bt").apply()
                        chooseDevice()
                    }
                    1 -> {
                        prefs.edit().putString("mode", "usb").apply()
                        append(Str.s("выбран USB — ищем устройство…"))
                        connectUsbByMode()
                    }
                    else -> {
                        prefs.edit().putString("mode", "tcp").apply()
                        connectTcp()
                    }
                }
            }
            .setCancelable(false)
            .setNegativeButton(Str.s("Позже")) { _, _ -> append(Str.s("способ подключения можно выбрать в ⚙")) }
            .show()
    }

    /** TCP-зеркало для эмулятора: принимаем кадры от сервера (Frida → TCP). */
    private fun connectTcp() {
        stopAll()
        append(Str.s("TCP-зеркало 127.0.0.1:20002 (только приём)"))
        val tcp = TcpLink(this, "127.0.0.1", 20002)
        link = tcp
        tcp.connect()
    }

    private fun connectBtByMode() {
        if (BluetoothAdapter.getDefaultAdapter() == null || !BluetoothAdapter.getDefaultAdapter().isEnabled) {
            append(Str.s("Включите Bluetooth и повторите"))
            return
        }
        val devices = bt?.bondedDevices() ?: emptyList()
        val addr = prefs.getString("bt_addr", null)
        if (addr != null) {
            val d = devices.firstOrNull { it.address == addr }
            if (d != null) {
                connect(d)
                return
            }
        }
        if (devices.isEmpty()) {
            append(Str.s("Нет спаренных устройств — выберите в настройках (⚙)"))
            return
        }
        chooseDevice()
    }

    private fun connectUsbByMode() {
        val drivers = UsbLink.drivers(usbManager)
        if (drivers.isEmpty()) {
            append(Str.s("USB-устройство не найдено (нужен OTG + CH340/FTDI/CP210x)"))
            return
        }
        if (drivers.size == 1) requestUsbPermission(drivers[0]) else chooseUsbDevice()
    }

    private fun connectionMode(): String = prefs.getString("mode", "bt") ?: "bt"

    // ------------------------------------------------------------ карта топлива

    private fun openFuelMap() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val map = FuelMapView(this)
        fuelMap = map
        box.addView(map, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        box.addView(TextView(this).apply {
            text = Str.s("синий — бензин (P1–P4) · зелёный — газ (G1–G4)\n") +
                Str.s("выше синей — смесь богатая, ниже — бедная")
            setTextColor(0xFF8FA0BC.toInt())
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10f)
            setPadding(0, dp(6), 0, 0)
        })
        var dlgRef: android.app.AlertDialog? = null
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        row.addView(Button(this).apply {
            text = Str.s("Очистить")
            isAllCaps = false
            setOnClickListener { map.clearAll() }
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
        row.addView(Button(this).apply {
            text = Str.s("Закрыть")
            isAllCaps = false
            setOnClickListener { dlgRef?.dismiss() }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        box.addView(row)
        val dlg = android.app.AlertDialog.Builder(this)
            .setTitle(Str.s("Карта топлива"))
            .setView(box)
            .create()
        dlg.setOnDismissListener { fuelMap = null }
        dlgRef = dlg
        dlg.show()
    }
    private fun openSettings() {
        val modeText = when (connectionMode()) {
            "usb" -> "USB"
            "tcp" -> Str.s("TCP (эмулятор)")
            else -> "Bluetooth"
        }
        val items = arrayOf(
            Str.s("Способ подключения: $modeText"),
            Str.s("Ошибки и как их устранить"),
            Str.s("Карта топлива (MAP × время впрыска)"),
            Str.s("Журнал обмена (отладка)"),
            Str.s("О программе")
        )
        AlertDialog.Builder(this)
            .setTitle(Str.s("Настройки"))
            .setItems(items) { d, i ->
                d.dismiss()
                when (i) {
                    0 -> chooseConnectionMode()
                    1 -> showErrorsHelp()
                    2 -> openFuelMap()
                    3 -> toggleDebug()
                    else -> showAbout()
                }
            }
            .setNegativeButton(Str.s("Закрыть"), null)
            .show()
    }

    private fun chooseConnectionMode() {
        val cur = when (connectionMode()) {
            "usb" -> 1
            "tcp" -> 2
            else -> 0
        }
        AlertDialog.Builder(this)
            .setTitle(Str.s("Способ подключения"))
            .setSingleChoiceItems(arrayOf("Bluetooth", "USB", Str.s("TCP (эмулятор)")), cur) { d, i ->
                d.dismiss()
                when (i) {
                    0 -> {
                        prefs.edit().putString("mode", "bt").apply()
                        chooseDevice()
                    }
                    1 -> {
                        prefs.edit().putString("mode", "usb").apply()
                        append(Str.s("выбран USB — подключаюсь…"))
                        connectUsbByMode()
                    }
                    else -> {
                        prefs.edit().putString("mode", "tcp").apply()
                        connectTcp()
                    }
                }
            }
            .setNegativeButton(Str.s("Закрыть"), null)
            .show()
    }

    private fun showErrorsHelp() {
        val text = Str.s("Связь с адаптером потеряна\n") +
            Str.s("Проверьте, что включено зажигание и адаптер BLU2P5 подключён к разъёму ГБО. Поднесите телефон ближе и нажмите «Подключить» ещё раз.\n\n") +
            Str.s("Соединение сброшено\n") +
            Str.s("Адаптер отключился (например, при выключении зажигания). Включите зажигание и подключитесь снова.\n\n") +
            Str.s("Адаптер не отвечает\n") +
            Str.s("Проверьте питание адаптера и что он сопряжён с телефоном (Настройки телефона → Bluetooth), затем переподключите.\n\n") +
            Str.s("Нет разрешения на Bluetooth\n") +
            Str.s("Разрешите доступ к «Устройствам поблизости» в настройках приложения.\n\n") +
            Str.s("Bluetooth выключен\n") +
            Str.s("Включите Bluetooth на телефоне.\n\n") +
            Str.s("Адаптер не найден (USB)\n") +
            Str.s("Проверьте OTG-кабель и подключение к разъёму диагностики ГБО. Попробуйте другой кабель/чип (CH340, FTDI, CP210x).\n\n") +
            Str.s("Порт занят\n") +
            Str.s("Закройте другие приложения, которые могут использовать Bluetooth/USB, и повторите.\n\n") +
            Str.s("Нет данных (0 об/мин, «—»)\n") +
            Str.s("ЭБУ должен быть под питанием (зажигание включено). Проверьте, что адаптер подключён к диагностическому разъёму контроллера.")
        AlertDialog.Builder(this)
            .setTitle(Str.s("Ошибки и как их устранить"))
            .setMessage(text)
            .setPositiveButton(Str.s("Понятно"), null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun showAbout() {
        var ver = "?"
        var cert = "—"
        var buildId = BuildInfo.BUILD_ID
        try {
            val pi = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            ver = pi.versionName ?: "?"
            val sig = pi.signatures?.firstOrNull()
            if (sig != null) {
                cert = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }
        } catch (_: Exception) {
        }
        try {
            val ai = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            val v = ai.metaData?.getString("com.stag200.link.BUILD_ID")
            if (!v.isNullOrEmpty()) buildId = v
        } catch (_: Exception) {
        }
        AlertDialog.Builder(this)
            .setTitle(Str.s("О программе"))
            .setMessage(
                Str.s("STAG-200 Link  ·  версия $ver\n") +
                    Str.s("Пакет: $packageName\n\n") +
                    Str.s("Автор: ${BuildInfo.AUTHOR}\n") +
                    Str.s("Контакт: ${BuildInfo.CONTACT}\n") +
                    Str.s("Сборка: $buildId\n") +
                    "${BuildInfo.NOTE}\n\n" +
                    Str.s("Отпечаток подписи (SHA-256):\n$cert\n\n") +
                    Str.s("Отпечаток привязан к ключу, которым подписана сборка.")
            )
            .setPositiveButton(Str.s("ОК"), null)
            .show()
    }

    private fun updateConnectButton(connected: Boolean) {
        connectButton.text = if (connected) Str.s("Подключено") else Str.s("Подключить")
        connectButton.background = roundButtonBg(
            Color.parseColor(if (connected) "#2E7D32" else "#C62828")
        )
    }

    private fun toggleFuel() {
        val now = System.currentTimeMillis()
        if (now - lastFuelSwitchAt < 1500) {
            append(Str.s("переключение уже выполняется…"))
            return
        }
        val l = link
        if (l == null || !l.connected) {
            append(Str.s("нет связи с ЭБУ"))
            return
        }
        val target = !fuelOnGas
        if (l.send(StagFrame.switchFuel())) {
            lastFuelSwitchAt = now
            append(Str.s("→ переключение на ") + (if (target) Str.s("газ") else Str.s("бензин")) + " (0x30)")
            fuelButton.text = if (target) Str.s("Газ…") else Str.s("Бензин…")
            fuelButton.background = roundButtonBg(Color.parseColor("#455063"))
        } else {
            append(Str.s("не удалось отправить команду переключения"))
        }
    }

    private fun updateFuelButton() {
        val pending = System.currentTimeMillis() - lastFuelSwitchAt < 1500
        fuelButton.text = when {
            pending -> if (fuelOnGas) Str.s("Бензин…") else Str.s("Газ…")
            fuelOnGas -> Str.s("Газ")
            else -> Str.s("Бензин")
        }
        val color = when {
            pending -> "#455063"
            fuelOnGas -> "#2E7D32"
            else -> "#1565C0"
        }
        fuelButton.background = roundButtonBg(Color.parseColor(color))
    }

    private fun roundButtonBg(color: Int): android.graphics.drawable.GradientDrawable {
        val g = android.graphics.drawable.GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(12).toFloat()
        return g
    }

    private fun startPolling() {
        val l = link
        if (l == null || !l.connected) {
            append(Str.s("Сначала подключитесь к адаптеру (BT/USB)"))
            return
        }
        monitorOn = true
        ui.removeCallbacks(poll)
        pollCount = 0
        append(Str.s("→ опрос STAG-200: монитор 0x14, ошибки 0x40"))
        ui.post(poll)
    }

    private fun toggleDebug() {
        debugRow.visibility = if (debugRow.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    private fun stopAll() {
        monitorOn = false
        ui.removeCallbacks(poll)
        link?.disconnect(Str.s("остановлено"))
    }

    private fun copyLog() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("stag-log", logBuilder.toString()))
        append(Str.s("лог скопирован в буфер"))
    }

    /** Отправить журнал в Telegram/почту/мессенджер как текст. */
    private fun shareLog() {
        if (logBuilder.isEmpty()) {
            append(Str.s("журнал пуст"))
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "STAG-200 log")
            putExtra(Intent.EXTRA_TEXT, logBuilder.toString())
        }
        try {
            startActivity(Intent.createChooser(intent, Str.s("Отправить журнал")))
        } catch (e: Exception) {
            append(Str.s("не удалось поделиться: ${e.message}"))
        }
    }

    /**
     * Перебор команд 0x00…0x1F с пустыми данными: безопасно (в этом диапазоне
     * нет записи карт/настроек) и показывает, на что контроллер вообще отвечает.
     */
    private fun startScan() {
        val l = link
        if (l == null || !l.connected) {
            append(Str.s("Нет соединения"))
            return
        }
        monitorOn = false
        ui.removeCallbacks(poll)
        append(Str.s("→ скан команд 0x00…0x1F (по 150 мс)"))
        var cmd = 0x00
        val step = object : Runnable {
            override fun run() {
                if (cmd > 0x1F || !l.connected) {
                    append(Str.s("скан завершён"))
                    return
                }
                l.send(StagFrame.build(cmd, byteArrayOf(0x00)))
                cmd++
                ui.postDelayed(this, 150)
            }
        }
        ui.post(step)
    }

    private fun sendProbe() {
        val l = link
        val text = probeField.text.toString().trim()
        if (text.isEmpty()) return
        if (l == null || !l.connected) {
            append(Str.s("Нет соединения"))
            return
        }
        val bytes = parseHex(text)
        if (bytes == null) {
            append(Str.s("Не понял HEX: $text"))
            return
        }
        append(Str.s("→ ручной кадр (${bytes.size} б)"))
        l.send(bytes)
    }

    private fun parseHex(text: String): ByteArray? {
        val clean = text.replace(Regex("[^0-9A-Fa-f]"), "")
        if (clean.isEmpty() || clean.length % 2 != 0) return null
        return try {
            ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        } catch (e: NumberFormatException) {
            null
        }
    }

    // ------------------------------------------------------- BtSpp events

    override fun onState(text: String, connected: Boolean) {
        ui.post {
            statusView.text = text
            statusView.setTextColor(if (connected) Color.parseColor("#5BD98A") else Color.parseColor("#D98A8A"))
            updateConnectButton(connected)
            append((if (connected) "✓ " else "· ") + text)
            if (connected && !monitorOn) startPolling()
        }
    }

    override fun onRx(bytes: ByteArray) {
        ui.post { append("RX  " + StagFrame.hex(bytes, 96)) }
    }

    override fun onTx(bytes: ByteArray) {
        ui.post { append("TX  " + StagFrame.hex(bytes, 32)) }
    }

    override fun onFrame(frame: ByteArray) {
        ui.post {
            append("FRM " + StagFrame.hex(frame, 40) + Str.s("  (${frame.size} б)"))
            if (frame.isNotEmpty()) parse(frame)
        }
    }

    // ------------------------------------------------------------ parsing

    private fun parse(frame: ByteArray) {
        if (frame.size < 6 || (frame[0].toInt() and 0xFF) != StagFrame.START) return
        val cmd = frame[4].toInt() and 0xFF
        when {
            cmd == 0x94 && frame.size == 84 -> {
                val live = StagFrame.parseLive(frame.copyOfRange(5, frame.size - 1))
                rpmHistory.addLast(live.rpm)
                while (rpmHistory.size > 5) rpmHistory.removeFirst()
                val rpmShown = rpmHistory.average().toInt()
                rpmText.text = Str.s("$rpmShown об/мин")
                if (fuelOnGas != live.onGas) lastFuelSwitchAt = 0L
                fuelOnGas = live.onGas
                updateFuelButton()
                val injMs = (if (fuelOnGas) live.injGas else live.injPetrol).map { it * 0.005f }
                try {
                        val pet = live.injPetrol.filter { it > 0 }
                        val gs = live.injGas.filter { it > 0 }
                        if (pet.isNotEmpty()) {
                            val petMs = pet.average().toFloat() * 0.005f
                            val gsMs = if (gs.isNotEmpty()) gs.average().toFloat() * 0.005f else 0f
                            fuelMap?.addSample(
                                petMs,
                                gsMs,
                                live.map / 100f,
                                fuelOnGas
                            )
                            // синяя — бензин, зелёная — газ: обе кривые строятся всегда
                            fuelMap?.add2D(petMs, live.map / 100f, false)
                            if (gsMs > 0f) fuelMap?.add2D(gsMs, live.map / 100f, true)
                        }
                } catch (_: Exception) {
                }
                lastInj = injMs
                injChart.setValues(live.injPetrol.map { it * 0.005f }, live.injGas.map { it * 0.005f })
                barGas.set(Str.s("Давление газа"), fmt(live.gasPressure / 100.0) + Str.s(" бар"), (live.gasPressure / 300f).coerceIn(0f, 1f), 0xFF4DA3FF.toInt())
                barMap.set("MAP", fmt(live.map / 100.0) + Str.s(" бар"), (live.map / 100f).coerceIn(0f, 1f), 0xFF2DD4BF.toInt())
                barTred.set(Str.s("Темп. редуктора"), "${live.tRed} °C", (live.tRed / 120f).coerceIn(0f, 1f), 0xFFF5A623.toInt())
                barTgas.set(Str.s("Темп. газа"), "${live.tGas} °C", (live.tGas / 120f).coerceIn(0f, 1f), 0xFFFFD400.toInt())
                barVolt.set(Str.s("Напряжение"), fmt(live.volt / 1000.0) + Str.s(" В"), ((live.volt - 10000) / 5000f).coerceIn(0f, 1f), 0xFF33D17A.toInt())
            }
            cmd == 0x94 && frame.size >= 100 -> {
                val txt = String(frame.copyOfRange(5, frame.size - 1), Charsets.US_ASCII)
                    .replace(Regex("[^\\x20-\\x7E\\n]"), ".")
                    .trim()
                messagesText.text = Str.s("Сообщения ЭБУ:\n$txt")
            }
            cmd == 0xC0 -> {
                val data = frame.copyOfRange(5, frame.size - 1)
                val cnt = if (data.isNotEmpty()) data[0].toInt() and 0xFF else 0
                errorsText.text = if (cnt == 0) {
                    Str.s("Ошибки ГБО: нет")
                } else {
                    Str.s("Ошибки ГБО: $cnt · ") + StagFrame.hex(data)
                }
            }
        }
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

    // --------------------------------------------------------------- log

    private fun append(line: String) {
        logBuilder.append(timeFmt.format(Date())).append("  ").append(line).append('\n')
        lines++
        if (lines > 500) {
            val drop = logBuilder.indexOf("\n")
            if (drop > 0) logBuilder.delete(0, drop + 1)
            lines--
        }
        logView.text = logBuilder
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
        if (++appendCount % 5 == 0) saveLog()
    }

    private fun logFile(): File = File(filesDir, "last_log.txt")

    private fun saveLog() {
        try {
            logFile().writeText(logBuilder.toString())
        } catch (_: Exception) {}
    }

    private fun restoreLog() {
        try {
            val f = logFile()
            if (f.exists()) {
                val text = f.readText()
                if (text.isNotBlank()) {
                    logBuilder.append(text)
                    lines = text.count { it == '\n' }
                    logView.text = logBuilder
                    logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
                }
            }
        } catch (_: Exception) {}
    }

    private fun clearLog() {
        logBuilder.setLength(0)
        lines = 0
        logView.text = ""
        try { logFile().delete() } catch (_: Exception) {}
        append(Str.s("журнал очищен"))
    }
}