package com.example.cast

import android.app.*
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.Response.Status

// 控制端的前台服务：切到游戏后仍能继续传视频
class CastService : Service() {
    companion object {
        private val files = mutableListOf<Uri>()
        val codes = mutableSetOf<String>()
        @Synchronized fun add(u: Uri): Int { files.add(u); return files.size - 1 }
        @Synchronized fun get(n: Int?): Uri? = n?.let { files.getOrNull(it) }
    }
    private var server: NanoHTTPD? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("cast", "投送", NotificationManager.IMPORTANCE_LOW))
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "cast") else Notification.Builder(this)
        startForeground(1, b.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("正在向旧手机投送视频").build())
        if (server == null) server = VideoServer().also { it.start() }
        return START_NOT_STICKY
    }

    override fun onDestroy() { server?.stop() }

    private inner class VideoServer : NanoHTTPD(8081) {
        override fun serve(s: IHTTPSession): Response {
            if (s.parameters["c"]?.firstOrNull() !in codes)
                return newFixedLengthResponse(Status.FORBIDDEN, MIME_PLAINTEXT, "no")
            val uri = get(s.parameters["id"]?.firstOrNull()?.toIntOrNull())
                ?: return newFixedLengthResponse(Status.NOT_FOUND, MIME_PLAINTEXT, "missing")
            val pfd = contentResolver.openFileDescriptor(uri, "r")
                ?: return newFixedLengthResponse(Status.NOT_FOUND, MIME_PLAINTEXT, "missing")
            val size = pfd.statSize
            val range = s.headers["range"]?.removePrefix("bytes=")?.split("-")
            val start = range?.getOrNull(0)?.toLongOrNull() ?: 0L
            val end = range?.getOrNull(1)?.toLongOrNull() ?: (size - 1)
            val input = ParcelFileDescriptor.AutoCloseInputStream(pfd)
            input.channel.position(start)
            val status = if (range == null) Status.OK else Status.PARTIAL_CONTENT
            return newFixedLengthResponse(status, contentResolver.getType(uri) ?: "video/mp4", input, end - start + 1).apply {
                addHeader("Accept-Ranges", "bytes")
                if (range != null) addHeader("Content-Range", "bytes $start-$end/$size")
            }
        }
    }
}
