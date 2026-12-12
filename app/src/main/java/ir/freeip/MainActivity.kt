package ir.freeip

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var ipText: TextView
    private lateinit var results: LinearLayout
    private lateinit var status: TextView
    private lateinit var level: RadioGroup
    private lateinit var autoButton: Button
    private lateinit var stopButton: Button
    private lateinit var continueButton: Button
    @Volatile private var autoRunning = false
    @Volatile private var forceNext = false
    @Volatile private var activeTask: Future<*>? = null
    private var currentIp = "—"
    private val prefs by lazy { getSharedPreferences("freeip", Context.MODE_PRIVATE) }

    data class Check(val name: String, val url: String, val whatsapp: Boolean = false)
    data class Outcome(val name: String, val message: String, val ok: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        showHistory()
        refreshIp()
    }

    private fun buildUi() {
        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF0C1220.toInt()) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 28)
        }
        scroll.addView(content)
        setContentView(scroll)

        content.addView(text("FREEIP", 29, Color.WHITE, true))
        content.addView(text("آزمایش IP و دسترسی سرویس‌ها", 14, 0xFFB7C4D8.toInt()))
        ipText = text("IP عمومی: در حال بررسی…", 20, Color.WHITE, true)
        ipText.setPadding(0, 24, 0, 10)
        content.addView(ipText)
        status = text("در حال آماده‌سازی…", 14, 0xFFFFD166.toInt())
        content.addView(status)

        content.addView(text("سطح آزمایش", 17, Color.WHITE, true).apply { setPadding(0,20,0,6) })
        level = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        level.addView(RadioButton(this).apply {
            id = View.generateViewId(); text = "پایه: Google، Cloudflare، GitHub"
            setTextColor(Color.WHITE); isChecked = true
        })
        level.addView(RadioButton(this).apply {
            id = View.generateViewId(); text = "کامل: پایه + Telegram، WhatsApp، Instagram"
            setTextColor(Color.WHITE)
        })
        content.addView(level)

        content.addView(button("آزمایش همین IP").apply { setOnClickListener { runSingleCheck() } })
        autoButton = button("شروع جست‌وجوی خودکار").apply { setOnClickListener { startAutoSearch() } }
        content.addView(autoButton)
        stopButton = button("توقف جست‌وجو", 0xFF9B3038.toInt()).apply {
            isEnabled = false; setOnClickListener { stopAutoSearch("جست‌وجو به درخواست شما متوقف شد.") }
        }
        content.addView(stopButton)
        content.addView(button("بازکردن تنظیمات اینترنت", 0xFF34445F.toInt()).apply {
            setOnClickListener { openInternetSettings() }
        })
        continueButton = button("ادامه جست‌وجو پس از تغییر اینترنت", 0xFF34445F.toInt()).apply {
            isEnabled = false
            setOnClickListener { forceNext = true; isEnabled = false; status.text = "درخواست ادامه ثبت شد؛ آزمایش بعدی شروع می‌شود." }
        }
        content.addView(continueButton)
        content.addView(button("IP فعلی / بررسی دوباره", 0xFF34445F.toInt()).apply { setOnClickListener { refreshIp() } })

        content.addView(text("نتیجه سرویس‌ها", 18, Color.WHITE, true).apply { setPadding(0,24,0,8) })
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(results)
        content.addView(text("تاریخچه IP", 18, Color.WHITE, true).apply { setPadding(0,24,0,8) })
        content.addView(text("حداکثر ۴۰ نوبت آزمایش در همین گوشی ذخیره می‌شود.", 12, 0xFFB7C4D8.toInt()))
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size.toFloat(); setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 6, 0, 6)
        }

    private fun button(label: String, color: Int = 0xFF2457A6.toInt()) = Button(this).apply {
        text = label; isAllCaps = false; setTextColor(Color.WHITE)
        setBackgroundColor(color)
        minHeight = (48 * resources.displayMetrics.density).toInt()
        val p = LinearLayout.LayoutParams(-1, -2)
        p.setMargins(0, 7, 0, 3); layoutParams = p
    }

    private fun refreshIp() {
        status.text = "در حال دریافت IP عمومی…"
        worker.execute {
            val ip = getPublicIp()
            runOnUiThread {
                currentIp = ip ?: "نامشخص"
                ipText.text = "IP عمومی: $currentIp"
                status.text = if (ip == null) "دریافت IP ناموفق بود؛ اتصال اینترنت را بررسی کن."
                    else "IP دریافت شد. برای شروع، آزمایش یا جست‌وجوی خودکار را بزن."
            }
        }
    }

    private fun selectedChecks(forceFull: Boolean = false): List<Check> {
        val full = forceFull || level.checkedRadioButtonId == level.getChildAt(1).id
        val list = mutableListOf(
            Check("Google", "https://www.google.com/generate_204"),
            Check("Cloudflare", "https://www.cloudflare.com/cdn-cgi/trace"),
            Check("GitHub", "https://github.com/")
        )
        if (full) list.addAll(listOf(
            Check("Telegram", "https://api.telegram.org/"),
            Check("WhatsApp Web", "https://web.whatsapp.com/", true),
            Check("Instagram", "https://www.instagram.com/")
        ))
        return list
    }

    private fun runSingleCheck() {
        if (autoRunning) return
        results.removeAllViews()
        status.text = "آزمایش شروع شد…"
        activeTask = worker.submit {
            val ip = getPublicIp()
            val outcomes = selectedChecks().map { c -> checkOne(c) }
            saveHistory(ip ?: "نامشخص", outcomes)
            runOnUiThread {
                currentIp = ip ?: "نامشخص"
                ipText.text = "IP عمومی: $currentIp"
                status.text = if (outcomes.any { it.name == "WhatsApp Web" && it.ok })
                    "آزمون دسترسی endpoint واتساپ موفق بود؛ این نتیجه ورود یا ارسال پیام را تضمین نمی‌کند."
                else "آزمایش تمام شد."
            }
        }
    }

    private fun startAutoSearch() {
        if (autoRunning) return
        autoRunning = true
        forceNext = false
        setAutoUi(true)
        results.removeAllViews()
        activeTask = worker.submit {
            var previousIp = getPublicIp()
            var round = 0
            while (autoRunning && !Thread.currentThread().isInterrupted) {
                round++
                val ip = getPublicIp()
                if (ip != null) previousIp = ip
                runOnUiThread {
                    currentIp = ip ?: "نامشخص"
                    ipText.text = "IP عمومی: $currentIp"
                    status.text = "دور $round: در حال آزمایش سرویس‌ها…"
                    results.removeAllViews()
                }
                val outcomes = mutableListOf<Outcome>()
                for (c in selectedChecks(forceFull = true)) {
                    if (!autoRunning || Thread.currentThread().isInterrupted) break
                    val result = checkOne(c)
                    outcomes.add(result)
                    runOnUiThread { addResult(result) }
                }
                if (!autoRunning) break
                saveHistory(ip ?: "نامشخص", outcomes)
                val wa = outcomes.firstOrNull { it.name == "WhatsApp Web" }
                if (wa?.ok == true) {
                    runOnUiThread { status.text = "موفق: endpoint واتساپ پاسخ قابل‌قبول داد. جست‌وجو متوقف شد." }
                    autoRunning = false
                    break
                }
                runOnUiThread {
                    status.text = "دور $round ناموفق بود. دیتای موبایل را دستی خاموش و روشن کن؛ برنامه منتظر IP تازه می‌ماند."
                    continueButton.isEnabled = true
                }
                val changed = waitForNewIp(previousIp, 180)
                if (!autoRunning) break
                if (changed != null) {
                    previousIp = changed
                    runOnUiThread {
                        continueButton.isEnabled = false
                        status.text = "IP تغییر کرد؛ آزمایش بعدی به‌صورت خودکار شروع می‌شود."
                    }
                } else {
                    runOnUiThread {
                        status.text = "هنوز IP تازه‌ای شناسایی نشد. پس از تغییر اینترنت «ادامه جست‌وجو» را بزن."
                        continueButton.isEnabled = true
                    }
                    while (autoRunning && !forceNext && !Thread.currentThread().isInterrupted) {
                        try { Thread.sleep(500) } catch (_: InterruptedException) { break }
                    }
                    if (forceNext) {
                        forceNext = false
                        val now = getPublicIp()
                        if (now != null) previousIp = now
                    }
                }
            }
            runOnUiThread {
                if (!autoRunning) status.text = "جست‌وجو متوقف شد."
                setAutoUi(false)
            }
        }
    }

    private fun waitForNewIp(oldIp: String?, seconds: Int): String? {
        var sawDisconnect = false
        repeat(seconds) {
            if (!autoRunning || Thread.currentThread().isInterrupted) return null
            try { Thread.sleep(1000) } catch (_: InterruptedException) { return null }
            val now = getPublicIp()
            if (now != null && oldIp != null && now != oldIp) return now
            if (now == null) sawDisconnect = true
            if (sawDisconnect && now != null) return now
            if (forceNext) return now
        }
        return null
    }

    private fun checkOne(c: Check): Outcome {
        val code = httpCode(c.url)
        val ok = if (c.whatsapp) code in 200..399 else code in 200..499
        val message = when {
            code == -1 -> "ناموفق: اتصال برقرار نشد"
            ok -> "پاسخ دریافت شد (HTTP $code)"
            else -> "پاسخ غیرمنتظره (HTTP $code)"
        }
        return Outcome(c.name, message, ok)
    }

    private fun httpCode(address: String): Int = try {
        val conn = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"; connectTimeout = 6500; readTimeout = 6500
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
        }
        val code = conn.responseCode
        conn.disconnect()
        code
    } catch (_: Exception) { -1 }

    private fun getPublicIp(): String? {
        requestText("https://api.ipify.org", 6500)?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
        return requestText("https://www.cloudflare.com/cdn-cgi/trace", 6500)
            ?.lineSequence()?.firstOrNull { it.startsWith("ip=") }?.substringAfter("=")?.trim()
    }

    private fun requestText(address: String, timeout: Int): String? = try {
        val c = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeout; readTimeout = timeout
            setRequestProperty("User-Agent", "FreeIP/1.1")
        }
        val value = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect(); value
    } catch (_: Exception) { null }

    private fun addResult(result: Outcome) {
        results.addView(text(
            "\${if (result.ok) "●" else "○"}  \${result.name}  •  \${result.message}",
            14, if (result.ok) 0xFF7AE0A1.toInt() else 0xFFFF8A8A.toInt()
        ))
    }

    private fun saveHistory(ip: String, data: List<Outcome>) {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val item = JSONObject().put("ip", ip).put("time", System.currentTimeMillis())
        val tests = JSONObject()
        data.forEach { tests.put(it.name, it.message) }
        item.put("tests", tests); arr.put(item)
        while (arr.length() > 40) arr.remove(0)
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun showHistory() {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in arr.length() - 1 downTo 0) {
            val item = arr.optJSONObject(i) ?: continue
            results.addView(text("سابقه: \${item.optString("ip")}", 12, 0xFFB7C4D8.toInt()))
        }
    }

    private fun setAutoUi(running: Boolean) {
        autoButton.isEnabled = !running
        stopButton.isEnabled = running
        continueButton.isEnabled = running
    }

    private fun stopAutoSearch(message: String) {
        autoRunning = false
        forceNext = true
        activeTask?.cancel(true)
        status.text = message
        setAutoUi(false)
    }

    private fun openInternetSettings() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            } else {
                startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            }
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    override fun onDestroy() {
        autoRunning = false
        activeTask?.cancel(true)
        worker.shutdownNow()
        super.onDestroy()
    }
}
