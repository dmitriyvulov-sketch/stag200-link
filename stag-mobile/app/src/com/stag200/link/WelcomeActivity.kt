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
 * Стартовые экраны:
 *   1) выбор языка (English / Русский)
 *   2) приветствие + страна использования
 * Отправляет уведомление автору на почту (Web3Forms).
 */
class WelcomeActivity : ComponentActivity() {

    private val prefs by lazy { getSharedPreferences("stag", Context.MODE_PRIVATE) }

    private var lang = "en"                 // en | ru
    private lateinit var countryInput: AutoCompleteTextView

    private val countriesRu = arrayOf(
        "Россия", "Беларусь", "Казахстан", "Украина", "Молдова", "Армения", "Грузия",
        "Узбекистан", "Кыргызстан", "Таджикистан", "Азербайджан", "Литва", "Латвия",
        "Эстония", "Польша", "Германия", "Франция", "Италия", "Испания", "Португалия",
        "Чехия", "Словакия", "Венгрия", "Румыния", "Болгария", "Сербия", "Хорватия",
        "Турция", "Греция", "Израиль", "ОАЭ", "Египет", "Индия", "Китай", "Япония",
        "Корея", "США", "Канада", "Мексика", "Бразилия", "Аргентина", "Чили", "Перу",
        "Австралия", "Новая Зеландия", "ЮАР", "Другая страна"
    )

    private val countriesEn = arrayOf(
        "Russia", "Belarus", "Kazakhstan", "Ukraine", "Moldova", "Armenia", "Georgia",
        "Uzbekistan", "Kyrgyzstan", "Tajikistan", "Azerbaijan", "Lithuania", "Latvia",
        "Estonia", "Poland", "Germany", "France", "Italy", "Spain", "Portugal",
        "Czechia", "Slovakia", "Hungary", "Romania", "Bulgaria", "Serbia", "Croatia",
        "Turkey", "Greece", "Israel", "UAE", "Egypt", "India", "China", "Japan",
        "Korea", "USA", "Canada", "Mexico", "Brazil", "Argentina", "Chile", "Peru",
        "Australia", "New Zealand", "South Africa", "Other country"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lang = prefs.getString("lang", null) ?: ""
        val country = prefs.getString("country", null)
        when {
            lang.isEmpty() -> showLanguage()
            country == null -> showCountry()
            else -> {
                // если уведомление так и не ушло — пробуем ещё раз в фоне
                if (!prefs.getBoolean("mail_ok", false)) {
                    Thread { sendMail(country) }.start()
                }
                goMain()
            }
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun base(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Color.parseColor("#0B1220"))
        setPadding(dp(22), dp(40), dp(22), dp(22))
        gravity = Gravity.CENTER_HORIZONTAL
    }

    private fun title(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 28f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun subtitle(text: String, top: Int = 6, bottom: Int = 26) = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#9FB0CC"))
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(0, dp(top), 0, dp(bottom))
    }

    private fun bigButton(text: String, color: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 19f
        setTextColor(Color.WHITE)
        setBackgroundColor(Color.parseColor(color))
        setOnClickListener { onClick() }
    }

    // ─────────────────────────── шаг 1: язык ───────────────────────────

    private fun showLanguage() {
        val root = base()
        root.addView(title("STAG-200 Link"))
        root.addView(subtitle("Choose your language · Выберите язык", 8, 40))

        root.addView(bigButton("Русский", "#2F6FE4") {
            prefs.edit().putString("lang", "ru").apply()
            lang = "ru"
            showCountry()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60)))

        root.addView(TextView(this).apply { setPadding(0, dp(12), 0, 0) })

        root.addView(bigButton("English", "#1FA855") {
            prefs.edit().putString("lang", "en").apply()
            lang = "en"
            showCountry()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60)))

