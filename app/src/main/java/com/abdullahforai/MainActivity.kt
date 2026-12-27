package com.abdullahforai

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("abdullah_ai", MODE_PRIVATE) }
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var messages: LinearLayout
    private lateinit var input: EditText
    private var currentChatId = "default"
    private var themeName = "داكن عصري"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        themeName = prefs.getString("theme", "داكن عصري") ?: "داكن عصري"
        showChat()
    }

    private fun showChat() {
        root = column()
        root.setPadding(dp(16), dp(12), dp(16), dp(12))
        root.setBackgroundColor(backgroundColor())
        setContentView(root)

        val header = row()
        val menu = textButton("القائمة") { showDrawer() }
        val title = label("Abdullah for AI", 20f, true)
        val newChat = textButton("محادثة جديدة") { newChat() }
        header.addView(menu)
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(newChat)
        root.addView(header)

        val scroll = ScrollView(this)
        messages = column()
        messages.setPadding(0, dp(18), 0, dp(18))
        scroll.addView(messages)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        loadMessages()

        val composer = column()
        composer.setPadding(0, dp(10), 0, 0)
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
        actions.addView(textButton("إرفاق ملف نصي") { chooseTextFile() })
        actions.addView(textButton("إرسال") { sendMessage() })
        composer.addView(actions)
        root.addView(composer)
    }

    private fun showDrawer() {
        val panel = column()
        panel.setPadding(dp(22), dp(26), dp(22), dp(20))
        panel.setBackgroundColor(surfaceColor())
        panel.addView(label("Abdullah for AI", 23f, true))
        panel.addView(label("مساحة العمل", 13f, false))
        panel.addView(textButton("محادثة جديدة") { newChat() })
        panel.addView(textButton("المحادثات") { showChat() })
        panel.addView(textButton("إدارة النماذج") { showNotice("مدير النماذج قيد التجهيز؛ لن يظهر خيار غير مكتمل.") })
        panel.addView(textButton("الملفات والنتائج") { showNotice("سيظهر هذا القسم عند اكتمال مدير الملفات.") })
        panel.addView(textButton("المكونات الإضافية") { showNotice("نظام المكونات الإضافية ضمن مرحلة التطوير.") })
        panel.addView(textButton("الإعدادات") { showSettings() })
        panel.addView(textButton("إغلاق القائمة") { showChat() })
        setContentView(panel)
    }

    private fun showSettings() {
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
        if (text.isEmpty()) return
        appendMessage("user", text)
        input.setText("")
        addBubble("أنت", text)
        addBubble("النظام", "تم حفظ رسالتك. محرك النموذج المحلي لم يُدمج بعد، لذلك لن أختلق إجابة على أنها من الذكاء الاصطناعي.")
    }

    private fun appendMessage(role: String, text: String) {
        val data = messagesForCurrentChat()
        data.put(JSONObject().put("role", role).put("text", text))
        prefs.edit().putString("chat_$currentChatId", data.toString()).apply()
    }

    private fun loadMessages() {
        val data = messagesForCurrentChat()
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            addBubble(if (item.optString("role") == "user") "أنت" else "المساعد", item.optString("text"))
        }
    }

    private fun messagesForCurrentChat(): JSONArray =
        try { JSONArray(prefs.getString("chat_$currentChatId", "[]")) } catch (_: Exception) { JSONArray() }

    private fun addBubble(who: String, body: String) {
        val card = column()
        card.setPadding(dp(14), dp(10), dp(14), dp(10))
        card.setBackgroundColor(surfaceColor())
        val heading = label(who, 13f, true)
        val contentText = label(body, 16f, false)
        card.addView(heading)
        card.addView(contentText)
        val params = LinearLayout.LayoutParams(-1, -2)
        params.bottomMargin = dp(10)
        messages.addView(card, params)
    }

    private fun newChat() {
        currentChatId = "chat_" + System.currentTimeMillis()
        showChat()
    }

    private fun chooseTextFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/*"
        }
        startActivityForResult(intent, 41)
    }

    @Deprecated("Legacy callback retained for Android 8 compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 41 && resultCode == Activity.RESULT_OK) {
            val uri: Uri = data?.data ?: return
            try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                input.setText(text.take(12000))
                input.setSelection(input.text.length)
            } catch (_: Exception) {
                showNotice("تعذر قراءة الملف النصي.")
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

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun label(value: String, size: Float, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(foregroundColor())
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(dp(6), dp(9), dp(6), dp(9))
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