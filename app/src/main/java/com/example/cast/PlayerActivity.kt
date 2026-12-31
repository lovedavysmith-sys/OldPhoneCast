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
    private val code = (100000..999999).random().toString()
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
                runOnUiThread { handle(a, from) }
                return newFixedLengthResponse("ok")
            }
        }
        server.start()
    }
    private fun handle(a: String?, from: String) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        when (a) {
            "play" -> {
                info.visibility = View.GONE
                player.setMediaItem(MediaItem.fromUri("http://$from:8081/?c=$code"))
                player.prepare(); player.play()
            }
            "toggle" -> player.playWhenReady = !player.playWhenReady
            "back" -> player.seekTo(maxOf(0, player.currentPosition - 10000))
            "forward" -> player.seekTo(player.currentPosition + 10000)
            "up" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            "down" -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
        }
    }
    override fun onDestroy() { server.stop(); player.release(); super.onDestroy() }
}
