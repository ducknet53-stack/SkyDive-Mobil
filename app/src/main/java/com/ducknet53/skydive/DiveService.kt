package com.ducknet53.skydive

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.Locale

data class NodeItem(
    val index: Int, val text: String, val desc: String, val cls: String,
    val clickable: Boolean, val editable: Boolean, val password: Boolean,
    val bounds: Rect, val node: AccessibilityNodeInfo
)

class DiveService : AccessibilityService() {

    companion object {
        @Volatile var instance: DiveService? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var bubble: TextView? = null
    private var panel: LinearLayout? = null
    private var panelLog: TextView? = null
    private var panelInput: EditText? = null
    private var confirmRow: LinearLayout? = null
    private var confirmText: TextView? = null
    private var confirmCallback: ((Boolean) -> Unit)? = null
    private var highlightView: View? = null
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    private var cursorView: View? = null
    private var cursorX = -1f
    private var cursorY = -1f
    @Volatile private var lastNodes: List<NodeItem> = emptyList()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        initTts()
        Agent.speaker = { speak(it) }
        showBubble()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        removeView(bubble); removeView(panel); removeView(highlightView)
        bubble = null; panel = null; highlightView = null
        recognizer?.destroy()
        tts?.stop(); tts?.shutdown()
        removeView(cursorView); cursorView = null
        super.onDestroy()
    }

