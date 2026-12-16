// ModsActivity — what is installed, what worked, and what to do about it.
//
// The screen exists because of one property of this design: mods are compiled
// into the game rather than loaded by it, so a mod that cannot work fails at
// BUILD time. That is a real advantage over a runtime loader -- the failure is
// a line of text before anything is built, rather than a crash twenty minutes
// later on a handheld with no console -- but only if somebody is shown it.
//
// So each plugin is listed with what the weaver made of it: how many patches
// it applied, and every one it could not. The toggle takes effect the next
// time the game starts and costs nothing -- every plugin here is already
// compiled in, and the switch only decides whether its gate is opened. Adding
// or removing a file is the change that needs a rebuild, and the screen says
// so rather than letting the next launch quietly be the old build.

package dev.silksong.launcher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File

class ModsActivity : Activity() {

    private companion object {
        const val PICK_FOLDER = 41
    }

    private lateinit var list: LinearLayout
    private lateinit var mods: File
    private val buildSignature: String get() = BuildInstallation.signature(assets, UnityFetcher.buildKey(this))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mods = Mods.dir(this)
        runCatching { Mods.ensure(mods) }
        setContentView(buildUi())
        populate()
    }

    override fun onResume() {
        super.onResume()
        // The folder is edited from outside this app -- over USB, or in a file
        // manager -- so what was on screen a minute ago is not evidence of
        // anything.
        populate()
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#15121A"))
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }

        root.addView(TextView(this).apply {
            text = "模组"
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
        })

        root.addView(TextView(this).apply {
            text = "BepInEx 5 插件会在构建时编译进游戏。可在下方安装，或把 DLL 放到：\n" +
                mods.absolutePath +
                "\n添加、删除或替换模组后需要重新构建；启用或停用开关会在下次启动时生效。"
            setTextColor(Color.parseColor("#9C90A6"))
            textSize = 12f
            setPadding(0, dp(4), 0, dp(12))
        })

        // The default way in. A mod arrives as a folder -- extracted from a
        // download, on the device it was downloaded to -- and the alternative
        // is asking somebody to find Android/data in a file manager that may
        // not show it.
        root.addView(
            button("从文件夹安装模组", primary = true) { pick() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(12) },
        )

        val scroll = ScrollView(this).apply { isFillViewport = true }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f),
        )

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(12), 0, 0)
        }
        buttons.addView(
            button("重新构建", primary = true) { rebuild() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            },
        )
        buttons.addView(
            button("关闭") { finish() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        root.addView(buttons)

        return root
    }

    private fun populate() {
        list.removeAllViews()

        val found = Mods.all(mods)
        if (found.isEmpty()) {
            list.addView(note("还没有安装模组。请使用上方的「从文件夹安装模组」。"))
            list.addView(
                note(
                    "该方案不支持 Transpiler、运行时确定的补丁目标以及 Reflection.Emit；" +
                        "其他常见插件通常可以。",
                ),
            )
            return
        }

        val off = Mods.disabled(mods)
        val root = Il2cppConverter.rootFor(this)
        // Keyed by file name, because that is what the report carries and it
        // is not always what the assembly inside is called.
        val reports = Mods.lastReport(root).associateBy { it.file }
        val stale = Mods.isStale(mods, root, assets)
        val ready = try {
            BuildInstallation.isReady(File(filesDir, "pkg"), buildSignature)
        } catch (e: java.io.IOException) {
            LauncherLog.log("Could not check the installed build", e)
            false
        }

        if (!ready) {
            list.addView(note("游戏构建不完整或已过期，请重新构建以完成安装。"))
        } else if (stale) {
            list.addView(
                note(
                    "自上次构建后有模组被添加、替换或删除，请重新构建以应用。" +
                        "只切换启用开关不需要重新构建。",
                ),
            )
        }

        for (dll in found) {
            val relative = Mods.relativePath(mods, dll)
            // Per mod, not per folder: one replaced plugin makes the folder
            // stale while the others are still in the game, and a list that
            // called all six unbuilt would be lying about five of them.
            val built = ready && (Mods.isBuilt(mods, root, dll) ?: !stale)
            list.addView(row(relative, reports[dll.name], relative !in off, built))
        }
    }

    private fun row(relative: String, report: Mods.Plugin?, enabled: Boolean, built: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.parseColor("#1F1B25"))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            TextView(this).apply {
                text = report?.title ?: relative
                setTextColor(Color.WHITE)
                textSize = 15f
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        // Whether this file is in the game as it stands. The dot carries the
        // answer and the word says what the dot means, because a colour on its
        // own is no answer to somebody who cannot tell these two apart.
        header.addView(
            TextView(this).apply {
                text = if (built) "● 已构建" else "● 未构建"
                setTextColor(Color.parseColor(if (built) "#8BD6A0" else "#F2A0A8"))
                textSize = 11f
                setPadding(0, 0, dp(8), 0)
            },
        )
        @Suppress("DEPRECATION")
        header.addView(
            Switch(this).apply {
                isChecked = enabled
                setOnCheckedChangeListener { _, checked ->
                    Mods.setEnabled(mods, Il2cppConverter.rootFor(this@ModsActivity), relative, checked)
                    LauncherLog.log("mods: $relative ${if (checked) "enabled" else "disabled"}")
                    populate()
                }
            },
        )
        card.addView(header)

        card.addView(
            TextView(this).apply {
                text = summary(relative, report, enabled)
                setTextColor(Color.parseColor("#9C90A6"))
                textSize = 11f
            },
        )

        for (issue in report?.issues.orEmpty()) {
            card.addView(
                TextView(this).apply {
                    text = "• $issue"
                    setTextColor(Color.parseColor("#F2A0A8"))
                    textSize = 11f
                    setPadding(0, dp(2), 0, 0)
                },
            )
        }

        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        wrapper.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return wrapper
    }

    private fun summary(relative: String, report: Mods.Plugin?, enabled: Boolean): String {
        if (!enabled) return "$relative — 已停用"
        if (report == null) return "$relative — 尚未构建"
        val version = if (report.version.isEmpty()) "" else " v${report.version}"
        val patches = if (report.patched == 1) "1 个补丁" else "${report.patched} 个补丁"
        return when (report.status) {
            "Ok" -> "$relative$version — 已应用 $patches"
            "Partial" -> "$relative$version — 已应用 $patches，但存在问题"
            else -> "$relative$version — 未构建"
        }
    }

    private fun note(text: String) = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#9C90A6"))
        textSize = 12f
        setPadding(0, 0, 0, dp(10))
    }

    /**
     * Back to the build screen, which already knows how to do the least work
     * that would apply the change.
     */
    private fun rebuild() {
        try {
            startActivity(
                Intent(this, SetupActivity::class.java)
                    .putExtra(SetupActivity.EXTRA_REBUILD, true),
            )
            finish()
        } catch (t: Throwable) {
            Toast.makeText(this, "无法打开构建界面：${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ── installing one ─────────────────────────────────────────────────────

    private fun pick() {
        try {
            startActivityForResult(ModImport.intent(), PICK_FOLDER)
        } catch (t: Throwable) {
            Toast.makeText(this, "此设备没有文件夹选择器：${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_FOLDER) return
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return

        // On the main thread on purpose: a mod is a handful of files, the
        // screen it lands on is a list that has to be right immediately
        // afterwards, and a copy that took long enough to need a thread is one
        // the size guard should have refused.
        val result = try {
            ModImport.copy(this, uri, mods)
        } catch (t: Throwable) {
            LauncherLog.log("mods: import failed: $t")
            android.app.AlertDialog.Builder(this)
                .setTitle("无法安装该文件夹")
                .setMessage(t.message ?: t.toString())
                .setPositiveButton("确定", null)
                .show()
            return
        }

        populate()
        offerRebuild(result)
    }

    /**
     * The offer, not the decision -- as on the launch path. A rebuild is
     * several minutes, and somebody installing three mods in a row wants to be
     * asked once at the end rather than three times.
     */
    private fun offerRebuild(result: ModImport.Result) {
        val what = if (result.plugins == 1) "1 个程序集" else "${result.plugins} 个程序集"
        android.app.AlertDialog.Builder(this)
            .setTitle("已安装 ${result.name}")
            .setMessage(
                "已复制 $what。\n\n" +
                    "模组会被编译进游戏，因此需要重新构建后才会生效。重建需要几分钟，" +
                    "只会重新处理有变化的部分。\n\n" +
                    "现在重新构建，还是稍后再做？",
            )
            .setPositiveButton("立即重新构建") { _, _ -> rebuild() }
            .setNegativeButton("稍后", null)
            .show()
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit) =
        Button(this).apply {
            text = label
            setOnClickListener { onClick() }
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                Color.parseColor(if (primary) "#B24A57" else "#2D2735"),
            )
            setTextColor(if (primary) Color.WHITE else Color.parseColor("#F2EAF2"))
            setPadding(paddingLeft, dp(12), paddingRight, dp(12))
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
