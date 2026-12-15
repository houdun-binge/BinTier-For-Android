package dev.bintier.android

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 应用内更新：查 GitHub Releases 的最新版本，下载 APK，交给系统安装器。
 *
 * 没有做后台自动检查——手机端升级要用户点同意，静默下载没有意义。
 */
object UpdateChecker {
    data class Asset(val name: String, val url: String, val size: Long, val digest: String? = null)
    data class Latest(
        val channel: String,
        val version: String,
        val pageUrl: String,
        val notes: String,
        val apk: Asset?,
    )

    /**
     * 两个发布通道。国内直连 GitHub 不稳，反过来说 Gitee 的 API 在国外也不一定好；
     * 两边都查一次，谁有更高版本用谁，带 APK 的优先。
     */
    private val CHANNELS = listOf(
        "Gitee" to "https://gitee.com/api/v5/repos/Ru_Liu/BinTier-For-Android/releases/latest",
        "GitHub" to "https://api.github.com/repos/houdun-binge/BinTier-For-Android/releases/latest",
    )

    fun currentVersion(): String = BuildConfig.VERSION_NAME

    /** 拉最新 release；失败抛异常，由调用方翻译成人话。 */
    private fun fetch(channel: String, api: String): Latest {
        val conn = (URL(api).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "BinTier-Android")
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val tag = json.optString("tag_name").removePrefix("v")
        var apk: Asset? = null
        val assets = json.optJSONArray("assets") ?: JSONArray()
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name")
            if (name.endsWith(".apk", ignoreCase = true)) {
                // GitHub 的 asset 带 digest（"sha256:<hex>"）；Gitee 没有，取到 null 就跳过校验。
                apk = Asset(
                    name,
                    a.optString("browser_download_url"),
                    a.optLong("size"),
                    a.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
                )
                break
            }
        }
        return Latest(channel, tag, json.optString("html_url"), json.optString("body"), apk)
    }

    /** 两个通道都查；都不通才抛错。 */
    fun best(ctx: Context): List<Latest> {
        val results = mutableListOf<Latest>()
        var lastError: Throwable? = null
        CHANNELS.forEach { (name, api) ->
            runCatching { fetch(name, api) }
                .onSuccess { results.add(it) }
                .onFailure { lastError = it }
        }
        if (results.isEmpty()) {
            throw lastError ?: IllegalStateException(ctx.getString(R.string.update_error_no_source))
        }
        // 带 APK 的优先，其次版本号高的
        return results.sortedWith(
            compareByDescending<Latest> { it.apk != null }.thenByDescending { versionKey(it.version) },
        )
    }

    private fun versionKey(v: String): Int =
        v.split('.').take(3).fold(0) { acc, part -> acc * 1000 + (part.toIntOrNull() ?: 0) }

    /** 版本号比较，只按数字段。 */
    fun newer(latest: String, current: String): Boolean {
        val a = latest.split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = (a.getOrElse(i) { 0 }) - (b.getOrElse(i) { 0 })
            if (d != 0) return d > 0
        }
        return false
    }

    fun download(
        ctx: Context,
        asset: Asset,
        onProgress: (Int) -> Unit,
        isActive: () -> Boolean = { true },
    ): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val dest = File(dir, asset.name)
        if (dest.exists() && asset.size > 0 && dest.length() == asset.size && verify(dest, asset)) return dest
        if (!isActive()) throw java.io.InterruptedIOException(ctx.getString(R.string.update_error_cancelled))

        var conn = (URL(asset.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "BinTier-Android")
        }
        // GitHub 的下载会 302 到 objects.githubusercontent.com
        if (conn.responseCode in 300..399) {
            val location = conn.getHeaderField("Location")
            conn = (URL(location).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
            }
        }
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: asset.size
        if (total <= 0) throw IllegalStateException(ctx.getString(R.string.update_error_missing_size))
        conn.inputStream.use { input ->
            dest.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var read = 0L
                while (true) {
                    // 页面关闭/旋转会取消协程；阻塞读之间主动退出，避免旧下载与新下载并发写同一个包。
                    if (!isActive()) throw java.io.InterruptedIOException(ctx.getString(R.string.update_error_cancelled))
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    read += n
                    onProgress(((read * 100) / total).toInt().coerceIn(0, 100))
                }
            }
        }
        // 与发布信息里声明的摘要比对；对不上说明包不完整或被篡改，宁可报错也不要交给安装器。
        if (!verify(dest, asset)) {
            dest.delete()
            throw IllegalStateException(ctx.getString(R.string.update_error_verify))
        }
        return dest
    }

    /** sha256 摘要校验。发布信息没有 digest（如 Gitee）时只做大小校验，大小未知则放行。 */
    private fun verify(file: File, asset: Asset): Boolean {
        if (!file.exists()) return false
        if (asset.size > 0 && file.length() != asset.size) return false
        val expected = asset.digest ?: return true
        val actual = file.inputStream().use { input ->
            val md = java.security.MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        return actual.equals(expected, ignoreCase = true)
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
    }
}
