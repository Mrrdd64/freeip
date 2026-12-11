package ir.freeip

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var root: LinearLayout
    private lateinit var ipText: TextView
    private lateinit var results: LinearLayout
    private lateinit var status: TextView
    private lateinit var level: RadioGroup
    private var currentIp = "—"
    private val prefs by lazy { getSharedPreferences("freeip", Context.MODE_PRIVATE) }

    data class Check(val name: String, val url: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        showHistory()
        checkIpOnly()
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 20)
            setBackgroundColor(Color.rgb(12, 18, 32))
        }
        val scroller = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroller.addView(content)
        setContentView(scroller)

        content.addView(text("FREEIP", 28, Color.WHITE, true))
        content.addView(text("آزمایش IP عمومی و دسترسی سرویس‌ها", 14, 0xFFB7C4D8.toInt()))
        ipText = text("IP عمومی: در حال بررسی…", 20, Color.WHITE, true)
        ipText.setPadding(0, 28, 0, 12); content.addView(ipText)
        status = text("برای گرفتن IP تازه، ابتدا شبکه را طبق راهنما تغییر دهید.", 14, 0xFFFFD166.toInt())
        content.addView(status)

        content.addView(text("سطح آزمایش", 17, Color.WHITE, true).apply { setPadding(0,24,0,8) })
        level = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val basic = RadioButton(this).apply { id = View.generateViewId(); text = "پایه: Google، Cloudflare، GitHub"; setTextColor(Color.WHITE); isChecked = true }
        val full = RadioButton(this).apply { id = View.generateViewId(); text = "کامل: پایه + Telegram، WhatsApp، Instagram"; setTextColor(Color.WHITE) }
        level.addView(basic); level.addView(full); content.addView(level)

        val test = button("آزمایش همین IP")
        test.setOnClickListener { runChecks() }; content.addView(test)
        val refresh = button("IP جدید / بررسی دوباره")
        refresh.setOnClickListener { checkIpOnly() }; content.addView(refresh)
        val guide = button("راهنمای تغییر 3G / LTE")
        guide.setOnClickListener { showNetworkGuide() }; content.addView(guide)

        content.addView(text("نتیجه سرویس‌ها", 18, Color.WHITE, true).apply { setPadding(0,24,0,8) })
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(results)
        content.addView(text("تاریخچه IP", 18, Color.WHITE, true).apply { setPadding(0,24,0,8) })
        content.addView(text("نتایج در همین گوشی ذخیره می‌شوند.", 12, 0xFFB7C4D8.toInt()))
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size.toFloat(); setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 6, 0, 6)
        }

    private fun button(label: String) = Button(this).apply {
        text = label; isAllCaps = false
        setTextColor(Color.WHITE); setBackgroundColor(0xFF2457A6.toInt())
        val p = LinearLayout.LayoutParams(-1, -2); p.setMargins(0, 8, 0, 4); layoutParams = p
    }

    private fun checkIpOnly() {
        status.text = "در حال دریافت IP عمومی…"
        worker.execute {
            val ip = requestText("https://api.ipify.org", 7000)?.trim()
                ?: requestText("https://www.cloudflare.com/cdn-cgi/trace", 7000)
                    ?.lineSequence()?.firstOrNull { it.startsWith("ip=") }?.substringAfter("=")
            runOnUiThread {
                currentIp = ip ?: "نامشخص"
                ipText.text = "IP عمومی: $currentIp"
                status.text = if (ip == null) "دریافت IP ناموفق بود؛ اتصال اینترنت را بررسی کنید."
                    else "IP دریافت شد. تست سرویس‌ها را جداگانه اجرا کنید."
            }
        }
    }

    private fun runChecks() {
        if (currentIp == "—" || currentIp == "نامشخص") { checkIpOnly(); return }
        val full = level.checkedRadioButtonId == level.getChildAt(1).id
        val checks = mutableListOf(
            Check("Google", "https://www.google.com/generate_204"),
            Check("Cloudflare", "https://www.cloudflare.com/cdn-cgi/trace"),
            Check("GitHub", "https://github.com/")
        )
        if (full) checks.addAll(listOf(
            Check("Telegram", "https://api.telegram.org/"),
            Check("WhatsApp", "https://web.whatsapp.com/"),
            Check("Instagram", "https://www.instagram.com/")
        ))
        results.removeAllViews()
        status.text = "آزمایش شروع شد؛ پس از پایان متوقف می‌شود."
        worker.execute {
            val outcomes = mutableListOf<Pair<String, String>>()
            checks.forEach { c ->
                val result = probe(c.url)
                outcomes.add(c.name to result)
                runOnUiThread { addResult(c.name, result) }
            }
            saveHistory(currentIp, outcomes)
            runOnUiThread { status.text = "آزمایش تمام شد. برای تکرار، خودت دستور بده." }
        }
    }

    private fun probe(address: String): String {
        return try {
            val conn = (URL(address).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 6500; readTimeout = 6500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "FreeIP/1.0 Android")
            }
            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..499) "قابل دسترس (HTTP $code)" else "پاسخ سرور: HTTP $code"
        } catch (e: Exception) {
            "ناموفق: ${e.javaClass.simpleName}"
        }
    }

    private fun requestText(address: String, timeout: Int): String? = try {
        val c = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeout; readTimeout = timeout
            setRequestProperty("User-Agent", "FreeIP/1.0")
        }
        val value = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect(); value
    } catch (_: Exception) { null }

    private fun addResult(name: String, result: String) {
        results.addView(text("$name  •  $result", 14,
            if (result.startsWith("قابل دسترس")) 0xFF7AE0A1.toInt() else 0xFFFF8A8A.toInt()))
    }

    private fun saveHistory(ip: String, data: List<Pair<String, String>>) {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val item = JSONObject().put("ip", ip).put("time", System.currentTimeMillis())
        val tests = JSONObject()
        data.forEach { tests.put(it.first, it.second) }
        item.put("tests", tests); arr.put(item)
        while (arr.length() > 40) arr.remove(0)
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun showHistory() {
        val arr = JSONArray(prefs.getString("history", "[]"))
        if (arr.length() == 0) return
        // History is displayed below the test results after the first screen build.
        for (i in arr.length() - 1 downTo 0) {
            val item = arr.optJSONObject(i) ?: continue
            results.addView(text("سابقه: ${item.optString("ip")}", 12, 0xFFB7C4D8.toInt()))
        }
    }

    private fun showNetworkGuide() {
        android.app.AlertDialog.Builder(this)
            .setTitle("تغییر دستی نسل شبکه")
            .setMessage("در تنظیمات گوشی به اتصالات ← شبکه‌های تلفن همراه ← حالت شبکه برو. اگر گزینه‌اش موجود است، موقتاً 3G را انتخاب کن، چند ثانیه صبر کن و سپس LTE/4G را برگردان. بعد به FreeIP برگرد و «IP جدید / بررسی دوباره» را بزن.\n\nنسخه فعلی هنوز تغییر خودکار 3G/LTE را انجام نمی‌دهد؛ اندروید معمولاً این اختیار را به اپ عادی نمی‌دهد.")
            .setPositiveButton("متوجه شدم", null).show()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
