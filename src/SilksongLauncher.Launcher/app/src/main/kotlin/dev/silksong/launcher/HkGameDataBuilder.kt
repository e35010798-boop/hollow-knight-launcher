package dev.silksong.launcher

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Builds the Dual Souls OBB from the user's own Hollow Knight 1.5.12620 PC
 * files. This is the launcher-side counterpart of what the prebuilt Hub did
 * manually:
 *
 *   1. concatenate seven files in the frozen HKManifest order,
 *   2. apply the 882 MB xdelta patch,
 *   3. verify the target size and SHA-256,
 *   4. install the OBB where Unity expects it.
 *
 * The xdelta3 executable and liblzma are Termux's Android arm64 builds. They
 * are extracted from assets into app storage and executed there (the app
 * targets SDK 28, so exec works on modern Android). The actual game data is
 * reconstructed only from files the user downloaded with their own Steam
 * account.
 */
object HkGameDataBuilder {

    private const val ASSET_DIR = "hk"
    const val PATCH_FILE_NAME = "hk-android-gog.xdelta"
    private const val SOURCE_FILE_NAME = "hk-source.bin"
    private const val OUTPUT_FILE_NAME = "hk-game.obb"

    /** Where our own UI may have left the Steam download. */
    private val PUBLIC_GAME_DIR = File("/sdcard/Download/DSH-Go/HollowKnightPC")
    private val PUBLIC_PATCH = File("/sdcard/Download/DSH-Go/$PATCH_FILE_NAME")

    data class Progress(val stage: String, val fraction: Float, val detail: String = "")

    data class Manifest(
        val gameVersion: String,
        val root: String,
        val paths: List<String>,
        val sizes: List<Long>,
        val sourceBytes: Long,
        val targetSize: Long,
        val targetSha256: String,
        val patchName: String,
        val patchSize: Long,
    )

    fun manifest(context: Context): Manifest {
        val json = context.assets.open("$ASSET_DIR/manifest.json").bufferedReader().use { it.readText() }
        val o = JSONObject(json)
        val paths = o.getJSONArray("paths")
        val sizes = o.getJSONArray("sizes")
        val pathList = (0 until paths.length()).map { paths.getString(it) }
        val sizeList = (0 until sizes.length()).map { sizes.getLong(it) }
        return Manifest(
            gameVersion = o.getString("gameVersion"),
            root = o.getString("root"),
            paths = pathList,
            sizes = sizeList,
            sourceBytes = o.getLong("sourceBytes"),
            targetSize = o.getLong("targetSize"),
            targetSha256 = o.getString("targetSha256"),
            patchName = o.getString("patchName"),
            patchSize = o.getLong("patchSize"),
        )
    }

    private fun externalFiles(context: Context): File? = context.getExternalFilesDir(null)

    fun gameLevelCandidates(context: Context): List<File> = buildList {
        // Our own SetupActivity downloads Steam depot chunks into files/depot.
        DepotLocation.downloadTarget(context)?.let { add(it) }
        context.getExternalFilesDir(null)?.let { add(File(it, "depot")) }
        // A folder the user explicitly picked in the old settings flow.
        runCatching { DepotLocation.picked(context) }.getOrNull()?.let { add(it) }
        add(PUBLIC_GAME_DIR)
        add(File("/sdcard/Download/DSH-Go/Hollow Knight"))
    }.distinctBy { it.absolutePath }

    fun patchCandidates(context: Context): List<File> = buildList {
        externalFiles(context)?.let { add(File(it, PATCH_FILE_NAME)) }
        add(File(context.filesDir, PATCH_FILE_NAME))
        add(PUBLIC_PATCH)
    }.distinctBy { it.absolutePath }

    /** The folder that contains Hollow Knight_Data / hollow_knight_Data. */
    fun findGameFolder(context: Context): File? {
        val m = runCatching { manifest(context) }.getOrNull() ?: return null
        for (candidate in gameLevelCandidates(context)) {
            if (!candidate.isDirectory) continue
            for (name in listOf(m.root, "Hollow Knight_Data", "hollow_knight_Data")) {
                val root = File(candidate, name)
                if (!root.isDirectory) continue
                var ok = true
                for (i in m.paths.indices) {
                    val p = File(root, m.paths[i])
                    if (!p.isFile || p.length() != m.sizes[i]) { ok = false; break }
                }
                if (ok) return candidate
            }
        }
        return null
    }

