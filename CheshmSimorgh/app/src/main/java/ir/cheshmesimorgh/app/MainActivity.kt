package ir.cheshmesimorgh.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.text.InputType
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var ipInput: EditText
    private lateinit var preview: WebView
    private var boundNetwork: Network? = null

    private val navy = Color.rgb(10, 23, 42)
    private val panel = Color.rgb(20, 39, 65)
    private val cyan = Color.rgb(0, 164, 190)
    private val background = Color.rgb(242, 246, 250)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(background)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val header = TextView(this).apply {
            text = "چشم سیمرغ\nکنترل دوربین CL-22"
            textSize = 23f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(22), dp(16), dp(22))
            setBackgroundColor(navy)
        }
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(22))
        }
        val intro = TextView(this).apply {
            text = "۱) ابتدا از تنظیمات گوشی به Wi‑Fi دوربین وصل شو.\n۲) سپس دکمه اتصال را بزن."
            textSize = 15f
            setTextColor(navy)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(12))
        }
        content.addView(intro)

        ipInput = EditText(this).apply {
            setSingleLine(true)
            setText("192.168.1.254")
            hint = "IP دوربین"
            textSize = 16f
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.WHITE)
        }
        content.addView(ipInput, LinearLayout.LayoutParams(-1, dp(52)))

        content.addView(makeButton("اتصال به دوربین", cyan) { connectCamera() })
        content.addView(makeButton("تنظیم ساعت و تاریخ دوربین", panel) { syncTime() })
        content.addView(makeButton("نمایش تصویر زنده", panel) { showLive() })
        content.addView(makeButton("توقف تصویر زنده", panel) {
            preview.loadUrl("about:blank")
            setStatus("پخش تصویر متوقف شد.")
        })

        status = TextView(this).apply {
            text = "وضعیت: آماده اتصال"
            textSize = 14f
            setTextColor(navy)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(14), dp(10), dp(14))
            setBackgroundColor(Color.WHITE)
        }
        val statusParams = LinearLayout.LayoutParams(-1, -2)
        statusParams.setMargins(0, dp(10), 0, dp(10))
        content.addView(status, statusParams)

        preview = WebView(this).apply {
            settings.javaScriptEnabled = false
            settings.domStorageEnabled = false
            settings.loadsImagesAutomatically = true
            webViewClient = WebViewClient()
            setBackgroundColor(Color.BLACK)
        }
        content.addView(preview, LinearLayout.LayoutParams(-1, dp(230)))

        val note = TextView(this).apply {
            text = "یادآوری: نشانی‌ها و دستورهای پایه از فایل Carkuda 1.1.2 استخراج شده‌اند؛ عملکرد نهایی باید با دوربین CL-22 و میان‌افزار آن آزمایش شود. نمایش MJPEG در WebView ممکن است بسته به میان‌افزار دوربین متفاوت باشد."
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(dp(4), dp(14), dp(4), dp(4))
        }
        content.addView(note)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun makeButton(label: String, color: Int, action: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 15f
        setTextColor(Color.WHITE)
        setBackgroundColor(color)
        isAllCaps = false
        setOnClickListener { action() }
        val p = LinearLayout.LayoutParams(-1, dp(52))
        p.setMargins(0, dp(6), 0, dp(6))
        layoutParams = p
    }

    private fun cameraBase(): String {
        val ip = ipInput.text.toString().trim()
        require(ip.matches(Regex("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))) { "آدرس IP معتبر نیست." }
        return "http://$ip"
    }

    /** Bind requests to the Wi-Fi network carrying the camera connection, even if it has no internet. */
    private fun bindToCameraWifi(): Boolean {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork
        val candidates = (listOfNotNull(active) + cm.allNetworks.toList()).distinct()
        val wifi = candidates.firstOrNull { network ->
            cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } ?: return false
        val ok = cm.bindProcessToNetwork(wifi)
        if (ok) boundNetwork = wifi
        return ok
    }

    private fun request(path: String): String {
        val conn = (URL(cameraBase() + path).openConnection() as HttpURLConnection)
        conn.requestMethod = "GET"
        conn.connectTimeout = 5000
        conn.readTimeout = 5000
        conn.setRequestProperty("Connection", "close")
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            "پاسخ دوربین: HTTP $code\n${body.take(350)}".trim()
        } finally {
            conn.disconnect()
        }
    }

    private fun connectCamera() {
        setStatus("در حال بررسی ارتباط با دوربین…")
        worker.execute {
            val result = try {
                if (!bindToCameraWifi()) "شبکه Wi‑Fi پیدا نشد. ابتدا به Wi‑Fi دوربین وصل شو."
                else request("/getdeviceattr.cgi")
            } catch (e: Exception) {
                "اتصال ناموفق: ${e.message ?: "خطای ناشناخته"}"
            }
            runOnUiThread { setStatus(result) }
        }
    }

    private fun syncTime() {
        setStatus("در حال ارسال تاریخ و ساعت گوشی به دوربین…")
        worker.execute {
            val result = try {
                if (!bindToCameraWifi()) {
                    "ابتدا به Wi‑Fi دوربین وصل شو."
                } else {
                    val stamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(Date())
                    // Carkuda constructs this exact CGI query format.
                    request("/setsystime.cgi?&-time=$stamp")
                }
            } catch (e: Exception) {
                "تنظیم ساعت ناموفق: ${e.message ?: "خطای ناشناخته"}"
            }
            runOnUiThread { setStatus("نتیجه تنظیم ساعت:\n$result") }
        }
    }

    private fun showLive() {
        val url = try { "${cameraBase()}:8080/?action=stream" } catch (e: Exception) {
            setStatus(e.message ?: "IP دوربین نامعتبر است.")
            return
        }
        worker.execute {
            val bound = try { bindToCameraWifi() } catch (_: Exception) { false }
            runOnUiThread {
                if (!bound) setStatus("ابتدا به Wi‑Fi دوربین وصل شو.")
                else {
                    preview.loadUrl(url)
                    setStatus("درخواست تصویر زنده ارسال شد. اگر تصویر نمایش داده نشد، احتمالاً استریم MJPEG در WebView این گوشی پشتیبانی نمی‌شود یا مسیر میان‌افزار متفاوت است.")
                }
            }
        }
    }

    private fun setStatus(message: String) {
        if (::status.isInitialized) status.text = message
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        try { (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).bindProcessToNetwork(null) } catch (_: Exception) {}
        worker.shutdownNow()
        if (::preview.isInitialized) preview.destroy()
        super.onDestroy()
    }
}
