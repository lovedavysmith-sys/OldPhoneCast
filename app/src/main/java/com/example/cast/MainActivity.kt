package com.example.cast

import android.content.Intent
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
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        fun button(t: String, f: () -> Unit) = box.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        button("本机作为播放端（旧手机）") { startActivity(Intent(this, PlayerActivity::class.java)) }
        box.addView(TextView(this).apply { text = "\n控制端：填写旧手机上显示的信息" })
        ip = EditText(this).apply { hint = "IP 地址" }
        code = EditText(this).apply { hint = "配对码" }
        box.addView(ip); box.addView(code)
        button("选择视频并播放") { picker.launch(arrayOf("video/*")) }
        button("暂停 / 继续") { send("toggle") }
        button("后退 10 秒") { send("back") }
        button("快进 10 秒") { send("forward") }
        button("音量 +") { send("up") }
        button("音量 -") { send("down") }
        setContentView(ScrollView(this).apply { addView(box) })
    }
    private fun send(action: String) {
        val url = "http://${ip.text.toString().trim()}:8080/?a=$action&c=${code.text.toString().trim()}"
        thread {
            val ok = try {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 3000; c.readTimeout = 3000
                c.responseCode == 200
            } catch (e: Exception) { false }
            if (!ok) runOnUiThread { Toast.makeText(this, "连接失败，请检查 Wi-Fi、IP 和配对码", Toast.LENGTH_SHORT).show() }
        }
    }
}
