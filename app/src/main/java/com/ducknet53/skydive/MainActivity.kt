package com.ducknet53.skydive

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var logText: TextView
    private lateinit var commandInput: EditText
    private lateinit var keyInput: EditText
    private lateinit var modelInput: EditText
    private lateinit var providerSpinner: Spinner

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bg(colors: IntArray, radius: Int = 16): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            cornerRadius = dp(radius).toFloat()
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = bg(intArrayOf(0xFF111B33.toInt(), 0xFF0D1528.toInt()))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    }

    private fun title(text: String, size: Float = 16f): TextView = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD)
    }

    private fun body(text: String): TextView = TextView(this).apply {
        this.text = text; textSize = 13.5f; setTextColor(0xFFB9C9DE.toInt())
        setLineSpacing(0f, 1.25f)
    }

    private fun actionButton(label: String, primary: Boolean = true, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label; textSize = 14f; isAllCaps = false; setTextColor(Color.WHITE)
            background = if (primary)
                bg(intArrayOf(0xFF1D4ED8.toInt(), 0xFF0EA5E9.toInt()), 12)
            else bg(intArrayOf(0xFF24324F.toInt(), 0xFF24324F.toInt()), 12)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            setOnClickListener { onClick() }
        }

    private fun input(hintText: String, password: Boolean = false): EditText = EditText(this).apply {
        hint = hintText; setTextColor(Color.WHITE); setHintTextColor(0xFF7C8DA6.toInt())
        textSize = 14.5f
        background = bg(intArrayOf(0xFF16213D.toInt(), 0xFF16213D.toInt()), 12)
        setPadding(dp(12), dp(11), dp(12), dp(11))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(24))
            setBackgroundColor(0xFF0A0F1E.toInt())
        }

        root.addView(title("🪂 SkyDive Mobil", 26f))
        root.addView(body(
            "OpenAI Skydive benzeri ücretsiz mobil ajan. Ekranı okur, tıklama/yazma/kaydırma " +
            "işlerini senin yerine yapar. Android'de çalışır; iPhone/iPad'de Apple izin vermediği için çalışmaz."
        ).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6); bottomMargin = dp(14) } })

        // İzinler
        val permCard = card()
        permCard.addView(title("1) İzinleri aç"))
        statusText = body("")
        permCard.addView(statusText)
        permCard.addView(actionButton("Erişilebilirliği aç (ekranı okuma + tıklama)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        permCard.addView(actionButton("Üstte göster izni (yüzen baloncuk)", false) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
        })
        permCard.addView(actionButton("Mikrofon izni (sesli komut)", false) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
        })
        permCard.addView(body(
            "Xiaomi/HyperOS ipucu: Erişilebilirlik listesinde SkyDive Mobil gri görünürse " +
            "Ayarlar → Uygulamalar → SkyDive Mobil → sağ üst ⋮ → \"Kısıtlı ayarlara izin ver\" de, sonra tekrar dene."
        ).apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) } })
        root.addView(permCard)

        // AI beyni
        val aiCard = card()
        aiCard.addView(title("2) Yapay zekâ beyni (ücretsiz)"))
        aiCard.addView(body(
            "Basit komutlar anahtarsız çalışır. Akıllı görevler için ücretsiz Groq anahtarın lazım " +
            "(kart istemez). Anahtar sadece bu telefonda saklanır; sohbete yazma, buraya yapıştır."
        ))
        providerSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Groq", "OpenRouter"))
            setSelection(if (Prefs.provider(this@MainActivity) == "OpenRouter") 1 else 0)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        aiCard.addView(providerSpinner)
        keyInput = input("API anahtarını buraya yapıştır", password = true)
        keyInput.setText(Prefs.apiKey(this))
        aiCard.addView(keyInput)
        modelInput = input("Model")
        modelInput.setText(Prefs.model(this))
        aiCard.addView(modelInput)
        aiCard.addView(actionButton("Kaydet") {
            Prefs.save(this, providerSpinner.selectedItem.toString(),
                keyInput.text.toString(), modelInput.text.toString())
            appendLog("Kaydedildi. Sağlayıcı: ${providerSpinner.selectedItem}, model: ${modelInput.text}")
        })
        aiCard.addView(actionButton("Groq anahtar sayfasını aç (ücretsiz)", false) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys")))
        })
        root.addView(aiCard)

        // Komut
        val cmdCard = card()
        cmdCard.addView(title("3) Komut ver"))
        cmdCard.addView(body("Baloncuktan da verebilirsin: ◉ baloncuğa dokun, 🎤 Söyle de, komutu konuş. İmleç hedefe kayıp tıklar, cevabı da sesli söyler."))
        commandInput = input("Örn: YouTube aç ve aşağı kaydır")
        cmdCard.addView(commandInput)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(actionButton("▶ Başlat") { runCommand(commandInput.text.toString()) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(8); marginEnd = dp(6) }
        })
        row.addView(actionButton("🎤 Söyle", false) { startVoice() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(8); marginEnd = dp(6) }
        })
        row.addView(actionButton("■ Durdur", false) { Agent.stop(); appendLog("Durdurma istendi.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(8) }
        })
        cmdCard.addView(row)
        val ttsButton = actionButton("", false) {}
        fun refreshTts() {
            ttsButton.text = if (Prefs.ttsEnabled(this)) "🔊 Sesli cevap (TTS): Açık" else "🔇 Sesli cevap (TTS): Kapalı"
        }
        ttsButton.setOnClickListener {
            Prefs.setTts(this, !Prefs.ttsEnabled(this)); refreshTts()
            appendLog(if (Prefs.ttsEnabled(this)) "Sesli cevap açıldı." else "Sesli cevap kapatıldı.")
            DiveService.instance?.speak("Sesli cevap açık. Komutunu söyle, imleç gidip tıklasın.")
        }
        refreshTts()
        cmdCard.addView(ttsButton)
        listOf("Ekranda ne var?", "Aşağı kaydır", "Geri git", "Ayarlar aç").forEach { ex ->
            cmdCard.addView(actionButton(ex, false) { commandInput.setText(ex); runCommand(ex) })
        }
        root.addView(cmdCard)

        // Günlük
        val logCard = card()
        logCard.addView(title("Günlük"))
        logText = body("Hazırım. İzinleri açıp bir komut dene.")
        logCard.addView(logText)
        root.addView(logCard)

        root.addView(body(
            "Güvenlik: Gönder/sil/öde gibi tıklamalardan önce sana sorar. Şifre alanına asla yazmaz. " +
            "Durdur her zaman baloncukta. Ekran içeriği, akıllı görevde seçtiğin ücretsiz modele gider; " +
            "anahtarsız komutlarda hiçbir şey telefondan çıkmaz."
        ))

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF0A0F1E.toInt()); addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        DiveService.instance?.showBubble()
    }

    private fun refreshStatus() {
        if (!::statusText.isInitialized) return
        val a11y = DiveService.instance != null
        val overlay = Settings.canDrawOverlays(this)
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        fun mark(ok: Boolean) = if (ok) "✅ açık" else "❌ kapalı"
        statusText.text = "Erişilebilirlik: ${mark(a11y)}\nÜstte göster (baloncuk): ${mark(overlay)}\nMikrofon: ${mark(mic)}"
    }

    private fun appendLog(line: String) {
        runOnUiThread {
            if (::logText.isInitialized)
                logText.text = (logText.text.toString() + "\n" + line).takeLast(4000)
        }
    }

    private fun runCommand(goal: String) {
        appendLog("—")
        Agent.run(this, goal, { appendLog(it) }, { question, cb ->
            runOnUiThread {
                AlertDialog.Builder(this)
                    .setTitle("Onay")
                    .setMessage(question)
                    .setPositiveButton("Evet, yap") { _, _ -> cb(true) }
                    .setNegativeButton("Hayır") { _, _ -> cb(false) }
                    .setOnCancelListener { cb(false) }
                    .show()
            }
        })
    }

    private fun startVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
            appendLog("Önce mikrofon iznini ver, sonra tekrar 🎤 bas.")
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Ne yapmamı istersin?")
        }
        try { startActivityForResult(intent, 42) }
        catch (e: Exception) { appendLog("Ses tanıma açılamadı: ${e.message}") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42 && resultCode == RESULT_OK) {
            val said = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!said.isNullOrBlank()) {
                commandInput.setText(said)
                appendLog("Duydum: $said")
                runCommand(said)
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshStatus()
    }
}