    /** The expected OBB for this installed APK. */
    fun expectedObb(context: Context): File? {
        val dir = context.obbDir ?: return null
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        return File(dir, "main.$code.${context.packageName}.obb")
    }

    /** True when an identifiable, plausibly complete OBB is already installed. */
    fun hasObb(context: Context): Boolean {
        val dir = context.obbDir ?: return false
        val files = dir.listFiles() ?: return false
        return files.any {
            it.isFile && it.name.startsWith("main.") && it.name.endsWith(".obb") &&
                it.length() > 900_000_000L
        }
    }

    fun installedObbSize(context: Context): Long {
        val dir = context.obbDir ?: return 0
        return (dir.listFiles() ?: emptyArray()).filter {
            it.isFile && it.name.startsWith("main.") && it.name.endsWith(".obb")
        }.maxOfOrNull { it.length() } ?: 0
    }

    fun findPatch(context: Context, m: Manifest = manifest(context)): File? =
        patchCandidates(context).firstOrNull { it.isFile && it.length() == m.patchSize }

    private fun loadAsset(context: Context, name: String, out: File, executable: Boolean) {
        out.parentFile?.mkdirs()
        context.assets.open("$ASSET_DIR/$name").use { input ->
            FileOutputStream(out).use { output -> input.copyTo(output) }
        }
        if (executable) {
            out.setReadable(true, false)
            out.setExecutable(true, false)
        }
    }

    private fun prepareTools(context: Context): File {
        val dir = File(context.filesDir, "hk-tools")
        if (!dir.isDirectory && !dir.mkdirs()) throw RuntimeException("无法创建工具目录")
        val xdelta = File(dir, "xdelta3")
        val lzma = File(dir, "liblzma.so.5")
        loadAsset(context, "xdelta3", xdelta, executable = true)
        loadAsset(context, "liblzma.so.5", lzma, executable = false)
        return xdelta
    }

