package com.example.cast

import android.media.AudioManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import fi.iki.elonen.NanoHTTPD
import java.net.Inet4Address
import java.net.NetworkInterface

class PlayerActivity : ComponentActivity() {
    private lateinit var player: ExoPlayer
    private lateinit var info: TextView
    private lateinit var server: NanoHTTPD
    private lateinit var code: String
    @Volatile private var status = "0,0"
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            status = "${player.currentPosition / 1000},${maxOf(0L, player.duration) / 1000}"
            handler.postDelayed(this, 500)
        }
    }
    private var discovery: java.net.DatagramSocket? = null
    private var lock: android.net.wifi.WifiManager.MulticastLock? = null

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = getSharedPreferences("cast", MODE_PRIVATE)
        code = prefs.getString("myCode", null) ?: (100000..999999).random().toString()
        prefs.edit().putString("myCode", code).apply()
        val wifi = applicationContext.getSystemService(WIFI_SERVICE) as android.net.wifi.WifiManager
        lock = wifi.createMulticastLock("cast").apply { acquire() }
        discovery = answerDiscovery(android.os.Build.MODEL)
        player = ExoPlayer.Builder(this).build()
        val view = PlayerView(this)
        view.player = player
        val ip = NetworkInterface.getNetworkInterfaces().toList()
            .sortedByDescending { it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress ?: "未连接 Wi-Fi"
        info = TextView(this).apply { text = "IP：$ip\n配对码：$code"; textSize = 28f; gravity = Gravity.CENTER }
        setContentView(FrameLayout(this).apply { addView(view); addView(info) })

        server = object : NanoHTTPD(8080) {
            override fun serve(q: IHTTPSession): Response {
                if (q.parameters["c"]?.firstOrNull() != code)
                    return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "no")
                val a = q.parameters["a"]?.firstOrNull()
                val from = q.remoteIpAddress
                val speed = q.parameters["v"]?.firstOrNull()?.toFloatOrNull()
                if (a == "status") return newFixedLengthResponse(status)
                runOnUiThread { handle(a, from, speed) }
                return newFixedLengthResponse("ok")
            }
        }
        server.start()
        handler.post(tick)
    }

    private fun handle(a: String?, from: String, speed: Float?) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        when (a) {
            "play" -> {
                info.visibility = View.GONE
                player.setMediaItem(MediaItem.fromUri("http://$from:8081/?c=$code"))
                player.prepare(); player.play()
            }
            "speed" -> if (speed != null && speed in 0.5f..3f) player.setPlaybackSpeed(speed)
            "seek" -> if (speed != null) player.seekTo((speed * 1000).toLong())
            "toggle" -> player.playWhenReady = !player.playWhenReady
            "back" -> player.seekTo(maxOf(0, player.currentPosition - 10000))
            "forward" -> player.seekTo(player.currentPosition + 10000)
            "up" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            "down" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
        }
    }

    override fun onDestroy() { handler.removeCallbacks(tick); server.stop(); discovery?.close(); lock?.release(); player.release(); super.onDestroy() }
}
