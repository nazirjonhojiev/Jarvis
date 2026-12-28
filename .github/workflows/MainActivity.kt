package com.example.jarvis

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val bg = Color.rgb(5, 10, 20)
    private val panel = Color.rgb(13, 25, 39)
    private val cyan = Color.rgb(46, 230, 214)
    private val white = Color.WHITE
    private lateinit var chat: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var orb: TextView
    private lateinit var status: TextView
    private var tts: TextToSpeech? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("jarvis", MODE_PRIVATE) }
    private val history = mutableListOf<JSONObject>()
    private val locale = Locale("ru", "RU")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) tts?.language = locale
        }
        buildUi()
        restoreHistory()
        if (history.isEmpty()) addMessage("JARVIS", "Система запущена. Здравствуйте, сэр.")
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(12))
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "JARVIS"
            textSize = 23f
            letterSpacing = .18f
            setTextColor(cyan)
            typeface = Typeface.DEFAULT_BOLD
        }
        status = TextView(this).apply {
            text = "  ONLINE"
            textSize = 11f
            setTextColor(Color.rgb(120, 220, 190))
        }
        header.addView(title)
        header.addView(status)
        val settings = TextView(this).apply {
            text = "⚙"
            textSize = 25f
            setTextColor(white)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setOnClickListener { showSettings() }
        }
        header.addView(settings, LinearLayout.LayoutParams(0, dp(42), 1f))
        root.addView(header)

        orb = TextView(this).apply {
            text = "J"
            textSize = 36f
            gravity = Gravity.CENTER
            setTextColor(cyan)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(8, 34, 48))
                setStroke(dp(3), cyan)
            }
            elevation = dp(8).toFloat()
        }
        val orbWrap = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(14))
            addView(orb, LinearLayout.LayoutParams(dp(104), dp(104)))
        }
        root.addView(orbWrap)

        scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        chat = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(12))
        }
        scroll.addView(chat)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val compose = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        input = EditText(this).apply {
            hint = "Сообщение..."
            setHintTextColor(Color.GRAY)
            setTextColor(white)
            textSize = 16f
            singleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            setBackgroundColor(Color.TRANSPARENT)
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { sendFromInput(); true } else false
            }
        }
        val send = actionButton("➤") { sendFromInput() }
        compose.addView(input, LinearLayout.LayoutParams(0, dp(54), 1f))
        compose.addView(send, LinearLayout.LayoutParams(dp(58), dp(48)))
        root.addView(compose)

        root.addView(actionButton("🎙  ГОВОРИТЬ") { listen() },
            LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        root.addView(actionButton("КЛЮЧ API И НАСТРОЙКИ") { showSettings() },
            LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })

        setContentView(root)
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 13f
        setTextColor(white)
        isAllCaps = false
        background = rounded(Color.rgb(36, 54, 69), dp(12))
        setOnClickListener { action() }
    }

    private fun addMessage(who: String, text: String) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(if (who == "Вы") Color.rgb(14, 38, 52) else panel, dp(14))
        }
        val label = TextView(this).apply {
            this.text = who.uppercase(locale)
            textSize = 10f
            setTextColor(if (who == "Вы") cyan else Color.LTGRAY)
            typeface = Typeface.DEFAULT_BOLD
        }
        val body = TextView(this).apply {
            this.text = text
            textSize = 16f
            setTextColor(white)
            setTextIsSelectable(true)
            setPadding(0, dp(4), 0, 0)
        }
        card.addView(label)
        card.addView(body)
        chat.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(9)
        })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun sendFromInput() {
        val text = input.text.toString().trim()
        if (text.isNotEmpty()) {
            input.setText("")
            send(text)
        }
    }

    private fun send(text: String) {
        addMessage("Вы", text)
        saveLine("Вы", text)
        handleCommand(text.trim())
    }

    private fun handleCommand(original: String) {
        val c = original.lowercase(locale)
        when {
            c.startsWith("запомни ") -> {
                val item = original.substringAfter(" ", "")
                val memories = prefs.getString("memory", "").orEmpty()
                prefs.edit().putString("memory", (memories + "\n• " + item).trim()).apply()
                reply("Сохранил в памяти.")
            }
            "что ты помнишь" in c -> reply(prefs.getString("memory", "").orEmpty().ifBlank { "Пока память пуста." })
            c == "забудь всё" || c == "забудь все" -> {
                prefs.edit().remove("memory").apply()
                reply("Локальная память очищена.")
            }
            "мои задачи" in c -> reply(prefs.getString("tasks", "").orEmpty().ifBlank { "Список задач пуст." })
            c.startsWith("добавь задачу ") -> {
                val old = prefs.getString("tasks", "").orEmpty()
                prefs.edit().putString("tasks", (old + "\n• " + original.substringAfter("добавь задачу ")).trim()).apply()
                reply("Задача добавлена.")
            }
            "удали задачи" in c -> {
                prefs.edit().remove("tasks").apply()
                reply("Список задач очищен.")
            }
            "новый чат" in c -> {
                history.clear()
                prefs.edit().remove("history").apply()
                chat.removeAllViews()
                reply("Новый диалог начат.")
            }
            "заряд" in c || "батаре" in c -> {
                val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
                reply("Уровень заряда: ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)}%.")
            }
            "который час" in c || "сколько времени" in c ->
                reply("Сейчас ${SimpleDateFormat("HH:mm", locale).format(Date())}.")
            "какая дата" in c || "какое сегодня число" in c ->
                reply("Сегодня ${SimpleDateFormat("d MMMM yyyy", locale).format(Date())}.")
            "открой настройки" in c -> launch(Intent(Settings.ACTION_SETTINGS), "Открываю настройки.")
            "открой wi-fi" in c || "открой вайфай" in c ->
                launch(Intent(Settings.ACTION_WIFI_SETTINGS), "Открываю настройки Wi-Fi.")
            "открой bluetooth" in c || "открой блютуз" in c ->
                launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Открываю настройки Bluetooth.")
            "открой телефон" in c || c == "звони" || c.startsWith("позвони") || c.startsWith("звони") ->
                launch(Intent(Intent.ACTION_DIAL), "Открываю приложение телефона. Выберите контакт и подтвердите вызов.")
            "открой сообщения" in c ->
                launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING), "Открываю сообщения.")
            "открой календарь" in c ->
                launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR), "Открываю календарь.")
            "ютуб" in c || "youtube" in c ->
                launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://youtube.com")), "Открываю YouTube.")
            "таймер" in c -> {
                val n = Regex("\\d+").find(c)?.value?.toIntOrNull() ?: 1
                val seconds = when {
                    "сек" in c -> n
                    "час" in c -> n * 3600
                    else -> n * 60
                }
                launch(Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false), "Открываю установку таймера.")
            }
            c.startsWith("найди ") -> {
                val q = original.substringAfter("найди ").trim()
                launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(q)}")), "Ищу: $q")
            }
            c == "привет" || c.startsWith("привет ") -> reply("Здравствуйте, сэр.")
            else -> askClaude(original)
        }
    }

    private fun askClaude(question: String) {
        val key = prefs.getString("api_key", "").orEmpty()
        if (key.isBlank()) {
            reply("Для работы ИИ добавьте Anthropic API key в настройках.")
            return
        }
        status.text = "  THINKING..."
        orb.animate().scaleX(1.12f).scaleY(1.12f).setDuration(350).start()
        val conversation = JSONArray()
        history.takeLast(12).forEach { conversation.put(it) }
        conversation.put(JSONObject().put("role", "user").put("content", question))

        worker.execute {
            val result = try {
                val conn = (URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 60000
                    doOutput = true
                    setRequestProperty("content-type", "application/json")
                    setRequestProperty("x-api-key", key)
                    setRequestProperty("anthropic-version", "2023-06-01")
                }
                val system = """
                    Ты JARVIS — персональный интеллектуальный ассистент.
                    Обращайся к пользователю уважительно, но естественно.
                    Отвечай на языке пользователя, обычно по-русски.
                    Будь точным, практичным и не выдумывай выполненные действия.
                    Ты не можешь сам совершать звонки или управлять телефоном, если приложение не предоставило такую функцию.
                    Долговременная память пользователя: ${prefs.getString("memory", "").orEmpty()}
                    Текущие задачи: ${prefs.getString("tasks", "").orEmpty()}
                """.trimIndent()
                val payload = JSONObject()
                    .put("model", prefs.getString("model", "claude-sonnet-4-20250514"))
                    .put("max_tokens", 1200)
                    .put("system", system)
                    .put("messages", conversation)
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream.bufferedReader().use { it.readText() }
                if (code !in 200..299) {
                    val detail = try { JSONObject(raw).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                    "Ошибка Anthropic API ($code): ${detail ?: raw.take(250)}"
                } else {
                    val blocks = JSONObject(raw).getJSONArray("content")
                    (0 until blocks.length()).mapNotNull { i ->
                        blocks.optJSONObject(i)?.takeIf { it.optString("type") == "text" }?.optString("text")
                    }.joinToString("\n").ifBlank { "Не удалось получить текстовый ответ." }
                }
            } catch (e: Exception) {
                "Не удалось подключиться к ИИ: ${e.localizedMessage ?: "проверьте интернет"}"
            }
            runOnUiThread {
                status.text = "  ONLINE"
                orb.animate().scaleX(1f).scaleY(1f).setDuration(250).start()
                history.add(JSONObject().put("role", "user").put("content", question))
                history.add(JSONObject().put("role", "assistant").put("content", result))
                persistHistory()
                reply(result)
            }
        }
    }

    private fun reply(text: String) {
        addMessage("JARVIS", text)
        saveLine("JARVIS", text)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }

    private fun saveLine(who: String, text: String) {
        val old = prefs.getString("visible_log", "").orEmpty()
        prefs.edit().putString("visible_log", (old + "\n$who: $text").takeLast(12000)).apply()
    }

    private fun persistHistory() {
        val array = JSONArray()
        history.takeLast(24).forEach { array.put(it) }
        prefs.edit().putString("api_history", array.toString()).apply()
    }

    private fun restoreHistory() {
        val raw = prefs.getString("visible_log", "").orEmpty()
        raw.lines().filter { it.isNotBlank() }.forEach { line ->
            val split = line.indexOf(": ")
            if (split > 0) addMessage(line.substring(0, split), line.substring(split + 2))
        }
        try {
            val arr = JSONArray(prefs.getString("api_history", "[]"))
            for (i in 0 until arr.length()) history.add(arr.getJSONObject(i))
        } catch (_: Exception) { }
    }

    private fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Говорите, сэр")
        }
        try {
            status.text = "  LISTENING..."
            startActivityForResult(intent, 101)
        } catch (_: Exception) {
            status.text = "  ONLINE"
            reply("На устройстве не найден сервис распознавания речи.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 101) {
            status.text = "  ONLINE"
            if (resultCode == RESULT_OK) {
                val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spoken.isNullOrBlank()) send(spoken)
            }
        }
    }

    private fun launch(intent: Intent, message: String) {
        try {
            startActivity(intent)
            reply(message)
        } catch (_: Exception) { reply("Не удалось открыть нужное приложение.") }
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val key = EditText(this).apply {
            hint = "Anthropic API key"
            setSingleLine(true)
            setText(prefs.getString("api_key", ""))
        }
        val model = EditText(this).apply {
            hint = "Модель Claude"
            setSingleLine(true)
            setText(prefs.getString("model", "claude-sonnet-4-20250514"))
        }
        box.addView(key)
        box.addView(model)
        AlertDialog.Builder(this)
            .setTitle("Настройки JARVIS")
            .setMessage("Ключ хранится локально на этом устройстве. Не публикуйте APK с личным ключом.")
            .setView(box)
            .setPositiveButton("Сохранить") { _, _ ->
                prefs.edit()
                    .putString("api_key", key.text.toString().trim())
                    .putString("model", model.text.toString().trim().ifBlank { "claude-sonnet-4-20250514" })
                    .apply()
                reply("Настройки сохранены.")
            }
            .setNeutralButton("Очистить ключ") { _, _ ->
                prefs.edit().remove("api_key").apply()
                reply("Ключ удалён.")
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        worker.shutdown()
        super.onDestroy()
    }
}
