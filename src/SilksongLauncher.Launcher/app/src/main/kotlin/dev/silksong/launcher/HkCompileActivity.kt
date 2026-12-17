package dev.silksong.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.concurrent.thread

/**
 * Front-end screen for the automatic Hollow Knight data build. It downloads
 * the xdelta patch if needed, calls HkGameDataBuilder and shows progress.
 * There is no Dual Souls Hub in this path.
 */
class HkCompileActivity : Activity() {

    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private lateinit var title: TextView
    private lateinit var btnStart: Button
    private lateinit var btnRetry: Button
    private lateinit var btnBack: Button

    @Volatile private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_hk_compile)
        progress = findViewById(R.id.hk_compile_progress)
        status = findViewById(R.id.txt_hk_compile_status)
        detail = findViewById(R.id.txt_hk_compile_detail)
        title = findViewById(R.id.txt_hk_compile_title)
        btnStart = findViewById(R.id.btn_hk_compile_start)
        btnRetry = findViewById(R.id.btn_hk_compile_retry)
        btnBack = findViewById(R.id.btn_hk_compile_back)

        btnBack.setOnClickListener { finish() }
        btnRetry.setOnClickListener { startBuild() }
        btnStart.setOnClickListener {
            // Route through the launcher so the same pre-launch cloud-save
            // pull runs as for the normal Play button. CLEAR_TOP refreshes
            // an existing home screen; without it there would be a second
            // launcher instance above it.
            startActivity(
                Intent(this, LauncherActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(LauncherActivity.EXTRA_LAUNCH_NOW, true)
            )
            finish()
        }
        startBuild()
    }

    private fun ui(block: () -> Unit) {
        runOnUiThread { if (!isFinishing) block() }
    }

    private fun startBuild() {
        if (running) return
        running = true
        ui {
            title.setText(R.string.hk_compile_title)
            progress.progress = 0
            status.text = getString(R.string.hk_compile_waiting)
            detail.text = ""
            btnStart.visibility = android.view.View.GONE
            btnRetry.visibility = android.view.View.GONE
        }
        thread(name = "hk-compile", isDaemon = true) {
            try {
                val patch = HkPatchFetcher.ensure(this) { p ->
                    val f = 0.12f * p.fraction
                    ui {
                        progress.progress = (f * 1000).toInt()
                        status.text = p.stage
                        detail.text = p.detail
                    }
                }
                HkGameDataBuilder.build(this, onProgress = { p ->
                    val f = 0.12f + 0.88f * p.fraction
                    ui {
                        progress.progress = (f * 1000).toInt()
                        status.text = p.stage
                        detail.text = p.detail
                    }
                })
                ui {
                    running = false
                    progress.progress = 1000
                    title.setText(R.string.hk_compile_done)
                    status.text = getString(R.string.hk_compile_done)
                    detail.text = HkGameDataBuilder.expectedObb(this)?.name ?: ""
                    btnStart.visibility = android.view.View.VISIBLE
                }
            } catch (t: Throwable) {
                LauncherLog.log("HK compile failed: ${t.message}")
                ui {
                    running = false
                    title.setText("游戏数据编译失败")
                    status.text = "游戏数据编译失败"
                    detail.text = t.message ?: t.javaClass.simpleName
                    btnRetry.visibility = android.view.View.VISIBLE
                    btnStart.visibility = android.view.View.GONE
                }
            }
        }
    }
}
