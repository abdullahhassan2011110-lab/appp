package com.abdullahforai

import android.app.Activity
import android.content.Intent
import android.database.Cursor
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import java.io.File
import java.io.FileOutputStream
import java.io.FileInputStream
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("abdullah_ai", MODE_PRIVATE) }
    private val chatStore by lazy { ChatStore(this) }
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var root: LinearLayout
    private lateinit var messages: LinearLayout
    private lateinit var input: EditText
    private lateinit var sendButton: Button
    private var currentChatId = ""
    private var themeName = "داكن عصري"
    private var modelReady = false
    private var generating = false
    private var chatVisible = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        themeName = prefs.getString("theme", "داكن عصري") ?: "داكن عصري"
        currentChatId = prefs.getString("current_chat", null) ?: "c_${System.currentTimeMillis()}"
        prefs.edit().putString("current_chat", currentChatId).apply()
        chatStore.migrateLegacy(prefs)
        chatStore.ensureChat(currentChatId)
        showSplash()
    }

    private fun showSplash() {
        val splash = column().apply {
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setBackgroundColor(Color.rgb(15, 18, 25))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_abdullah_logo)
            contentDescription = "شعار Abdullah for AI"
        }
        splash.addView(logo, LinearLayout.LayoutParams(dp(112), dp(112)))
        val name = TextView(this).apply {
            text = "Abdullah for AI"
            textSize = 25f
            setTextColor(Color.rgb(238, 242, 248))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(6))
        }
        splash.addView(name)
        val tagline = TextView(this).apply {
            text = "ذكاء اصطناعي يعمل على جهازك"
            textSize = 14f
            setTextColor(Color.rgb(157, 172, 190))
            gravity = Gravity.CENTER
        }
        splash.addView(tagline)
        setContentView(splash)
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing) {
                showChat()
                autoLoadSavedModel()
            }
        }, 750L)
    }

    private fun autoLoadSavedModel() {
        val path = prefs.getString("model_path", null) ?: return
        val file = File(path)
        if (!file.exists() || !file.name.endsWith(".gguf", true)) return
        worker.execute {
            val result = if (NativeLlm.available) NativeLlm.loadModel(file.absolutePath, prefs.getInt("model_context_${file.name}", 1024)) else "تعذر تشغيل مكتبة الذكاء الاصطناعي."
            runOnUiThread {
                modelReady = result == "LOADED"
                if (!isFinishing) showChat()
            }
        }
    }

    private fun showChat() {
        chatVisible = true
        root = column()
        root.setPadding(dp(12), dp(10), dp(12), dp(10))
        root.setBackgroundColor(backgroundColor())
        setContentView(root)

        val header = row()
        header.addView(textButton("القائمة") { showDrawer() })
        header.addView(label("Abdullah for AI", 19f, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(textButton("＋") { newChat() })
        root.addView(header)

        val modelStatus = if (modelReady) {
            "النموذج يعمل دون إنترنت"
        } else {
            "لا يوجد نموذج محمّل — افتح مدير النماذج"
        }
        root.addView(label(modelStatus, 12f, false))

        val scroll = ScrollView(this)
        messages = column()
        messages.setPadding(0, dp(12), 0, dp(12))
        scroll.addView(messages)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        loadMessages()
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }

        val composer = column()
        composer.setPadding(0, dp(8), 0, 0)
        input = EditText(this).apply {
            hint = "اكتب رسالتك..."
            textSize = 16f
            setTextColor(foregroundColor())
            setHintTextColor(mutedColor())
            setBackgroundColor(surfaceColor())
            minLines = 2
            maxLines = 5
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        composer.addView(input, LinearLayout.LayoutParams(-1, -2))
        val actions = row()
        actions.addView(textButton("ملف نصي") { chooseTextFile() })
        actions.addView(textButton("النماذج") { showModelManager() })
        sendButton = textButton("إرسال") { sendMessage() }
        sendButton.isEnabled = !generating
        actions.addView(sendButton)
        composer.addView(actions)
        root.addView(composer)
    }

    private fun showDrawer() {
        chatVisible = false
        val panel = column()
        panel.setPadding(dp(22), dp(26), dp(22), dp(20))
        panel.setBackgroundColor(surfaceColor())
        panel.addView(label("Abdullah for AI", 23f, true))
        panel.addView(textButton("محادثة جديدة") { newChat() })
        panel.addView(textButton("المحادثات") { showChats() })
        panel.addView(textButton("ملخص المحادثة") { editChatField("summary", "ملخص المحادثة", "اكتب ملخصًا للسياق المهم الذي تريد من النموذج تذكره.") })
        panel.addView(textButton("تعليمات هذه المحادثة") { editChatField("instructions", "تعليمات المحادثة", "اكتب تعليمات خاصة بهذه المحادثة.") })
        panel.addView(textButton("مدير النماذج") { showModelManager() })
        panel.addView(textButton("المكونات الإضافية") { showPlugins() })
        panel.addView(textButton("الإعدادات والمظهر") { showSettings() })
        panel.addView(textButton("العودة للمحادثة") { showChat() })
        setContentView(panel)
    }

    private fun showChats() {
        chatVisible = false
        val page = column()
        page.setPadding(dp(18), dp(18), dp(18), dp(18))
        page.setBackgroundColor(backgroundColor())
        page.addView(label("المحادثات المحفوظة", 22f, true))
        val chats = chatStore.chats()
        if (chats.isEmpty()) page.addView(label("لا توجد محادثات محفوظة بعد.", 14f, false))
        chats.forEach { chat ->
            val id = chat.id
            val title = chat.title
            val item = row()
            item.addView(textButton(title) {
                currentChatId = id
                prefs.edit().putString("current_chat", id).apply()
                showChat()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            item.addView(textButton(if (chat.pinned) "مثبّت" else "تثبيت") {
                chatStore.setPinned(id, !chat.pinned)
                showChats()
            })
            item.addView(textButton("تسمية") {
                val editor = EditText(this).apply { setText(title) }
                android.app.AlertDialog.Builder(this).setTitle("إعادة تسمية المحادثة").setView(editor)
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("حفظ") { _, _ ->
                        val newTitle = editor.text.toString().trim()
                        if (newTitle.isNotEmpty()) chatStore.rename(id, newTitle)
                        showChats()
                    }.show()
            })
            item.addView(textButton("حذف") {
                android.app.AlertDialog.Builder(this)
                    .setMessage("حذف هذه المحادثة نهائيًا؟")
                    .setNegativeButton("إلغاء", null)
                    .setPositiveButton("حذف") { _, _ ->
                        chatStore.delete(id)
                        if (currentChatId == id) newChat() else showChats()
                    }.show()
            })
            page.addView(item)
        }
        page.addView(textButton("العودة") { showChat() })
        setContentView(page)
    }

    private fun showModelManager() {
        chatVisible = false
        val page = column()
        page.setPadding(dp(18), dp(18), dp(18), dp(18))
        page.setBackgroundColor(backgroundColor())
        page.addView(label("مدير النماذج", 22f, true))
        page.addView(label("استورد ملف GGUF إلى مساحة التطبيق الخاصة، ثم حمّله للتشغيل المحلي. يُفضّل البدء بنموذج صغير مثل Qwen2.5 0.5B Instruct بصيغة Q4.", 13f, false))
        page.addView(label(if (modelReady) "الحالة: نموذج محمّل" else "الحالة: لا يوجد نموذج محمّل", 14f, true))
        if (modelReady) {
            page.addView(textButton("إيقاف النموذج وتحرير الذاكرة") {
                worker.execute {
                    if (NativeLlm.available) NativeLlm.release()
                    runOnUiThread {
                        modelReady = false
                        showModelManager()
                        showNotice("تم إيقاف النموذج وتحرير ذاكرة التشغيل. يمكنك تحميله مرة أخرى.")
                    }
                }
            })
        }
        page.addView(textButton("استيراد نموذج GGUF") { chooseModelFile() })
        val dir = modelsDirectory()
        val models = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".gguf", true) } ?: emptyList()
        if (models.isEmpty()) page.addView(label("لم تستورد أي نموذج بعد.", 13f, false))
        models.forEach { file ->
            val modelRow = row()
            modelRow.addView(textButton(file.name + " — تحميل") { loadModelFile(file) }, LinearLayout.LayoutParams(0, -2, 1f))
            modelRow.addView(textButton("إعدادات") { showModelSettings(file) })
            modelRow.addView(textButton("حذف") { confirmDeleteModel(file) })
            page.addView(modelRow)
        }
        page.addView(textButton("العودة للمحادثة") { showChat() })
        setContentView(page)
    }

    private fun confirmDeleteModel(file: File) {
        android.app.AlertDialog.Builder(this)
            .setTitle("حذف النموذج")
            .setMessage("سيُحذف الملف من مساحة التطبيق لتوفير التخزين. لا يمكن التراجع عن ذلك.")
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("حذف") { _, _ ->
                val isLoaded = prefs.getString("model_path", null) == file.absolutePath
                worker.execute {
                    if (isLoaded && NativeLlm.available) NativeLlm.release()
                    val deleted = !file.exists() || file.delete()
                    runOnUiThread {
                        if (isLoaded) {
                            modelReady = false
                            prefs.edit().remove("model_path").remove("model_name").apply()
                        }
                        if (deleted && isLoaded) showChat() else showModelManager()
                        showNotice(if (deleted) "تم حذف ملف النموذج." else "تعذر حذف الملف. أغلق أي تطبيق يستخدمه ثم حاول مجددًا.")
                    }
                }
            }
            .show()
    }

    private fun showModelSettings(file: File) {
        val page = column()
        page.setPadding(dp(20), dp(20), dp(20), dp(20))
        page.setBackgroundColor(backgroundColor())
        val contextKey = "model_context_${file.name}"
        val tokenKey = "model_tokens_${file.name}"
        val contextOptions = arrayOf("512", "768", "1024", "1536")
        val tokenOptions = arrayOf("64", "128", "192", "256")
        val contextValue = prefs.getInt(contextKey, 1024)
        val tokenValue = prefs.getInt(tokenKey, 192)
        page.addView(label("إعدادات النموذج", 22f, true))
        page.addView(label(file.name, 13f, false))
        page.addView(label("حجم السياق: $contextValue", 15f, true))
        page.addView(textButton("تغيير حجم السياق") {
            android.app.AlertDialog.Builder(this)
                .setTitle("حجم السياق")
                .setItems(contextOptions) { _, which ->
                    prefs.edit().putInt(contextKey, contextOptions[which].toInt()).apply()
                    showModelSettings(file)
                }.show()
        })
        page.addView(label("أقصى طول للرد: $tokenValue token", 15f, true))
        page.addView(textButton("تغيير طول الرد") {
            android.app.AlertDialog.Builder(this)
                .setTitle("أقصى طول للرد")
                .setItems(tokenOptions) { _, which ->
                    prefs.edit().putInt(tokenKey, tokenOptions[which].toInt()).apply()
                    showModelSettings(file)
                }.show()
        })
        page.addView(label("تغيير حجم السياق يحتاج إلى إعادة تحميل النموذج. طول الرد يُطبّق على الرسالة التالية.", 12f, false))
        page.addView(textButton("العودة إلى مدير النماذج") { showModelManager() })
        setContentView(page)
    }

    private fun showPlugins() {
        chatVisible = false
        val page = column()
        page.setPadding(dp(18), dp(18), dp(18), dp(18))
        page.setBackgroundColor(backgroundColor())
        page.addView(label("المكونات الإضافية", 22f, true))
        page.addView(label("المكونات المدمجة المتاحة في هذا الإصدار", 14f, false))
        page.addView(label("إدارة النماذج المحلية", 16f, true))
        page.addView(label("استيراد نماذج GGUF وتحميلها وإدارة إعداداتها.", 12f, false))
        page.addView(textButton("فتح مدير النماذج") { showModelManager() })
        page.addView(label("قارئ الملفات النصية", 16f, true))
        page.addView(label("إدراج محتوى ملف نصي في مربع كتابة المحادثة.", 12f, false))
        page.addView(textButton("اختيار ملف نصي") {
            showChat()
            chooseTextFile()
        })
        page.addView(label("إدارة المحادثات", 16f, true))
        page.addView(label("فتح المحادثات المحفوظة وإعادة تسميتها وتثبيتها وحذفها.", 12f, false))
        page.addView(textButton("فتح المحادثات") { showChats() })
        page.addView(label("الإضافات الخارجية القابلة للاستيراد ستُضاف في إصدار لاحق بعد وضع واجهة آمنة ومستقرة لها.", 12f, false))
        page.addView(textButton("العودة للمحادثة") { showChat() })
        setContentView(page)
    }

    private fun showSettings() {
        chatVisible = false
        val page = column()
        page.setPadding(dp(20), dp(20), dp(20), dp(20))
        page.setBackgroundColor(backgroundColor())
        page.addView(label("الإعدادات", 24f, true))
        page.addView(label("المظهر", 16f, true))
        listOf("داكن عصري", "فاتح", "تقني", "احترافي").forEach { name ->
            page.addView(textButton(name + if (themeName == name) "  • مُفعّل" else "") {
                themeName = name
                prefs.edit().putString("theme", name).apply()
                showSettings()
            })
        }
        page.addView(textButton("العودة إلى المحادثة") { showChat() })
        setContentView(page)
    }

    private fun sendMessage() {
        val text = input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty() || generating) return
        if (!modelReady) {
            showNotice("حمّل نموذج GGUF أولًا من مدير النماذج.")
            return
        }

        appendMessage("user", text)
        addBubble("أنت", text)
        input.setText("")
        val prompt = buildPrompt()
        generating = true
        sendButton.isEnabled = false
        val chatIdAtSend = currentChatId
        val waiting = addBubble("المساعد", "جارٍ التفكير...")
        worker.execute {
            val answer = try {
                val activeModelName = prefs.getString("model_name", "") ?: ""
                val maxTokens = prefs.getInt("model_tokens_$activeModelName", 192)
                NativeLlm.generate(prompt, maxTokens)
            } catch (_: Exception) {
                "حدث خطأ أثناء تشغيل النموذج."
            }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                val parent = waiting.parent as? LinearLayout
                parent?.removeView(waiting)
                generating = false
                if (answer.isNotBlank()) {
                    appendMessageForChat(chatIdAtSend, "assistant", answer)
                }
                if (chatVisible && currentChatId == chatIdAtSend) {
                    sendButton.isEnabled = true
                    if (answer.isNotBlank()) addBubble("المساعد", answer)
                } else if (chatVisible) {
                    sendButton.isEnabled = true
                }
            }
        }
    }

    private fun buildPrompt(): String {
        val data = chatStore.messages(currentChatId, 4)
        val parts = StringBuilder()
        val summary = chatStore.summary(currentChatId).trim()
        val instructions = chatStore.instructions(currentChatId).trim()
        parts.append("<|im_start|>system\\nأنت مساعد عربي مفيد وواضح. أجب بدقة وباختصار مناسب، وصرّح عندما لا تعرف الإجابة.\\n")
        if (summary.isNotEmpty()) parts.append("ملخص السياق: ").append(summary.take(700)).append("\\n")
        if (instructions.isNotEmpty()) parts.append("تعليمات المحادثة: ").append(instructions.take(400)).append("\\n")
        parts.append("<|im_end|>\\n")
        for (item in data) {
            val role = if (item.role == "assistant") "assistant" else "user"
            parts.append("<|im_start|>").append(role).append("\\n")
                .append(item.text.take(450)).append("<|im_end|>\\n")
        }
        parts.append("<|im_start|>assistant\n")
        return parts.toString().take(4200)
    }

    private fun editChatField(key: String, title: String, hintText: String) {
        val editor = EditText(this).apply {
            hint = hintText
            minLines = 4
            gravity = Gravity.TOP
            setText(if (key == "summary") chatStore.summary(currentChatId) else chatStore.instructions(currentChatId))
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setView(editor)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("حفظ") { _, _ ->
                if (key == "summary") chatStore.setSummary(currentChatId, editor.text.toString().trim()) else chatStore.setInstructions(currentChatId, editor.text.toString().trim())
            }
            .show()
    }

    private fun appendMessage(role: String, text: String) {
        appendMessageForChat(currentChatId, role, text)
    }

    private fun appendMessageForChat(chatId: String, role: String, text: String) {
        chatStore.append(chatId, role, text)
    }

    private fun loadMessages() {
        chatStore.messages(currentChatId).forEach { item ->
            addBubble(if (item.role == "user") "أنت" else "المساعد", item.text)
        }
    }

    private fun addBubble(who: String, body: String): View {
        val card = column()
        card.setPadding(dp(14), dp(9), dp(14), dp(9))
        card.setBackgroundColor(surfaceColor())
        card.addView(label(who, 13f, true))
        card.addView(label(body, 16f, false))
        val params = LinearLayout.LayoutParams(-1, -2)
        params.bottomMargin = dp(9)
        messages.addView(card, params)
        return card
    }

    private fun newChat() {
        currentChatId = "c_${System.currentTimeMillis()}"
        chatStore.ensureChat(currentChatId)
        prefs.edit().putString("current_chat", currentChatId).apply()
        showChat()
    }

    private fun modelsDirectory(): File = File(filesDir, "models").apply { mkdirs() }

    private fun chooseTextFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/*"
        }
        startActivityForResult(intent, 41)
    }

    private fun chooseModelFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, 42)
    }

    private fun loadModelFile(file: File) {
        if (!file.exists() || !file.name.endsWith(".gguf", true)) {
            showNotice("ملف النموذج غير صالح.")
            return
        }
        showNotice("بدأ تحميل النموذج. قد يستغرق ذلك بعض الوقت حسب حجم الملف والهاتف.")
        worker.execute {
            val result = if (NativeLlm.available) NativeLlm.loadModel(file.absolutePath, prefs.getInt("model_context_${file.name}", 1024))
                else "تعذر تحميل مكتبة التشغيل الأصلية."
            runOnUiThread {
                modelReady = result == "LOADED"
                if (modelReady) {
                    prefs.edit().putString("model_path", file.absolutePath).putString("model_name", file.name).apply()
                    showChat()
                    showNotice("تم تحميل النموذج بنجاح. يمكنك الآن المحادثة دون اتصال بالإنترنت.")
                } else {
                    showNotice(result)
                }
            }
        }
    }

    private fun displayName(uri: Uri): String {
        var name = "model.gguf"
        val cursor: Cursor? = contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && it.moveToFirst()) name = it.getString(index) ?: name
        }
        return name
    }

    @Deprecated("Legacy callback supports Android 8.1")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        if (requestCode == 41) {
            try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                input.setText(text.take(12000))
                input.setSelection(input.text.length)
            } catch (_: Exception) {
                showNotice("تعذر قراءة الملف النصي.")
            }
        } else if (requestCode == 42) {
            val name = displayName(uri)
            if (!name.endsWith(".gguf", true)) {
                showNotice("اختر ملفًا بامتداد .gguf.")
                return
            }
            val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val target = File(modelsDirectory(), "${System.currentTimeMillis()}_$safeName")
            worker.execute {
                try {
                    contentResolver.openInputStream(uri)?.use { source ->
                        FileOutputStream(target).use { output -> source.copyTo(output, 1024 * 1024) }
                    } ?: throw IllegalStateException("تعذر فتح الملف.")
                    val magic = ByteArray(4)
                    val validGguf = FileInputStream(target).use { it.read(magic) == 4 && magic.contentEquals(byteArrayOf(0x47, 0x47, 0x55, 0x46)) }
                    if (!validGguf) throw IllegalArgumentException("الملف ليس بصيغة GGUF صحيحة.")
                    runOnUiThread {
                        showModelManager()
                        showNotice("اكتمل استيراد ملف النموذج. اضغط على اسمه لتحميله.")
                    }
                } catch (_: Exception) {
                    target.delete()
                    runOnUiThread { showNotice("فشل استيراد النموذج. تحقق من مساحة التخزين وسلامة الملف.") }
                }
            }
        }
    }

    private fun showNotice(message: String) {
        android.app.AlertDialog.Builder(this)
            .setTitle("Abdullah for AI")
            .setMessage(message)
            .setPositiveButton("حسنًا", null)
            .show()
    }

    override fun onDestroy() {
        if (modelReady && NativeLlm.available) worker.execute { NativeLlm.release() }
        worker.shutdown()
        super.onDestroy()
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun label(value: String, size: Float, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(foregroundColor())
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(dp(6), dp(8), dp(6), dp(8))
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
    }
    private fun textButton(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        textSize = 12f
        isAllCaps = false
        setOnClickListener { action() }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun backgroundColor() = if (themeName == "فاتح") Color.rgb(247,248,251) else Color.rgb(15,18,25)
    private fun surfaceColor() = when (themeName) {
        "فاتح" -> Color.rgb(255,255,255)
        "تقني" -> Color.rgb(10,30,38)
        "احترافي" -> Color.rgb(30,34,42)
        else -> Color.rgb(29,34,44)
    }
    private fun foregroundColor() = if (themeName == "فاتح") Color.rgb(24,29,38) else Color.rgb(238,242,248)
    private fun mutedColor() = if (themeName == "فاتح") Color.GRAY else Color.LTGRAY
}