        setContentView(root)
    }

    // ─────────────────────────── шаг 2: страна ───────────────────────────

    private fun showCountry() {
        val ru = lang == "ru"
        val root = base()

        root.addView(title(if (ru) "Добро пожаловать!" else "Welcome!"))
        root.addView(
            subtitle(
                if (ru) "STAG-200 Link — мониторинг ГБО STAG-200 GoFast"
                else "STAG-200 Link — LPG monitor for STAG-200 GoFast",
                8, 32
            )
        )

        root.addView(TextView(this).apply {
            text = if (ru) "В какой стране вы используете приложение?"
            else "Which country are you using the app in?"
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 0, 0, dp(10))
        })

        countryInput = AutoCompleteTextView(this).apply {
            hint = if (ru) "Начните вводить: Россия, Казахстан…"
            else "Start typing: Russia, Germany…"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#6B7A90"))
            textSize = 16f
            inputType = InputType.TYPE_CLASS_TEXT
            setBackgroundColor(Color.parseColor("#161F2E"))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setAdapter(
                ArrayAdapter(
                    this@WelcomeActivity,
                    android.R.layout.simple_dropdown_item_1line,
                    if (ru) countriesRu else countriesEn
                )
            )
            threshold = 1
        }
        root.addView(countryInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        root.addView(TextView(this).apply {
            text = if (ru)
                "Страна нужна, чтобы автор знал географию использования и учитывал её в настройках " +
                        "(давление газа, пороги скорости)."
            else
                "The country helps the author understand where the app is used and tune the " +
                        "defaults (gas pressure, speed limits)."
            setTextColor(Color.parseColor("#6B7A90"))
            textSize = 11f
            setPadding(0, dp(8), 0, dp(22))
        })

        root.addView(
            bigButton(if (ru) "Продолжить" else "Continue", "#2F6FE4") { onContinue() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54))
        )

        root.addView(TextView(this).apply {
            text = if (ru)
                "Данные отправляются один раз: страна, модель устройства и версия приложения. " +
                        "Больше ничего не собирается."
            else
                "Sent once: country, device model and app version. Nothing else is collected."
            setTextColor(Color.parseColor("#4A5568"))
            textSize = 10f
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        })

        setContentView(root)
    }

    private fun onContinue() {
        val country = countryInput.text.toString().trim()
        if (country.isEmpty()) {
            countryInput.error = if (lang == "ru") "Укажите страну" else "Enter a country"
            return
        }
        prefs.edit().putString("country", country).apply()
        Thread { sendMail(country) }.start()
        goMain()
    }

    private fun goMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun appVersion(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    /** Отправка уведомления автору через Web3Forms. */
    private fun sendMail(country: String) {
        if (WEB3FORMS_KEY.startsWith("ВАШ") || WEB3FORMS_KEY.isBlank()) {
            toast(if (lang == "ru") "ключ не задан" else "key not set")
            return
        }
        try {
            val conn = URL("https://api.web3forms.com/submit").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 20000
            conn.readTimeout = 20000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            // Web3Forms блокирует запросы без браузерного User-Agent
            conn.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
            )

            val json = JSONObject().apply {
                put("access_key", WEB3FORMS_KEY)
                put("subject", "STAG-200 Link: new install — $country")
                put("from_name", "STAG-200 Link")
                put("Страна / Country", country)
                put("Язык / Language", lang)
                put("Устройство", "${Build.MANUFACTURER} ${Build.MODEL}")
                put("Android", Build.VERSION.RELEASE ?: "?")
                put("Версия", appVersion())
                put("Дата", SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US).format(Date()))
            }

            OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(json.toString()) }
            val code = conn.responseCode
            val body = try {
                conn.inputStream?.bufferedReader()?.readText() ?: ""
            } catch (_: Exception) {
                conn.errorStream?.bufferedReader()?.readText() ?: ""
            }
            conn.disconnect()

            val ok = code in 200..299 && body.contains("\"success\":true") ||
                    body.contains("\"success\": true")
            prefs.edit().putBoolean("mail_ok", ok).apply()
            val msg = if (ok) {
                if (lang == "ru") "✓ уведомление отправлено" else "✓ notification sent"
            } else {
                if (lang == "ru") "✗ не отправлено ($code)" else "✗ not sent ($code)"
            }
            toast(msg)
            if (!ok) prefs.edit().putBoolean("mail_failed", true)
                .putString("mail_err", "code=$code body=${body.take(120)}").apply()
        } catch (e: Exception) {
            prefs.edit().putBoolean("mail_failed", true)
                .putString("mail_err", e.javaClass.simpleName + ": " + (e.message ?: "")).apply()
            toast(if (lang == "ru") "✗ сеть: ${e.javaClass.simpleName}" else "✗ network: ${e.javaClass.simpleName}")
        }
    }

    private fun toast(text: String) {
        runOnUiThread {
            android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        /**
         * Ключ Web3Forms (бесплатный, привязан к dmitriyvulov@gmail.com).
         * Получить: https://web3forms.com/ → ввести почту → ключ придёт на неё.
         */
        private const val WEB3FORMS_KEY = "6091fc7b-9eac-4c00-8b3b-8ed7cc87d827"
    }
}
