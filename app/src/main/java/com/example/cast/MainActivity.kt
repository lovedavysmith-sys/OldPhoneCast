package com.example.cast

import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private lateinit var ip: EditText
    private lateinit var code: EditText

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val i = Intent(this, CastService::class.java).setData(uri).putExtra("code", code.text.toString().trim())
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
        Handler(Looper.getMainLooper()).postDelayed({ send("play") }, 500)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var poll: Runnable? = null
    @Volatile private var active = false

    override fun onResume() { super.onResume(); active = true; poll?.let { handler.removeCallbacks(it); handler.post(it) } }
    override fun onPause() { active = false; poll?.let { handler.removeCallbacks(it) }; super.onPause() }

    private val blue = Color.parseColor("#3D7BFF")
    private val card = Color.parseColor("#242A36")
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun shape(c: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(14).toFloat() }

    private fun button(row: LinearLayout, t: String, c: Int = card, f: (Button) -> Unit): Button {
        val b = Button(this).apply {
            text = t; textSize = 16f; isAllCaps = false; setTextColor(Color.WHITE)
            background = RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), shape(c), null)
            stateListAnimator = null
            setOnClickListener { f(this) }
        }
        val w = if (row.orientation == LinearLayout.HORIZONTAL) LinearLayout.LayoutParams(0, dp(56), 1f)
                else LinearLayout.LayoutParams(-1, dp(56))
        w.setMargins(dp(4), dp(4), dp(4), dp(4))
        row.addView(b, w)
        return b
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val prefs = getSharedPreferences("cast", MODE_PRIVATE)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(24), dp(16), dp(24)) }
        fun label(t: String) = box.addView(TextView(this).apply {
            text = t; textSize = 14f; setTextColor(Color.parseColor("#9AA4B8")); setPadding(dp(4), dp(20), 0, dp(6)) })
        fun row() = LinearLayout(this).also { box.addView(it) }
        fun input(h: String, key: String) = EditText(this).apply {
            hint = h; setText(prefs.getString(key, "")); setSingleLine()
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            background = shape(card); setPadding(dp(16), dp(14), dp(16), dp(14))
            box.addView(this, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }

        box.addView(TextView(this).apply { text = "旧机影院"; textSize = 28f; setTextColor(Color.WHITE); setPadding(dp(4), 0, 0, 0) })
        label("连接旧手机")
        ip = input("IP 地址", "ip")
        code = input("配对码", "code")
        button(box, "自动查找旧手机") { search(true) }
        button(box, "选择视频并播放", blue) {
            prefs.edit().putString("ip", ip.text.toString()).putString("code", code.text.toString()).apply()
            picker.launch(arrayOf("video/*"))
        }
        label("播放控制")
        val time = TextView(this).apply { text = "00:00 / 00:00"; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
        var dragging = false
        fun fmt(t: Int) = "%02d:%02d".format(t / 60, t % 60)
        val bar = SeekBar(this).apply {
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar, p: Int, user: Boolean) { if (user) time.text = "${fmt(p)} / ${fmt(b.max)}" }
                override fun onStartTrackingTouch(b: SeekBar) { dragging = true }
                override fun onStopTrackingTouch(b: SeekBar) { dragging = false; send("seek&v=${b.progress}") }
            })
        }
        box.addView(bar); box.addView(time)
        poll = object : Runnable {
            override fun run() {
                val url = "http://${ip.text.toString().trim()}:8080/?a=status&c=${code.text.toString().trim()}"
                thread {
                    try {
                        val c = URL(url).openConnection() as HttpURLConnection
                        c.connectTimeout = 800; c.readTimeout = 800
                        val (pos, dur) = c.inputStream.bufferedReader().readText().split(",").map { it.toInt() }
                        runOnUiThread { if (!dragging) { bar.max = dur; bar.progress = pos; time.text = "${fmt(pos)} / ${fmt(dur)}" } }
                    } catch (e: Exception) { }
                    handler.postDelayed(this, 1000)
                    if (!active) handler.removeCallbacks(this)
                }
            }
        }
        checkUpdate()
        val r = row()
        button(r, "« 10秒") { send("back") }
        button(r, "播放/暂停", blue) { send("toggle") }
        button(r, "10秒 »") { send("forward") }
        val v = row()
        button(v, "音量 −") { send("down") }
        button(v, "音量 +") { send("up") }
        label("倍速")
        val sp = row()
        val speeds = listOf("0.75", "1", "1.25", "1.5", "2")
        val items = mutableListOf<Button>()
        fun mark(sel: Button) = items.forEach {
            it.background = RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), shape(if (it == sel) blue else card), null) }
        speeds.forEach { x -> items.add(button(sp, "${x}x") { b -> send("speed&v=$x") { mark(b) } }.apply { textSize = 13f; setPadding(0, 0, 0, 0) }) }
        mark(items[1])
        label("把这台设备当屏幕用")
        button(box, "本机作为播放端") { startActivity(Intent(this, PlayerActivity::class.java)) }

        val outer = FrameLayout(this)
        val width = minOf(resources.displayMetrics.widthPixels, dp(480))
        outer.addView(box, FrameLayout.LayoutParams(width, -2, Gravity.CENTER_HORIZONTAL))
        search(false)
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.parseColor("#12151C")); addView(outer) })
    }

    private fun search(manual: Boolean) {
        thread {
            val found = findPlayers().toList()
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (found.size == 1) {
                    ip.setText(found[0].first)
                    Toast.makeText(this, "已找到 ${found[0].second}", Toast.LENGTH_SHORT).show()
                } else if (found.size > 1) {
                    AlertDialog.Builder(this).setTitle("选择播放设备")
                        .setItems(found.map { "${it.second}（${it.first}）" }.toTypedArray()) { _, n -> ip.setText(found[n].first) }
                        .show()
                } else if (manual) {
                    Toast.makeText(this, "没找到，请确认旧手机已打开播放端", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun send(action: String, onOk: () -> Unit = {}) {
        val url = "http://${ip.text.toString().trim()}:8080/?a=$action&c=${code.text.toString().trim()}"
        thread {
            val ok = try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 3000; c.readTimeout = 3000
                c.responseCode == 200
            } catch (e: Exception) { false }
            if (ok) runOnUiThread { onOk() } else runOnUiThread { Toast.makeText(this, "连接失败，请检查 Wi-Fi、IP 和配对码", Toast.LENGTH_SHORT).show() }
        }
    }
}