    /**
     * Runs the whole build. [onProgress] is called from the calling thread.
     * Patch acquisition is the caller's job (HkPatchFetcher / the front end).
     */
    fun build(
        context: Context,
        onProgress: (Progress) -> Unit,
        m: Manifest = manifest(context),
    ): File {
        val patch = findPatch(context, m)
            ?: throw IllegalStateException("缺少补丁文件 ${m.patchName}")
        val gameLevel = findGameFolder(context)
            ?: throw IllegalStateException("没有找到完整的空洞骑士游戏文件，请先用 Steam 下载游戏本体")
        val sourceRoot = listOf(m.root, "Hollow Knight_Data", "hollow_knight_Data")
            .map { File(gameLevel, it) }
            .firstOrNull { it.isDirectory }
            ?: throw IllegalStateException("找不到 Hollow Knight_Data 目录")

        val toolsDir = File(context.filesDir, "hk-tools")
        val xdelta = prepareTools(context)
        val cache = context.cacheDir
        val source = File(cache, SOURCE_FILE_NAME)
        val output = File(cache, OUTPUT_FILE_NAME)
        source.delete()
        output.delete()

        try {
            // ── 1. rebuild the frozen xdelta source stream ───────────────
            var copied = 0L
            onProgress(Progress("准备游戏文件", 0.02f, "读取 7 个源文件"))
            val buffer = ByteArray(1 shl 20)
            FileOutputStream(source).use { out ->
                for (i in m.paths.indices) {
                    val p = File(sourceRoot, m.paths[i])
                    if (!p.isFile || p.length() != m.sizes[i]) {
                        throw IllegalStateException(
                            "游戏文件不匹配：${m.paths[i]}（需要 ${m.sizes[i]} 字节，实际 ${
                                if (p.isFile) p.length() else "不存在"
                            }）"
                        )
                    }
                    FileInputStream(p).use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n <= 0) break
                            out.write(buffer, 0, n)
                            copied += n
                            if ((copied and 0x3FFFFF) < n) {
                                onProgress(
                                    Progress(
                                        "准备游戏文件",
                                        0.02f + 0.13f * (copied.toFloat() / m.sourceBytes.coerceAtLeast(1)),
                                        "${copied / 1048576} / ${m.sourceBytes / 1048576} MB",
                                    )
                                )
                            }
                        }
                    }
                }
            }
            if (source.length() != m.sourceBytes) {
                throw IllegalStateException("源文件合计大小不对（${source.length()}）")
            }

            // ── 2. apply the xdelta patch ────────────────────────────────
            onProgress(Progress("编译游戏数据", 0.16f, "正在应用双魂补丁"))
            val process = ProcessBuilder(
                xdelta.absolutePath, "-d", "-f", "-s", source.absolutePath,
                patch.absolutePath, output.absolutePath,
            ).directory(cache).redirectErrorStream(true).apply {
                environment()["LD_LIBRARY_PATH"] = toolsDir.absolutePath
            }.start()
            val log = StringBuilder()
            val reader = Thread {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (log.length < 16000) log.append(line).append('\n')
                    }
                }
            }.apply { isDaemon = true; start() }

            var nextReport = 0L
            while (process.isAlive) {
                val len = output.length()
                if (len - nextReport > 8 * 1024 * 1024L) {
                    nextReport = len
                    onProgress(
                        Progress(
                            "编译游戏数据",
                            0.16f + 0.78f * (len.toFloat() / m.targetSize.coerceAtLeast(1)),
                            "${len / 1048576} / ${m.targetSize / 1048576} MB",
                        )
                    )
                }
                Thread.sleep(250)
            }
            val exit = process.waitFor()
            reader.join(3000)
            if (exit != 0) {
                throw IllegalStateException(
                    "补丁应用失败（xdelta3 exit $exit）${if (log.isNotBlank()) "：${log.toString().trim().takeLast(500)}" else ""}"
                )
            }
            if (output.length() != m.targetSize) {
                throw IllegalStateException(
                    "生成的游戏数据大小不对（${output.length()}，应为 ${m.targetSize}）"
                )
            }

            // ── 3. verify SHA-256 ────────────────────────────────────────
            onProgress(Progress("校验游戏数据", 0.95f, "SHA-256"))
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(output).use { input ->
                var hashed = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                    digest.update(buffer, 0, n)
                    hashed += n
                    if (hashed.toFloat() / m.targetSize > 0.01f) {
                        // coarse but keeps the bar moving on slow storage
                    }
                }
            }
            val got = digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
            if (!got.equals(m.targetSha256, ignoreCase = true)) {
                throw IllegalStateException("游戏数据校验失败：$got")
            }
            onProgress(Progress("安装游戏数据", 0.97f, "写入 OBB"))

            // ── 4. install where Unity/the prebuilt player expects it ─────
            val obbDir = context.obbDir
                ?: throw IllegalStateException("外部 OBB 目录不可用")
            if (!obbDir.isDirectory && !obbDir.mkdirs()) {
                throw IllegalStateException("无法创建 OBB 目录：${obbDir.absolutePath}")
            }
            val expected = expectedObb(context)
                ?: throw IllegalStateException("无法计算 OBB 文件名")
            val temp = File(obbDir, expected.name + ".part")
            temp.delete()
            output.inputStream().use { input ->
                FileOutputStream(temp).use { out -> input.copyTo(out, 1 shl 20) }
            }
            if (temp.length() != m.targetSize) {
                temp.delete()
                throw IllegalStateException("OBB 写入不完整")
            }
            if (expected.exists() && !expected.delete()) {
                temp.delete()
                throw IllegalStateException("无法替换旧的 OBB：${expected.absolutePath}")
            }
            if (!temp.renameTo(expected)) {
                temp.copyTo(expected, overwrite = true)
                temp.delete()
            }
            onProgress(Progress("完成", 1f, expected.name))
            LauncherLog.log("HK OBB installed: ${expected.absolutePath} (${m.targetSize} bytes)")
            return expected
        } finally {
            source.delete()
            output.delete()
        }
    }
}
