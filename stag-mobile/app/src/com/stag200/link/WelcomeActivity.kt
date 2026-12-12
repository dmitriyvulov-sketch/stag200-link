package com.stag200.link

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Стартовый экран: выбор страны использования.
 * Отправляет уведомление автору на почту (через formsubmit.co, без SMTP-пароля).
 */
class WelcomeActivity : ComponentActivity() {

    private val prefs by lazy { getSharedPreferences("stag", Context.MODE_PRIVATE) }
    private lateinit var countryInput: AutoCompleteTextView

    private val countries = arrayOf(
        "Россия", "Беларусь", "Казахстан", "Украина", "Молдова", "Армения", "Грузия",
        "Узбекистан", "Кыргызстан", "Таджикистан", "Азербайджан", "Литва", "Латвия",
        "Эстония", "Польша", "Германия", "Франция", "Италия", "Испания", "Португалия",
        "Чехия", "Словакия", "Венгрия", "Румыния", "Болгария", "Сербия", "Хорватия",
        "Турция", "Греция", "Израиль", "ОАЭ", "Египет", "Индия", "Китай", "Япония",
        "Корея", "США", "Канада", "Мексика", "Бразилия", "Аргентина", "Чили", "Перу",
        "Австралия", "Новая Зеландия", "ЮАР", "Другая страна"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // если страна уже выбрана — сразу в приложение
        if (prefs.getString("country", null) != null) {
            goMain()
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1220"))
            setPadding(dp(22), dp(40), dp(22), dp(22))
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // заголовок
        root.addView(TextView(this).apply {
            text = "STAG-200 Link"
            setTextColor(Color.WHITE)
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })

        root.addView(TextView(this).apply {
            text = "Мониторинг ГБО STAG-200 GoFast"
            setTextColor(Color.parseColor("#9FB0CC"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(28))
        })

        root.addView(TextView(this).apply {
            text = "В какой стране вы используете приложение?"
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 0, 0, dp(10))
        })

        countryInput = AutoCompleteTextView(this).apply {
            hint = "Начните вводить: Россия, Казахстан…"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#6B7A90"))
            textSize = 16f
            inputType = InputType.TYPE_CLASS_TEXT
            setBackgroundColor(Color.parseColor("#161F2E"))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            val ad = ArrayAdapter(this@WelcomeActivity, android.R.layout.simple_dropdown_item_1line, countries)
            setAdapter(ad)
            threshold = 1
        }
        root.addView(countryInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        root.addView(TextView(this).apply {
            text = "Страна нужна, чтобы автор знал географию использования " +
                    "и учитывал её в настройках (давление газа, пороги скорости)."
            setTextColor(Color.parseColor("#6B7A90"))
            textSize = 11f
            setPadding(0, dp(8), 0, dp(24))
        })

        val button = Button(this).apply {
            text = "Продолжить"
            isAllCaps = false
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2F6FE4"))
            setOnClickListener { onContinue() }
        }
        root.addView(button, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(54)
        ))

        root.addView(TextView(this).apply {
            text = "Данные отправляются один раз: страна, модель устройства и версия " +
                    "приложения. Больше ничего не собирается."
            setTextColor(Color.parseColor("#4A5568"))
            textSize = 10f
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })

        setContentView(root)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    private fun onContinue() {
        var country = countryInput.text.toString().trim()
        if (country.isEmpty()) {
            countryInput.error = "Укажите страну"
            return
        }
        // нормализуем: если ввели свой вариант — оставляем как есть
        prefs.edit().putString("country", country).apply()

        // уведомление автору — в фоне, не блокируем переход
        Thread { sendMail(country) }.start()

        goMain()
    }

    private fun goMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    /** Отправка на почту через Web3Forms (ключ бесплатный, привязывается к адресу). */
    private fun sendMail(country: String) {
        try {
            val url = URL("https://api.web3forms.com/submit")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 20000
            conn.readTimeout = 20000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")

            val json = JSONObject().apply {
                put("access_key", WEB3FORMS_KEY)
                put("subject", "STAG-200 Link: новая установка — $country")
                put("from_name", "STAG-200 Link")
                put("Страна", country)
                put("Устройство", "${Build.MANUFACTURER} ${Build.MODEL}")
                put("Android", Build.VERSION.RELEASE ?: "?")
                put("Версия приложения", appVersion())
                put("Дата", SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US).format(Date()))
            }

            OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(json.toString()) }
            val code = conn.responseCode
            if (code !in 200..299) {
                prefs.edit().putBoolean("mail_failed", true).apply()
            }
            conn.inputStream?.close()
            conn.disconnect()
        } catch (_: Exception) {
            // не мешаем работе: если сети нет — отправим при следующем запуске
            prefs.edit().putBoolean("mail_failed", true).apply()
        }
    }

    companion object {
        /**
         * Ключ Web3Forms (бесплатный, привязан к dmitriyvulov@gmail.com).
         * Получить: https://web3forms.com/ → ввести почту → ключ придёт на неё.
         * Пока ключ не вставлен — приложение работает, но уведомления не уходят.
         */
        private const val WEB3FORMS_KEY = "ВАШ-КЛЮЧ-WEB3FORMS"
    }
}
