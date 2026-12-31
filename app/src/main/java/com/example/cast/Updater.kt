package com.example.cast

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.URL
import kotlin.concurrent.thread

// 启动时检查 GitHub 上的最新发布版本
fun Activity.checkUpdate() {
    if (BuildConfig.REPO.isEmpty()) return
    thread {
        try {
            val json = JSONObject(URL("https://api.github.com/repos/${BuildConfig.REPO}/releases/latest").readText())
            val latest = json.getString("tag_name").removePrefix("v").toInt()
            if (latest <= BuildConfig.VERSION_CODE) return@thread
            val url = json.getJSONArray("assets").getJSONObject(0).getString("browser_download_url")
            runOnUiThread {
                if (!isFinishing) AlertDialog.Builder(this).setTitle("发现新版本")
                    .setPositiveButton("更新") { _, _ -> download(url) }
                    .setNegativeButton("以后再说", null).show()
            }
        } catch (e: Exception) { }
    }
}

private fun Activity.download(url: String) {
    Toast.makeText(this, "正在下载更新…", Toast.LENGTH_LONG).show()
    thread {
        try {
            val file = File(externalCacheDir, "update.apk")
            URL(url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
            val uri = if (Build.VERSION.SDK_INT >= 24) FileProvider.getUriForFile(this, "com.example.cast.files", file)
                      else Uri.fromFile(file)
            runOnUiThread {
                startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
        } catch (e: Exception) {
            runOnUiThread { Toast.makeText(this, "下载失败，请稍后重试", Toast.LENGTH_SHORT).show() }
        }
    }
}
