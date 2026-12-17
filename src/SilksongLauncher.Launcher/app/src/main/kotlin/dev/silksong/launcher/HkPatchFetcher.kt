package dev.silksong.launcher

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches the Dual Souls data patch from its public release. The patch is a
 * fixed artifact for Hollow Knight 1.5.12620; the game files still come from
 * the user's own Steam library.
 */
object HkPatchFetcher {

    private const val URL =
        "https://github.com/igawa6/dualsouls/releases/download/1.0.3/hk-android-gog.xdelta"
    private const val USER_AGENT = "HollowKnightLauncher/0.1"

    fun ensure(context: Context, onProgress: (HkGameDataBuilder.Progress) -> Unit): File {
        val m = HkGameDataBuilder.manifest(context)
        HkGameDataBuilder.findPatch(context, m)?.let { return it }

        val outDir = context.getExternalFilesDir(null) ?: context.filesDir
        val target = File(outDir, HkGameDataBuilder.PATCH_FILE_NAME)
        val part = File(outDir, HkGameDataBuilder.PATCH_FILE_NAME + ".part")
        outDir.mkdirs()

        if (target.isFile && target.length() == m.patchSize) {
            onProgress(HkGameDataBuilder.Progress("游戏补丁", 1f, "已存在"))
            return target
        }
        target.delete()

        var last: Throwable? = null
        for (attempt in 1..3) {
            try {
                val existing = if (part.isFile) part.length() else 0L
                onProgress(HkGameDataBuilder.Progress("下载游戏补丁", 0f, "尝试 $attempt/3"))
                val connection = open(URL, existing)
                try {
                    val code = connection.responseCode
                    if (code != 200 && code != 206) {
                        throw RuntimeException("补丁下载失败：HTTP $code")
                    }
                    val append = existing > 0 && code == 206
                    if (!append) part.delete()
                    connection.inputStream.use { input ->
                        FileOutputStream(part, append).use { output ->
                            val buffer = ByteArray(1 shl 20)
                            var done = existing
                            while (true) {
                                val n = input.read(buffer)
                                if (n <= 0) break
                                output.write(buffer, 0, n)
                                done += n
                                onProgress(
                                    HkGameDataBuilder.Progress(
                                        "下载游戏补丁",
                                        (done.toFloat() / m.patchSize.coerceAtLeast(1)).coerceIn(0f, 1f),
                                        "${done / 1048576} / ${m.patchSize / 1048576} MB",
                                    )
                                )
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                if (part.length() != m.patchSize) {
                    throw RuntimeException("补丁下载不完整（${part.length()}/${m.patchSize}）")
                }
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                onProgress(HkGameDataBuilder.Progress("游戏补丁", 1f, "已下载"))
                return target
            } catch (t: Throwable) {
                last = t
                LauncherLog.log("HK patch download attempt $attempt failed: ${t.message}")
                if (attempt < 3) Thread.sleep(1500L * attempt)
            }
        }
        throw RuntimeException("无法下载游戏补丁：${last?.message ?: "网络错误"}", last)
    }

    private fun open(url: String, existing: Long): HttpURLConnection {
        var current = url
        repeat(5) {
            val c = URL(current).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = true
            c.connectTimeout = 30000
            c.readTimeout = 60000
            c.setRequestProperty("User-Agent", USER_AGENT)
            c.setRequestProperty("Accept", "*/*")
            if (existing > 0) c.setRequestProperty("Range", "bytes=$existing-")
            val code = c.responseCode
            if (code in 300..399) {
                val next = c.getHeaderField("Location")
                c.disconnect()
                if (next.isNullOrBlank()) throw RuntimeException("补丁下载重定向无效")
                current = if (next.startsWith("http")) next else URL(URL(url), next).toString()
                return@repeat
            }
            return c
        }
        throw RuntimeException("补丁下载重定向次数过多")
    }
}
