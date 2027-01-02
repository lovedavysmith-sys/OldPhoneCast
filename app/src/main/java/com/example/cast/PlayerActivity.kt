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
            status = "${player.currentPosition / 1000},${maxOf(0L, player.duration) / 1000},${player.currentMediaItem?.mediaId ?: ""}"
            remember()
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
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                val pos = marks.getLong(item?.mediaId ?: return, 0)
                if (pos > 0 && reason != androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) player.seekTo(pos)
                marks.edit().putString("last", item.mediaId).apply()
            }
        })
        // 横屏视频转横屏，竖屏视频转竖屏，不受系统旋转锁定影响
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
                if (size.width == 0 || size.height == 0) return
                requestedOrientation =
                    if (size.width >= size.height) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        })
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
                val key = q.parameters["k"]?.firstOrNull()
                val list = q.parameters["list"]?.firstOrNull()
                runOnUiThread { if (a == "play") play(from, list) else if (a == "goto" && speed != null) {
                    val n = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == key }
                    if (n != null) player.seekTo(n, (speed * 1000).toLong())
                } else handle(a, from, speed) }
                return newFixedLengthResponse("ok")
            }
        }
        server.start()
        handler.post(tick)
    }

    private val marks by lazy { getSharedPreferences("marks", MODE_PRIVATE) }

    private fun play(from: String, list: String?) {
        val items = list?.split(",")?.map {
            val (id, key) = it.split(":")
            MediaItem.Builder().setMediaId(key).setUri("http://$from:8081/?c=$code&id=$id").build()
        } ?: return
        info.visibility = View.GONE
        val last = marks.getString("last", null)
        val start = maxOf(0, items.indexOfFirst { it.mediaId == last })
        player.setMediaItems(items, start, marks.getLong(items[start].mediaId, 0))
        player.prepare(); player.play()
    }

    // 记录看到哪；快看完的从头开始
    private fun remember() {
        val key = player.currentMediaItem?.mediaId ?: return
        val pos = player.currentPosition
        val dur = player.duration
        if (dur <= 0 || pos < 5000) return
        val edit = marks.edit().putString("last", key)
        if (pos > dur - 15000) edit.remove(key) else edit.putLong(key, pos)
        edit.apply()
    }

    private fun handle(a: String?, from: String, speed: Float?) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        when (a) {
            "pause" -> player.pause()
            "resume" -> player.play()
            "prev" -> player.seekToPreviousMediaItem()
            "next" -> player.seekToNextMediaItem()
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