    private fun removeView(v: View?) {
        if (v == null) return
        try { wm.removeView(v) } catch (e: Exception) { /* zaten yok */ }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun roundedBg(colors: IntArray, radius: Float): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply { cornerRadius = radius }

    // ---------- Sesli cevap (TTS) ----------

    private fun initTts() {
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val r = tts?.setLanguage(Locale("tr", "TR"))
                ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setSpeechRate(1.05f)
            }
        }
    }

    fun speak(text: String) {
        if (!Prefs.ttsEnabled(this) || !ttsReady) return
        main.post { tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "skydive") }
    }

    // ---------- Kayan imleç ----------

    /** İmleci hedefe kaydırır, varınca halka animasyonu gösterir. Çağıran iş parçacığını bekletir. */
    fun moveCursorTo(targetX: Int, targetY: Int) {
        if (!Settings.canDrawOverlays(this)) return
        val latch = CountDownLatch(1)
        main.post {
            removeView(cursorView)
            val dm = resources.displayMetrics
            val startX = if (cursorX < 0) dm.widthPixels / 2f else cursorX
            val startY = if (cursorY < 0) dm.heightPixels / 2f else cursorY
            var posX = startX; var posY = startY; var ripple = 0f
            val view = object : View(this) {
                private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF0B5FFF.toInt(); style = Paint.Style.STROKE; strokeWidth = dp(2).toFloat()
                }
                private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF38BDF8.toInt(); style = Paint.Style.STROKE; strokeWidth = dp(3).toFloat()
                }
                override fun onDraw(canvas: Canvas) {
                    if (ripple > 0f) canvas.drawCircle(posX, posY, ripple, ring)
                    val u = dp(1).toFloat()
                    val path = Path().apply {
                        moveTo(posX, posY)
                        lineTo(posX, posY + 30 * u)
                        lineTo(posX + 9 * u, posY + 23 * u)
                        lineTo(posX + 14 * u, posY + 36 * u)
                        lineTo(posX + 20 * u, posY + 33 * u)
                        lineTo(posX + 15 * u, posY + 21 * u)
                        lineTo(posX + 26 * u, posY + 21 * u)
                        close()
                    }
                    canvas.drawPath(path, fill)
                    canvas.drawPath(path, stroke)
                }
                fun setPos(x: Float, y: Float, r: Float) { posX = x; posY = y; ripple = r; invalidate() }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START }
            try { wm.addView(view, params); cursorView = view }
            catch (e: Exception) { latch.countDown(); return@post }
            val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 480
                interpolator = android.view.animation.AccelerateDecelerateInterpolator()
                addUpdateListener { va ->
                    val t = va.animatedValue as Float
                    view.setPos(startX + (targetX - startX) * t, startY + (targetY - startY) * t, 0f)
                }
            }
            anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    cursorX = targetX.toFloat(); cursorY = targetY.toFloat()
                    val ringAnim = android.animation.ValueAnimator.ofFloat(0f, dp(34).toFloat()).apply {
                        duration = 260
                        addUpdateListener { va -> view.setPos(targetX.toFloat(), targetY.toFloat(), va.animatedValue as Float) }
                    }
                    ringAnim.addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(a2: android.animation.Animator) {
                            latch.countDown()
                            main.postDelayed({ removeView(view); if (cursorView === view) cursorView = null }, 500)
                        }
                    })
                    ringAnim.start()
                }
            })
            anim.start()
        }
        latch.await(1600, TimeUnit.MILLISECONDS)
    }

    // ---------- Yüzen baloncuk + panel ----------

    fun showBubble() {
        if (bubble != null) return
        if (!Settings.canDrawOverlays(this)) return
        val b = TextView(this).apply {
            text = "◉"
            textSize = 26f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = roundedBg(intArrayOf(0xFF0B5FFF.toInt(), 0xFF38BDF8.toInt()), dp(28).toFloat())
            elevation = dp(8).toFloat()
        }
        val params = WindowManager.LayoutParams(
            dp(56), dp(56),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(16); y = dp(180) }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        b.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY; startX = params.x; startY = params.y; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).toInt(); val dy = (ev.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > dp(8)) moved = true
                    params.x = startX + dx; params.y = startY + dy
                    try { wm.updateViewLayout(b, params) } catch (e: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) togglePanel(); true }
                else -> false
            }
        }
        try { wm.addView(b, params); bubble = b } catch (e: Exception) { /* izin yok */ }
    }

    private fun togglePanel() {
        if (panel != null) { removeView(panel); panel = null; return }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = roundedBg(intArrayOf(0xF20A0F1E.toInt(), 0xF2111B33.toInt()), dp(20).toFloat())
            elevation = dp(12).toFloat()
        }
        root.addView(TextView(this).apply {
            text = "SkyDive Mobil"; textSize = 17f; setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Ne yapmamı istersin? Örn: YouTube aç, aşağı kaydır"
            textSize = 12f; setTextColor(0xFF9FB3C8.toInt())
        })
        val input = EditText(this).apply {
            hint = "Komutunu yaz…"; setTextColor(Color.WHITE); setHintTextColor(0xFF7C8DA6.toInt())
            textSize = 15f; maxLines = 2
            background = roundedBg(intArrayOf(0xFF16213D.toInt(), 0xFF16213D.toInt()), dp(12).toFloat())
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        panelInput = input
        root.addView(input, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val logView = TextView(this).apply {
            textSize = 12.5f; setTextColor(0xFFD7E3F4.toInt())
            text = "Hazırım."
        }
        panelLog = logView
        val scroll = ScrollView(this).apply { addView(logView) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, dp(110)).apply { topMargin = dp(8) })

        val cRow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val cText = TextView(this).apply { setTextColor(0xFFFFC857.toInt()); textSize = 13f }
        confirmText = cText; cRow.addView(cText)
        val cBtns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cBtns.addView(smallButton("Evet, yap") { answerConfirm(true) })
        cBtns.addView(smallButton("Hayır") { answerConfirm(false) })
        cRow.addView(cBtns)
        confirmRow = cRow
        root.addView(cRow)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(smallButton("🎤 Söyle") { startListening() })
        row.addView(smallButton("▶ Başlat") { runFromPanel() })
        row.addView(smallButton("■ Durdur") { Agent.stop(); panelAppend("Durdurma istendi.") })
        row.addView(smallButton("Kapat") { togglePanel() })
        root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val width = (resources.displayMetrics.widthPixels * 0.92).toInt()
        val params = WindowManager.LayoutParams(
            width, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(70)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        try { wm.addView(root, params); panel = root } catch (e: Exception) { panel = null }
    }

    private fun smallButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label; textSize = 13f; setTextColor(Color.WHITE); isAllCaps = false
            background = roundedBg(intArrayOf(0xFF1D4ED8.toInt(), 0xFF0EA5E9.toInt()), dp(12).toFloat())
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) }
            setOnClickListener { onClick() }
        }

    private fun panelAppend(line: String) {
        main.post {
            val tv = panelLog ?: return@post
            tv.text = (tv.text.toString() + "\n" + line).takeLast(3000)
        }
    }

    private fun answerConfirm(ok: Boolean) {
        confirmRow?.visibility = View.GONE
        val cb = confirmCallback; confirmCallback = null
        cb?.invoke(ok)
    }

    private fun runFromPanel() {
        val goal = panelInput?.text?.toString()?.trim().orEmpty()
        if (goal.isEmpty()) { panelAppend("Önce komut yaz ya da 🎤 ile söyle."); return }
        panelAppend("—")
        Agent.run(this, goal, { panelAppend(it) }, { question, cb ->
            main.post {
                if (panel == null) togglePanel()
                confirmText?.text = question
                confirmRow?.visibility = View.VISIBLE
                confirmCallback = cb
            }
        })
        // Paneli kapat ki hedef uygulama görünsün; baloncuk kalır.
        main.postDelayed({ if (panel != null) togglePanel() }, 600)
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            panelAppend("Bu telefonda ses tanıma yok. Komutu yazarak ver."); return
        }
        main.post {
            recognizer?.destroy()
            val sr = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { panelAppend("Dinliyorum… konuş.") }
                override fun onResults(results: Bundle?) {
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val said = list?.firstOrNull().orEmpty()
                    if (said.isBlank()) { panelAppend("Anlayamadım, tekrar dene."); return }
                    panelInput?.setText(said)
                    panelAppend("Duydum: $said")
                    runFromPanel()
                }
                override fun onError(error: Int) {
                    panelAppend("Ses tanıma hatası ($error). Mikrofon iznini ana ekrandan ver, ya da yazarak dene.")
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(r: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            try { sr.startListening(intent) } catch (e: Exception) {
                panelAppend("Mikrofon açılamadı: ${e.message}")
            }
        }
    }

    // ---------- Ekranı okuma ----------

    fun snapshot(): List<NodeItem> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = mutableListOf<NodeItem>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < 500 && out.size < 140) {
            val node = stack.removeLast()
            visited++
            for (i in node.childCount - 1 downTo 0) {
                node.getChild(i)?.let { stack.add(it) }
            }
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val editable = node.isEditable
            if (text.isEmpty() && desc.isEmpty() && !node.isClickable && !editable) continue
            val bounds = Rect(); node.getBoundsInScreen(bounds)
            if (bounds.width() <= 0 || bounds.height() <= 0) continue
            out.add(NodeItem(out.size, text, desc, node.className?.toString()?.substringAfterLast('.') ?: "",
                node.isClickable, editable, node.isPassword, bounds, node))
        }
        lastNodes = out
        return out
    }

    fun snapshotText(): String {
        val pkg = rootInActiveWindow?.packageName?.toString() ?: "?"
        val nodes = snapshot()
        if (nodes.isEmpty()) return "Uygulama: $pkg\n(Ekran okunamadı; wait ya da back dene.)"
        val sb = StringBuilder("Uygulama: $pkg\n")
        for (n in nodes) {
            val label = listOf(n.text, n.desc).filter { it.isNotBlank() }.joinToString(" / ")
            val flags = buildList {
                if (n.clickable) add("tıklanabilir")
                if (n.editable) add(if (n.password) "şifre alanı" else "yazı alanı")
            }.joinToString(",")
            sb.append("[${n.index}] \"${label.take(90)}\" ${n.cls}")
            if (flags.isNotEmpty()) sb.append(" ($flags)")
            sb.append(" @${n.bounds.centerX()},${n.bounds.centerY()}\n")
        }
        return sb.toString()
    }

    private fun findByText(query: String): NodeItem? {
        val q = query.lowercase(Locale("tr", "TR")).trim()
        val nodes = snapshot()
        return nodes.firstOrNull { it.text.lowercase(Locale("tr", "TR")) == q || it.desc.lowercase(Locale("tr", "TR")) == q }
            ?: nodes.firstOrNull {
                it.text.lowercase(Locale("tr", "TR")).contains(q) ||
                it.desc.lowercase(Locale("tr", "TR")).contains(q)
            }
    }

    // ---------- Eylemler ----------

    fun execute(ctx: Context, action: JSONObject): String {
        return try {
            when (action.optString("action")) {
                "back" -> if (performGlobalAction(GLOBAL_ACTION_BACK)) "geri gidildi" else "geri gidilemedi"
                "home" -> if (performGlobalAction(GLOBAL_ACTION_HOME)) "ana ekrana gidildi" else "gidilemedi"
                "recents" -> if (performGlobalAction(GLOBAL_ACTION_RECENTS)) "son uygulamalar açıldı" else "açılamadı"
                "notifications" -> if (performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)) "bildirimler açıldı" else "açılamadı"
                "wait" -> { Thread.sleep(action.optLong("ms", 1200).coerceIn(200, 5000)); "beklendi" }
                "read_screen" -> {
                    val texts = snapshot().map { it.text.ifBlank { it.desc } }
                        .filter { it.isNotBlank() }.distinct().take(18)
                    if (texts.isEmpty()) "Ekranda okunabilir yazı bulamadım."
                    else "Ekranda gördüklerim: " + texts.joinToString(" • ")
                }
                "click" -> {
                    val idx = action.optInt("index", -1)
                    val item = lastNodes.getOrNull(idx) ?: snapshot().getOrNull(idx)
                    if (item == null) "[$idx] numaralı öğe yok" else clickItem(item)
                }
                "click_text" -> {
                    val q = action.optString("text")
                    val item = findByText(q)
                    if (item == null) "'$q' ekranda bulunamadı" else clickItem(item)
                }
                "show" -> {
                    val idx = action.optInt("index", -1)
                    val item = lastNodes.getOrNull(idx) ?: snapshot().getOrNull(idx)
                    if (item == null) "işaretlenecek öğe yok"
                    else { highlight(item.bounds, action.optString("label", "işte burada")); "işaretledim: ${item.text.ifBlank { item.desc }}" }
                }
                "show_text" -> {
                    val q = action.optString("text")
                    val item = findByText(q)
                    if (item == null) "'$q' ekranda bulunamadı"
                    else { highlight(item.bounds, q); "işaretledim: $q" }
                }
                "set_text" -> {
                    val idx = action.optInt("index", -1)
                    val item = lastNodes.getOrNull(idx) ?: snapshot().getOrNull(idx)
                    if (item == null) "yazı alanı bulunamadı" else setText(item, action.optString("text"))
                }
                "type_focused" -> {
                    val nodes = snapshot()
                    val target = nodes.firstOrNull { it.editable && it.node.isFocused }
                        ?: nodes.firstOrNull { it.editable }
                    if (target == null) "Ekranda yazı alanı yok. Önce yazı alanına tıkla."
                    else setText(target, action.optString("text"))
                }
                "scroll" -> scroll(action.optString("direction", "down"))
                "open_app" -> openApp(ctx, action.optString("name"))
                else -> "bilinmeyen eylem: ${action.optString("action")}"
            }
        } catch (e: Exception) {
            "başarısız: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun clickItem(item: NodeItem): String {
        moveCursorTo(item.bounds.centerX(), item.bounds.centerY())
        var node: AccessibilityNodeInfo? = item.node
        var hops = 0
        while (node != null && hops < 6) {
            if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return "tıklandı: ${item.text.ifBlank { item.desc }}"
            }
            node = node.parent; hops++
        }
        return if (tap(item.bounds.centerX(), item.bounds.centerY()))
            "dokunuldu: ${item.text.ifBlank { item.desc }}" else "tıklanamadı"
    }

    private fun setText(item: NodeItem, text: String): String {
        if (item.password) return "Bu bir şifre alanı; şifreni kendin yazmalısın, ben yazmam."
        item.node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (item.node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "yazıldı: ${text.take(40)}"
        // Yedek: panoya koy + yapıştır
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("skydive", text))
        return if (item.node.performAction(AccessibilityNodeInfo.ACTION_PASTE)) "yapıştırıldı: ${text.take(40)}"
        else "yazılamadı"
    }

    private fun scroll(direction: String): String {
        val root = rootInActiveWindow
        val scrollable = findScrollable(root)
        val actionId = if (direction == "up") AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                       else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        if (scrollable != null && scrollable.performAction(actionId)) return "kaydırıldı ($direction)"
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val y1 = if (direction == "up") dm.heightPixels * 0.30f else dm.heightPixels * 0.75f
        val y2 = if (direction == "up") dm.heightPixels * 0.75f else dm.heightPixels * 0.30f
        return if (swipe(cx, y1, cx, y2)) "kaydırıldı ($direction)" else "kaydırılamadı"
    }

    private fun findScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            findScrollable(node.getChild(i))?.let { return it }
        }
        return null
    }

    private fun tap(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 90)).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 320)).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun openApp(ctx: Context, nameRaw: String): String {
        val name = nameRaw.lowercase(Locale("tr", "TR")).trim()
        val known = mapOf(
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "chrome" to "com.android.chrome",
            "ayarlar" to "com.android.settings",
            "settings" to "com.android.settings",
            "instagram" to "com.instagram.android",
            "tiktok" to "com.zhiliaoapp.musically",
            "gmail" to "com.google.android.gm",
            "haritalar" to "com.google.android.apps.maps",
            "maps" to "com.google.android.apps.maps",
            "kamera" to "com.android.camera",
            "telegram" to "org.telegram.messenger",
            "spotify" to "com.spotify.music",
            "play store" to "com.android.vending",
            "galeri" to "com.miui.gallery",
            "fotoğraflar" to "com.google.android.apps.photos",
            "telefon" to "com.google.android.dialer",
            "mesajlar" to "com.google.android.apps.messaging",
            "saat" to "com.google.android.deskclock",
            "hesap makinesi" to "com.miui.calculator",
            "dosyalar" to "com.google.android.documentsui",
            "takvim" to "com.google.android.calendar"
        )
        val pm = ctx.packageManager
        known[name]?.let { pkg ->
            pm.getLaunchIntentForPackage(pkg)?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(intent)
                return "$nameRaw açıldı"
            }
        }
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcher, 0)
        val match = apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase(Locale("tr", "TR")) == name
        } ?: apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase(Locale("tr", "TR")).contains(name)
        }
        if (match == null) return "'$nameRaw' uygulaması bulunamadı"
        val intent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return "'$nameRaw' açılamadı"
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return "${match.loadLabel(pm)} açıldı"
    }

    // ---------- İşaretleme (öğretme modu) ----------

    private fun highlight(bounds: Rect, label: String) {
        moveCursorTo(bounds.centerX(), bounds.centerY())
        main.post {
            removeView(highlightView)
            if (!Settings.canDrawOverlays(this)) return@post
            val v = object : View(this) {
                private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFFC857.toInt(); style = Paint.Style.STROKE; strokeWidth = dp(3).toFloat()
                }
                private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; textSize = dp(15).toFloat()
                    setShadowLayer(6f, 0f, 2f, Color.BLACK)
                }
                override fun onDraw(canvas: Canvas) {
                    val r = Rect(bounds).apply { inset(-dp(6), -dp(6)) }
                    canvas.drawRoundRect(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(),
                        r.bottom.toFloat(), dp(14).toFloat(), dp(14).toFloat(), stroke)
                    val labelY = if (r.top > dp(40)) r.top - dp(10).toFloat() else r.bottom + dp(24).toFloat()
                    canvas.drawText("↓ $label", r.left.toFloat().coerceAtLeast(dp(8).toFloat()), labelY, textPaint)
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START }
            try {
                wm.addView(v, params); highlightView = v
                main.postDelayed({ removeView(v); if (highlightView === v) highlightView = null }, 4500)
            } catch (e: Exception) { /* izin yoksa işaretleme yok */ }
        }
    }
}
