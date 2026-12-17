// LauncherActivity — the menu, and the app's entry point once the game has
// been built. GameActivity is a regular non-launchable Activity, invoked only
// via the Intent in launchGame().
//
// One panel: a button stack (Log in, Pull saves, Push saves, Settings, Launch
// game) beside a live mirror of LauncherLog, so the user can see what is
// happening end to end. Sign-in state is persisted via TokenStore and GogAuth; see CloudAccount.

package dev.silksong.launcher

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class LauncherActivity : Activity() {

    companion object {
        /** Set by setup only when the app was just opened from its icon. */
        const val EXTRA_AUTO_LAUNCH = "dev.silksong.launcher.extra.AUTO_LAUNCH"

        /** Explicit one-shot launch request (e.g. the compile screen's Play button). */
        const val EXTRA_LAUNCH_NOW = "dev.silksong.launcher.extra.LAUNCH_NOW"

        // The game is the depot-built player in this same package. It is not
        // Unity's own activity: dev.silksong.shell.GameActivity owns the
        // window and points the engine's library lookup at app storage.
        private const val UNITY_ACTIVITY_CLASS = "dev.silksong.shell.GameActivity"

        private const val REQ_LOGIN = 1
        private const val REQ_GOG_LOGIN = 2
        private const val REQ_EXPORT_SAVES = 3
        private const val REQ_IMPORT_SAVES = 4

        private const val MAX_IMPORT_FILES = 2000
        private const val MAX_IMPORT_BYTES = 512L * 1024L * 1024L
    }

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Panels.
    private lateinit var launchPanel: LinearLayout

    // Launch-panel widgets.
    private lateinit var txtLoginStatus: TextView
    private lateinit var btnLogin: Button
    private lateinit var btnPull: Button
    private lateinit var btnPush: Button
    private lateinit var spinPull: ProgressBar
    private lateinit var spinPush: ProgressBar
    private lateinit var btnMods: Button
    private lateinit var btnSettings: Button
    private lateinit var btnLogs: Button
    private lateinit var btnExport: Button
    private lateinit var btnImport: Button
    private lateinit var btnLaunch: Button

    /**
     * One player-class repair per visit to this screen. See
     * [repairPlayerClasses].
     */
    private var repairAttempted = false
    private lateinit var logScroll: ScrollView
    private lateinit var txtLog: TextView

    private lateinit var settings: SettingsStore

    /** Steam or GOG, whichever cloud saves sync with -- one at a time. See [CloudAccount]. */
    private var account: CloudAccount? = null

    // True between launchGame() and the next onResume. Drives the
    // auto-push trigger: only push when we just returned from the game
    // (so a casual "user opened the launcher to read the log" doesn't
    // fire a push).
    private var returningFromGame: Boolean = false

    // Reentrancy guard for cloud operations — manual + auto can both
    // schedule pulls/pushes and we don't want overlapping sessions on
    // the same Steam account.
    private var cloudJob: Job? = null

    // Mirrors LauncherLog into the on-screen log panel.
    private val logListener = LauncherLog.Listener { _, snapshot ->
        runOnUiThread {
            txtLog.text = snapshot.joinToString("\n")
            logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_launcher)

        launchPanel = findViewById(R.id.launch_panel)
        txtLoginStatus = findViewById(R.id.txt_login_status)
        btnLogin = findViewById(R.id.btn_login)
        btnPull = findViewById(R.id.btn_pull)
        btnPush = findViewById(R.id.btn_push)
        spinPull = findViewById(R.id.spin_pull)
        spinPush = findViewById(R.id.spin_push)
        btnMods = findViewById(R.id.btn_mods)
        btnSettings = findViewById(R.id.btn_settings)
        btnLogs = findViewById(R.id.btn_logs)
        btnExport = findViewById(R.id.btn_export)
        btnImport = findViewById(R.id.btn_import)
        btnLaunch = findViewById(R.id.btn_launch)
        logScroll = findViewById(R.id.log_scroll)
        txtLog = findViewById(R.id.txt_log)

        // Seed log mirror with any messages emitted before we attached.
        txtLog.text = LauncherLog.snapshot().joinToString("\n")
        LauncherLog.addListener(logListener)

        settings = SettingsStore(this)
        account = CloudAccount.current(this)
        refreshLoginUi()
        LauncherLog.log("Launcher ready. Signed in: ${account?.label ?: "no"}")

        // Attach click listeners up front — independent of which panel
        // is visible. setOnClickListener registers on the View object
        // itself; visibility transitions don't unregister anything.
        // Doing it here (vs deferring into showLaunchPanel's post()) is
        // important because the Ayn Thor's built-in gamepad input puts
        // Android into "non-touch focus mode": tap-1 just moves focus,
        // tap-2 fires the click — which was the actual two-press bug.
        // Setting listeners early + NEVER calling requestFocus() keeps
        // the activity in touch mode where tap = click.
        btnLogin.setOnClickListener { onLoginClicked() }
        btnPull.setOnClickListener { onPullClicked() }
        btnPush.setOnClickListener { onPushClicked() }
        btnMods.setOnClickListener {
            startActivity(Intent(this, ModsActivity::class.java))
        }
        btnSettings.setOnClickListener { onSettingsClicked() }
        btnLogs.setOnClickListener {
            startActivity(Intent(this, LogActivity::class.java))
        }
        btnExport.setOnClickListener { onExportClicked() }
        btnImport.setOnClickListener { onImportClicked() }
        btnLaunch.setOnClickListener { onLaunchClicked() }

        showLaunchPanel()

        // Only a genuine app open: setup forwarding the icon tap (or the icon
        // landing here directly). Not a recreation behind the game, and not a
        // hand-off after a build or a "Play" tap on the setup screen.
        val opened = intent?.getBooleanExtra(EXTRA_AUTO_LAUNCH, false) == true ||
            intent?.action == Intent.ACTION_MAIN
        if (savedInstanceState == null && opened && settings.autoLaunch) {
            LauncherLog.log("Auto-launch: starting the game")
            btnLaunch.post { onLaunchClicked() }
        }
        if (savedInstanceState == null && intent?.getBooleanExtra(EXTRA_LAUNCH_NOW, false) == true) {
            intent.removeExtra(EXTRA_LAUNCH_NOW)
            LauncherLog.log("Launch-now: starting after the build screen")
            btnLaunch.post { onLaunchClicked() }
        }
    }

    override fun onDestroy() {
        LauncherLog.removeListener(logListener)
        uiScope.cancel()
        super.onDestroy()
    }

    // ── State transitions ──────────────────────────────────────────────

    private fun showLaunchPanel() {
        launchPanel.visibility = View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        // A sign-in can change on another screen -- setup's GOG download
        // signs in to GOG, and with it out of Steam.
        account = CloudAccount.current(this)
        refreshLoginUi()
        // Auto-push fires after the user returns from playing the
        // game. We use a flag (set in launchGame) instead of just
        // "always on resume" so dismissing dialogs / opening
        // Settings + coming back doesn't trigger a push.
        if (returningFromGame) {
            returningFromGame = false
            maybeAutoPush()
        }
    }

    // ── Login ──────────────────────────────────────────────────────────

    /**
     * One button for the account: "Sign in" asks which, and "Signed into
     * Steam" / "Signed into GOG" offers to sign out. There is no switching
     * straight from one to the other -- signing out and picking the other is
     * the way, and says plainly that the first is gone.
     */
    private fun onLoginClicked() {
        val current = account
        if (current != null) {
            confirmSignOut(current)
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.sign_in_pick_title)
            .setItems(arrayOf("Steam", "GOG")) { _, which ->
                val activity = if (which == 0) LoginActivity::class.java else GogLoginActivity::class.java
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(this, activity), if (which == 0) REQ_LOGIN else REQ_GOG_LOGIN)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmSignOut(current: CloudAccount) {
        android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.sign_out_title, current.label))
            .setMessage(R.string.sign_out_message)
            .setPositiveButton(R.string.sign_out_confirm) { _, _ ->
                CloudAccount.signOut(this, current)
                account = null
                refreshLoginUi()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    @Deprecated("Use the Activity Result APIs — fine for Phase 1 scaffolding")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_EXPORT_SAVES) {
            if (resultCode == RESULT_OK) {
                val uri = data?.data
                if (uri != null) exportSavesTo(uri)
                else LauncherLog.log("Save export: no destination selected")
            } else {
                LauncherLog.log("Save export cancelled")
            }
            return
        }
        if (requestCode == REQ_IMPORT_SAVES) {
            if (resultCode == RESULT_OK) {
                val uri = data?.data
                if (uri != null) confirmImportSaves(uri)
                else LauncherLog.log("Save import: no file selected")
            } else {
                LauncherLog.log("Save import cancelled")
            }
            return
        }
        if (requestCode == REQ_GOG_LOGIN) {
            onGogLogin(resultCode, data)
            return
        }
        if (requestCode != REQ_LOGIN) return
        if (resultCode != RESULT_OK || data == null) {
            LauncherLog.log("Login cancelled")
            return
        }
        val accountName = data.getStringExtra(LoginActivity.EXTRA_ACCOUNT)
        val token = data.getStringExtra(LoginActivity.EXTRA_TOKEN)
        if (accountName.isNullOrEmpty() || token.isNullOrEmpty()) {
            LauncherLog.log("Login returned without account/token")
            return
        }
        val newCreds = TokenStore.Credentials(accountName, token)
        CloudAccount.signedInToSteam(this, newCreds)
        account = CloudAccount.Steam(newCreds)
        refreshLoginUi()
    }

    private fun onGogLogin(resultCode: Int, data: Intent?) {
        val code = data?.getStringExtra(GogLoginActivity.EXTRA_CODE)
        if (resultCode != RESULT_OK || code.isNullOrEmpty()) {
            LauncherLog.log("GOG sign-in cancelled")
            return
        }
        btnLogin.isEnabled = false
        uiScope.launch {
            try {
                GogAuth.authenticateWithCode(this@LauncherActivity, code)
                CloudAccount.signedInToGog(this@LauncherActivity)
                account = CloudAccount.Gog
            } catch (t: Throwable) {
                LauncherLog.log("GOG sign-in failed: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                btnLogin.isEnabled = true
                refreshLoginUi()
            }
        }
    }

    private fun refreshLoginUi() {
        val a = account
        if (a == null) {
            txtLoginStatus.text = getString(R.string.home_signed_out)
            btnLogin.text = getString(R.string.action_sign_in)
            btnPull.isEnabled = false
            btnPush.isEnabled = false
        } else {
            val displayName = (a as? CloudAccount.Steam)?.credentials?.accountName ?: a.label
            txtLoginStatus.text = getString(R.string.home_signed_in_as, displayName)
            btnLogin.text = getString(R.string.action_signed_into, a.label)
            btnPull.isEnabled = cloudJob?.isActive != true
            btnPush.isEnabled = cloudJob?.isActive != true
        }
    }

    // ── Cloud save: pull (Phase 1c) ────────────────────────────────────

    private fun onPullClicked() {
        val c = account
        if (c == null) {
            LauncherLog.log("Pull: not logged in")
            return
        }
        runCloudJob(spinPull, btnPull, R.string.action_pull_saves_busy) { pullFlow(c, source = "manual") }
    }

    /**
     * Shared analyze + conflict-prompt + download pipeline used by the
     * Pull button and the pre-launch sync. Either pulls EVERYTHING the
     * analyzer flagged (safe set + conflicts when the user keeps remote)
     * or pulls NOTHING — never a per-slot mix.
     *
     * Returns true if the caller may proceed (synced, nothing to do, or
     * the conflict was resolved by keeping local/remote); false only
     * when the user cancelled an unresolved conflict — the pre-launch
     * path uses that to abort the game launch.
     */
    private suspend fun pullFlow(c: CloudAccount, source: String): Boolean {
        try {
            LauncherLog.log("Analyzing cloud vs local saves ($source pull)…")
            val analysis = CloudSync.analyzePull(this@LauncherActivity, c)

            if (analysis.toDownload.isEmpty() && analysis.conflicts.isEmpty()) {
                LauncherLog.log("Pull: nothing newer on cloud")
                return true
            }

            if (analysis.hasConflicts) {
                when (confirmConflictResolution(analysis.conflicts.map { it.localFile.name }, newerSide = "local")) {
                    ConflictChoice.KEEP_LOCAL -> {
                        LauncherLog.log("Conflict: keep local — pushing local saves over cloud")
                        pushLocalOverCloud(c)
                        return true
                    }
                    ConflictChoice.CANCEL -> {
                        LauncherLog.log("Pull cancelled by user (local is newer for ${analysis.conflicts.size} file(s))")
                        return false
                    }
                    ConflictChoice.KEEP_REMOTE -> {
                        // Fall through: download EVERYTHING flagged (safe +
                        // conflicts), clobbering the newer local copies with
                        // cloud. All-or-nothing — never a mix of slots.
                        LauncherLog.log("Conflict: keep remote — overwriting local with cloud")
                    }
                }
                CloudSync.pullItems(this@LauncherActivity, c, analysis.toDownload + analysis.conflicts).collect { }
            } else {
                CloudSync.pullItems(this@LauncherActivity, c, analysis.toDownload).collect { }
            }
            return true
        } catch (t: Throwable) {
            LauncherLog.log("Pull failed: ${t.message ?: t.javaClass.simpleName}")
            android.util.Log.e("SilksongLauncher.Cloud", "pull flow failed ($source)", t)
            signInLost(c, t)
            return true
        }
    }

    // ── Cloud save: push (Phase 1d) ────────────────────────────────────

    private fun onPushClicked() {
        if (cloudJob?.isActive == true) {
            Toast.makeText(this, R.string.save_cloud_busy, Toast.LENGTH_LONG).show()
            return
        }
        val c = account as? CloudAccount.Steam
        if (c == null) {
            LauncherLog.log("Push: not signed in to Steam")
            Toast.makeText(this, R.string.save_cloud_not_ready, Toast.LENGTH_LONG).show()
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.cloud_upload_confirm_title)
            .setMessage(R.string.cloud_upload_confirm_message)
            .setPositiveButton(R.string.cloud_upload_confirm_continue) { _, _ ->
                runCloudJob(spinPush, btnPush, R.string.action_push_saves_busy) {
                    pushManualFlow(c)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /**
     * Manual upload after the overwrite warning. It is deliberately more
     * persistent than the automatic path: analysis and upload both rotate
     * through the hidden Steam route ladder until the upload detector confirms
     * that every local slot file is actually in Steam Cloud byte-for-byte.
     */
    private suspend fun pushManualFlow(c: CloudAccount.Steam) {
        var attempt = 0
        while (true) {
            val routeIndex = Math.floorMod(attempt, SteamLoginRouter.routes.size)
            val route = SteamLoginRouter.routes[routeIndex]
            val routeAccount = c.copy(routeIndex = routeIndex)
            try {
                LauncherLog.log("Upload: analyzing saves (route ${route.label})…")
                val analysis = CloudSync.analyzePush(this@LauncherActivity, routeAccount)
                // The user has already accepted the overwrite warning, so local
                // wins even where the cloud copy is newer.
                val items = analysis.all
                CloudSync.pushItems(
                    this@LauncherActivity,
                    routeAccount,
                    items,
                    toDelete = analysis.toDelete,
                ).collect { }
                showCloudUploadSuccess()
                return
            } catch (t: Throwable) {
                if (CloudAccount.isSignInLost(t)) {
                    signInLost(c, t)
                    return
                }
                // Hidden from the UI: rotate the route and try the whole
                // analyze + upload operation again.
                android.util.Log.w(
                    "HollowKnightLauncher.Cloud",
                    "manual upload route ${route.label} attempt ${attempt + 1} failed: " +
                        (t.message ?: t.javaClass.simpleName),
                )
                attempt++
                kotlinx.coroutines.delay(800L + 400L * (attempt % 5))
            }
        }
    }

    private fun showCloudUploadSuccess() {
        Toast.makeText(this, R.string.cloud_upload_success, Toast.LENGTH_SHORT).show()
    }

    /**
     * Settings → auto-push, triggered from [onResume] when we just
     * came back from the game. Same execution path as the manual
     * Push button: a conflict prompt still appears if any local
     * file is older than the cloud copy.
     */
    private fun maybeAutoPush() {
        val c = account as? CloudAccount.Steam ?: return
        if (!settings.autoPush) return
        LauncherLog.log("Auto-push: starting (returned from game, settings enabled)")
        runCloudJob(spinPush, btnPush, R.string.action_push_saves_busy) { pushFlow(c) }
    }

    private suspend fun pushFlow(c: CloudAccount) {
        try {
            LauncherLog.log("Analyzing local vs cloud saves…")
            val analysis = CloudSync.analyzePush(this@LauncherActivity, c)

            // Proceed when there's anything to do — uploads, conflicts,
            // OR cloud orphans to prune. Without the toDelete check we
            // bail out whenever nothing is queued for upload, so a
            // "delete-only" push (local pruned a rotated userN.dat.bakM
            // backup that cloud still holds, with no newer file to send)
            // would skip pushItems/toDelete entirely and leak the orphan.
            if (analysis.toUpload.isEmpty() &&
                analysis.conflicts.isEmpty() &&
                analysis.toDelete.isEmpty()
            ) {
                LauncherLog.log("Push: nothing to do (all ${analysis.skipped.size} local file(s) already match cloud, no orphans)")
                return
            }

            if (analysis.hasConflicts) {
                when (confirmConflictResolution(analysis.conflicts.map { it.localFile.name }, newerSide = "cloud")) {
                    ConflictChoice.KEEP_REMOTE -> {
                        LauncherLog.log("Conflict: keep remote — pulling cloud saves over local")
                        pullCloudOverLocal(c)
                        return
                    }
                    ConflictChoice.CANCEL -> {
                        LauncherLog.log("Push cancelled by user (cloud is newer for ${analysis.conflicts.size} file(s))")
                        return
                    }
                    ConflictChoice.KEEP_LOCAL -> {
                        // Fall through: upload EVERYTHING (safe + conflicts),
                        // clobbering the newer cloud copies with local.
                        LauncherLog.log("Conflict: keep local — overwriting cloud with local")
                    }
                }
                CloudSync.pushItems(this@LauncherActivity, c, analysis.all, toDelete = analysis.toDelete).collect { }
            } else {
                CloudSync.pushItems(this@LauncherActivity, c, analysis.toUpload, toDelete = analysis.toDelete).collect { }
            }
            // This point is reached only after CloudSync's upload detector has
            // verified the cloud bytes, not when the upload RPC merely returned.
            showCloudUploadSuccess()
        } catch (t: Throwable) {
            LauncherLog.log("Push failed: ${t.message ?: t.javaClass.simpleName}")
            android.util.Log.e("SilksongLauncher.Cloud", "push flow failed", t)
            signInLost(c, t)
        }
    }

    // ── Local save backup: export / import ─────────────────────────────

    private fun onExportClicked() {
        val files = saveFiles()
        if (files.isEmpty()) {
            Toast.makeText(this, R.string.save_export_empty, Toast.LENGTH_LONG).show()
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, "HollowKnightSaves-$stamp.zip")
        }
        startActivityForResult(intent, REQ_EXPORT_SAVES)
    }

    private fun onImportClicked() {
        if (cloudJob?.isActive == true) {
            Toast.makeText(this, R.string.save_cloud_busy, Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
        }
        startActivityForResult(intent, REQ_IMPORT_SAVES)
    }

    private fun exportSavesTo(uri: Uri) {
        val files = saveFiles()
        if (files.isEmpty()) {
            Toast.makeText(this, R.string.save_export_empty, Toast.LENGTH_LONG).show()
            return
        }
        uiScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val out = contentResolver.openOutputStream(uri)
                        ?: throw IOException("无法打开输出文件")
                    out.use { writeSaveZip(it, files) }
                }
                Toast.makeText(this@LauncherActivity, R.string.save_export_success, Toast.LENGTH_SHORT).show()
                LauncherLog.log("Save export: wrote ${files.size} file(s) to $uri")
            } catch (t: Throwable) {
                showTransferError(R.string.save_export_failed, t)
            }
        }
    }

    private fun confirmImportSaves(uri: Uri) {
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.save_import_confirm_title)
            .setMessage(R.string.save_import_confirm_message)
            .setPositiveButton(R.string.save_import_confirm_ok) { _, _ -> importSavesFrom(uri) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun importSavesFrom(uri: Uri) {
        if (cloudJob?.isActive == true) {
            Toast.makeText(this, R.string.save_cloud_busy, Toast.LENGTH_LONG).show()
            return
        }
        uiScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { importSaves(uri) }
            }
            result.onSuccess { count ->
                Toast.makeText(
                    this@LauncherActivity,
                    getString(R.string.save_import_success, count),
                    Toast.LENGTH_LONG,
                ).show()
                LauncherLog.log("Save import: restored $count file(s) from $uri")
            }.onFailure { t ->
                if (t is NoSaveFilesException) {
                    Toast.makeText(this@LauncherActivity, R.string.save_import_empty, Toast.LENGTH_LONG).show()
                    LauncherLog.log("Save import: no save files in the archive")
                } else {
                    showTransferError(R.string.save_import_failed, t)
                }
            }
        }
    }

    private class NoSaveFilesException : IOException("压缩包里没有存档文件")

    private fun saveFiles(): List<File> = HkSaves.transferFiles(HkSaves.dir(this))

    private fun saveFiles(dir: File): List<File> = HkSaves.transferFiles(dir)

    private fun writeSaveZip(out: OutputStream, files: List<File>) {
        ZipOutputStream(out).use { zip ->
            for (file in files) {
                zip.putNextEntry(ZipEntry(file.name))
                FileInputStream(file).use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Extracts flat entries from a zip. Returns the number of files written. */
    private fun extractSaveZip(input: InputStream, target: File): Int {
        var count = 0
        var total = 0L
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = entry.name
                if (!isSafeSaveName(name)) throw IOException("压缩包包含不安全的文件名：$name")
                val out = File(target, name)
                FileOutputStream(out).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        fos.write(buf, 0, n)
                        total += n
                        if (total > MAX_IMPORT_BYTES) throw IOException("压缩包过大，已拒绝导入")
                    }
                }
                count++
                if (count > MAX_IMPORT_FILES) throw IOException("压缩包文件数量过多")
            }
        }
        return count
    }

    private fun isSafeSaveName(name: String): Boolean =
        name.isNotEmpty() &&
            name != "." && name != ".." &&
            !name.contains('/') && !name.contains('\\') &&
            HkSaves.isTransferFile(name)

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    private fun backupSaves(dir: File, backupDir: File): File {
        backupDir.mkdirs()
        val backup = File(backupDir, "hollowknight-saves-${timestamp()}.zip")
        FileOutputStream(backup).use { writeSaveZip(it, saveFiles(dir)) }
        return backup
    }

    private fun importSaves(uri: Uri): Int {
        val dir = HkSaves.dir(this)
        dir.mkdirs()
        val tmp = File(cacheDir, "save-import-${System.nanoTime()}")
        if (!tmp.mkdirs()) throw IOException("无法创建临时目录")
        try {
            val input = contentResolver.openInputStream(uri)
                ?: throw IOException("无法读取所选文件")
            input.use { extractSaveZip(it, tmp) }
            val imported = tmp.listFiles()?.filter { it.isFile }.orEmpty()
            if (imported.isEmpty() || imported.none { HkSaves.isTransferFile(it.name) }) {
                throw NoSaveFilesException()
            }

            // Only replace the slots present in the archive. A single-slot
            // Hub export (user1.dat) must not delete the other three slots,
            // and the shared settings file must be replaced only when the
            // archive actually carries it.
            val importedSlots = imported.mapNotNull { HkSaves.slotOf(it.name) }.toSet()
            val replacesShared = imported.any { it.name == HkSaves.SHARED }
            val backup = backupSaves(dir, File(filesDir, "save-backups"))
            try {
                for (slot in importedSlots) {
                    File(dir, "user$slot.dat").delete()
                    File(dir, "user${slot}_${HkSaves.GAME_VERSION}.dat").delete()
                }
                if (replacesShared) File(dir, HkSaves.SHARED).delete()
                for (file in imported) {
                    file.copyTo(File(dir, file.name), overwrite = true)
                }
                // Hollow Knight reads its version-suffixed twin. A single
                // userN.dat from a Hub export has no twin; create it here so
                // the imported slot cannot read as old or empty.
                HkSaves.ensureVersionPairs(dir)
            } catch (t: Throwable) {
                // Restore save files only. The Hollow Knight persistent data
                // directory also holds game settings, mods and caches; a
                // failed import must never touch those.
                try {
                    HkSaves.transferFiles(dir).forEach { it.delete() }
                    FileInputStream(backup).use { extractSaveZip(it, dir) }
                    HkSaves.ensureVersionPairs(dir)
                } catch (restoreError: Throwable) {
                    LauncherLog.log("Save import: restoring the automatic backup failed", restoreError)
                }
                throw t
            }
            LauncherLog.log("Save import: backup at ${backup.absolutePath}")
            return imported.size
        } finally {
            runCatching { tmp.deleteRecursively() }
        }
    }

    private fun showTransferError(messageRes: Int, t: Throwable) {
        LauncherLog.log("Save transfer failed", t)
        Toast.makeText(
            this,
            getString(messageRes, t.message ?: t.javaClass.simpleName),
            Toast.LENGTH_LONG,
        ).show()
    }

    /**
     * When a cloud operation failed because the sign-in itself is gone --
     * Steam or GOG no longer takes the saved token -- says so, and signs out.
     *
     * Kept otherwise, a dead sign-in leaves the button reading "Signed into
     * Steam" while every sync fails the same way, with the reason only in the
     * log. Playing is never held up by it: a pre-launch pull that ends here
     * still starts the game, on the saves already on the device.
     */
    private fun signInLost(failed: CloudAccount, t: Throwable) {
        if (!CloudAccount.isSignInLost(t)) return
        // Only if it is still the account that failed: a sign-in made in the
        // meantime is not the one that expired.
        if (account != failed) return
        CloudAccount.signOut(this, failed)
        account = null
        refreshLoginUi()
        if (isFinishing || isDestroyed) return
        android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.sign_in_expired_title, failed.label))
            .setMessage(getString(R.string.sign_in_expired_message, failed.label))
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private enum class ConflictChoice { KEEP_LOCAL, KEEP_REMOTE, CANCEL }

    /**
     * Conflict resolver shown when local and cloud have diverged since
     * the last sync (one side is strictly newer than the other). Offers
     * a clear three-way choice instead of an ambiguous "overwrite?":
     *
     *   Keep local  → upload this device's saves, replacing the cloud.
     *   Keep remote → download the cloud saves, replacing this device.
     *   Cancel      → do nothing.
     *
     * Both directions are all-or-nothing — the winning side replaces the
     * other for the whole save set, never a per-slot mix. [newerSide] is
     * context for the message only ("the cloud copy is newer", etc.); the
     * choice itself is symmetric regardless of which button (Push or
     * Pull) opened the flow.
     */
    private suspend fun confirmConflictResolution(
        conflictFiles: List<String>,
        newerSide: String,
    ): ConflictChoice = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        fun finish(choice: ConflictChoice) {
            if (cont.isActive) cont.resumeWith(Result.success(choice))
        }
        val count = conflictFiles.size
        val side = if (newerSide == "local") "本机" else "云端"
        val msg = buildString {
            append("本机与云端的存档在最近一次同步后都发生了变化（$side 一侧较新）。\n\n")
            append("冲突文件：\n")
            for (name in conflictFiles.take(8)) append("• ").append(name).append('\n')
            if (count > 8) append("…以及另外 ").append(count - 8).append(" 个文件\n")
            append("\n保留本地：上传本机存档并覆盖云端。\n")
            append("保留云端：下载云端存档并覆盖本机。")
        }
        android.app.AlertDialog.Builder(this@LauncherActivity)
            .setTitle("存档冲突")
            .setMessage(msg)
            .setPositiveButton("保留本地") { _, _ -> finish(ConflictChoice.KEEP_LOCAL) }
            .setNegativeButton("保留云端") { _, _ -> finish(ConflictChoice.KEEP_REMOTE) }
            .setNeutralButton("取消") { _, _ -> finish(ConflictChoice.CANCEL) }
            .setOnCancelListener { finish(ConflictChoice.CANCEL) }
            .show()
    }

    /**
     * Forced full pull (no prompt): the user chose "keep remote", so
     * download the entire cloud set, clobbering local — including files
     * where local was newer. Re-analyses from scratch because the
     * originating flow may have been a push, which has no pull picture.
     */
    private suspend fun pullCloudOverLocal(c: CloudAccount) {
        val analysis = CloudSync.analyzePull(this@LauncherActivity, c)
        val items = analysis.toDownload + analysis.conflicts
        if (items.isEmpty()) {
            LauncherLog.log("Keep remote: nothing on cloud to pull")
            return
        }
        CloudSync.pullItems(this@LauncherActivity, c, items).collect { }
    }

    /**
     * Forced full push (no prompt): the user chose "keep local", so
     * upload the entire local set, clobbering cloud — including files
     * where cloud was newer. Re-analyses from scratch because the
     * originating flow may have been a pull, which has no push picture.
     */
    private suspend fun pushLocalOverCloud(c: CloudAccount) {
        val analysis = CloudSync.analyzePush(this@LauncherActivity, c)
        if (analysis.all.isEmpty() && analysis.toDelete.isEmpty()) {
            LauncherLog.log("Keep local: nothing local to push")
            return
        }
        CloudSync.pushItems(this@LauncherActivity, c, analysis.all, toDelete = analysis.toDelete).collect { }
        showCloudUploadSuccess()
    }

    // ── Settings ───────────────────────────────────────────────────────

    private fun onSettingsClicked() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    // ── Cloud-job scheduling ───────────────────────────────────────────

    /**
     * Schedules [block] as the sole in-flight cloud job. If one is
     * already running we no-op (and log) — overlapping logins on the
     * same Steam account either race for the same CM session or
     * trip Steam's "another client signed in" guard. We also
     * disable the action buttons (Pull, Push, AND Launch) while a
     * job runs so the UI matches the underlying state — in
     * particular, auto-pull at startup needs to finish before the
     * user can launch the game, or the player gets dropped into a
     * still-stale local save.
     */
    /**
     * Runs one cloud operation, with the arrow on its button replaced by a
     * spinner for the duration.
     *
     * Both operations funnel through here, so the spinner has to be told which
     * button it belongs to. The label stays put and only the arrow is swapped:
     * a button whose text changes to "Downloading..." moves its own edges
     * about, and the pair is sized to sit on one row.
     */
    private fun runCloudJob(
        spinner: ProgressBar? = null,
        button: Button? = null,
        busyLabel: Int = 0,
        block: suspend () -> Unit,
    ) {
        if (cloudJob?.isActive == true) {
            LauncherLog.log("Cloud op already running — skipping")
            return
        }
        btnPull.isEnabled = false
        btnPush.isEnabled = false
        btnExport.isEnabled = false
        btnImport.isEnabled = false
        btnLaunch.isEnabled = false
        spinner?.visibility = View.VISIBLE
        if (busyLabel != 0) button?.text = getString(busyLabel)
        cloudJob = uiScope.launch {
            try {
                block()
            } finally {
                spinner?.visibility = View.GONE
                // Both, unconditionally: cheaper than remembering which one
                // was changed, and correct if a future caller changes both.
                btnPull.text = getString(R.string.action_pull_saves)
                btnPush.text = getString(R.string.action_push_saves)
                btnExport.isEnabled = true
                btnImport.isEnabled = true
                btnLaunch.isEnabled = true
                if (account != null) {
                    btnPull.isEnabled = true
                    btnPush.isEnabled = true
                }
            }
        }
    }

    // ── Launch the game ────────────────────────────────────────────────

    private val buildSignature: String get() = BuildInstallation.signature(assets, UnityFetcher.buildKey(this))

    /** Starts the prebuilt game through our direct Android host. */
    private fun launchHkDirect() {
        try {
            settings.exportForGame(this)
            returningFromGame = true
            startActivity(
                Intent().setClassName(packageName, "dev.silksong.shell.GameActivity")
                    .putExtra("hk_auto_start", true),
            )
        } catch (t: Throwable) {
            returningFromGame = false
            LauncherLog.log("Failed to launch Hollow Knight: ${t.message}")
        }
    }

    private fun onLaunchClicked() {
        // Once the OBB exists, start the prebuilt Dual Souls game directly and
        // skip its Hub. Without one, the front-end build screen prepares it
        // from the Steam files instead of opening the Hub.
        if (!HkGameDataBuilder.hasObb(this)) {
            // Three states behind the one Start button: build-ready data,
            // source files that only need the OBB, and a first run that still
            // needs the Steam download page.
            val destination = if (HkGameDataBuilder.findGameFolder(this) != null) {
                HkCompileActivity::class.java
            } else {
                SetupActivity::class.java
            }
            startActivity(Intent(this, destination))
            return
        }
        // With auto-pull on, a cloud save from the PC may be newer than the
        // last local one. Pull it (with the existing conflict prompt) before
        // the game takes the save directory; a cancelled conflict aborts the
        // launch. Then start the prebuilt game directly, skipping its Hub.
        val c = account
        if (c !is CloudAccount.Steam || !settings.autoPull) {
            launchHkDirect()
            return
        }
        runCloudJob(spinPull, btnPull, R.string.action_pull_saves_busy) {
            LauncherLog.log("Pre-launch sync: pulling latest cloud saves…")
            if (pullFlow(c, source = "pre-launch")) {
                launchHkDirect()
            } else {
                LauncherLog.log("Launch aborted — unresolved save conflict")
            }
        }
        return
        // Kept for reference until the launcher-specific backend UI is finished.
        if (!ensureBuildReady()) return
        // Before anything else, because it is the one thing here that changes
        // what the player is about to run rather than what it will read.
        if (modsNeedBuilding()) {
            askAboutMods()
            return
        }
        continueLaunch()
    }

    /**
     * Whether the mods folder has moved on from the build that exists.
     *
     * Only the folder's contents, never the switches: turning a mod on or off
     * is applied at startup by the gate the weaver wove around it, so it is
     * already true of the build sitting on disk. Asking about that would be
     * offering a twenty-minute rebuild for something that has already
     * happened.
     */
    private fun modsNeedBuilding(): Boolean = try {
        val out = Il2cppConverter.rootFor(this)
        Mods.isStale(Mods.dir(this), out, assets)
    } catch (t: Throwable) {
        // A folder that cannot be read is not a reason to refuse to play.
        LauncherLog.log("Could not check the mods folder: $t")
        false
    }

    /**
     * The offer, not the decision.
     *
     * "No" launches: a build is twenty minutes and somebody who has just sat
     * down to play has every right to leave a newly dropped mod until later.
     * The mod is simply not in the game until they say yes, which is what the
     * dialog says rather than implies.
     */
    private fun askAboutMods() {
        val mods = Mods.dir(this)
        val found = try { Mods.all(mods).size } catch (t: Throwable) { 0 }
        android.app.AlertDialog.Builder(this)
            .setTitle("检测到模组变化")
            .setMessage(
                "自上次构建游戏以来，模组文件夹里有内容被添加、替换或删除。\n\n" +
                    "模组会被编译进游戏，所以应用这些变化需要重新构建。重建需要几分钟，" +
                    "比首次构建短，因为只会重新编译真正有变化的部分。\n\n" +
                    "现在重建，还是先玩现有版本？",
            )
            .setPositiveButton("重新构建") { _, _ ->
                startActivity(
                    Intent(this, SetupActivity::class.java)
                        .putExtra(SetupActivity.EXTRA_REBUILD, true),
                )
                finish()
            }
            .setNegativeButton("仍然游玩") { _, _ -> continueLaunch() }
            .setCancelable(true)
            .show()
    }

    /**
     * Launch button handler. Steam-style: if auto-pull is on and we're
     * logged in, sync the latest cloud saves DOWN first (resolving any
     * conflict via the dialog), then launch — so the player always
     * starts on the freshest save. Cancelling the conflict aborts the
     * launch. With auto-pull off or not logged in, we launch straight
     * away.
     */
    private fun continueLaunch() {
        val c = account
        if (c == null || !settings.autoPull) {
            launchGame()
            return
        }
        runCloudJob(spinPull, btnPull, R.string.action_pull_saves_busy) {
            LauncherLog.log("Pre-launch sync: pulling latest cloud saves…")
            if (pullFlow(c, source = "pre-launch")) {
                launchGame()
            } else {
                LauncherLog.log("Launch aborted — unresolved save conflict")
            }
        }
    }

    private fun launchGame() {
        // The content is not part of the build: it is the depot's own bundle
        // tree, read through <files>/aa every time the game runs, and the
        // catalog can point nowhere else. So a depot that has gone is checked
        // for here rather than being discovered by the engine as an empty
        // world, and the link is remade in case the depot moved.
        val depot = DepotLocation.resolve(this)?.takeIf { PlayerImage.depotData(it) != null }
        if (depot == null) {
            LauncherLog.log("Launch aborted: the game's files are not on this device")
            missingGameFiles()
            return
        }
        runCatching { DepotLocation.relink(this, depot) }
            .onFailure { LauncherLog.log("could not relink the content", it) }

        // The game's process has to be able to load its own activity, and
        // GameActivity's superclass comes from a dex this app builds on the
        // device rather than from anything in the APK. When that dex is not
        // loadable the process dies before onCreate -- before the game has
        // started any of its own logging -- so the failure looks like the
        // game "just not opening" and leaves nothing behind. Asked here,
        // where it can still be fixed, rather than discovered over there,
        // where it cannot. See UnityDex.repair and issue #24.
        if (!UnityDex.playerClassesUsable(this)) {
            repairPlayerClasses()
            return
        }
        startGameActivity()
    }

    /**
     * Starts the game, with the checks already made.
     *
     * Separate from [launchGame] on purpose, and the separation is load
     * bearing: the repair below finishes by starting the game, and if it went
     * back through the check it would find it still failing -- a process that
     * grafted a bad jar at startup stays that way -- and repair again, and
     * again. That is not hypothetical; it is what the first version of this
     * did, several times a second, deleting and re-dexing the jar each time.
     */
    private fun startGameActivity() {
        // Also covers returns from asynchronous cloud sync and dex repair.
        if (!ensureBuildReady()) return
        try {
            LauncherLog.log("Launching $UNITY_ACTIVITY_CLASS")
            // No FLAG_ACTIVITY_NEW_TASK / CLEAR_TASK and no finish()
            // here — we want Unity's activity ON TOP of ours in the
            // same task so the system back stack returns to us on
            // exit. Our `:launcher` process keeps us alive even
            // when Unity calls System.exit(0) on quit, so the
            // returning activity transition is just an OS-driven
            // resume of the still-living launcher.
            val intent = Intent().apply {
                setClassName(packageName, UNITY_ACTIVITY_CLASS)
            }
            // Written here rather than when the user changes a setting: this
            // is the moment the game will read them, so it is the moment they
            // cannot be stale.
            settings.exportForGame(this)
            // Same reason, and the more important one: this is the last moment
            // before the engine owns the save directory. See SaveDir -- the
            // game promotes a stranded save temp over the real save without
            // saying so, and clearing them is only possible from out here.
            SaveDir.prepare(this)
            returningFromGame = true
            startActivity(intent)
        } catch (t: Throwable) {
            returningFromGame = false
            LauncherLog.log("Failed to launch game: ${t.message}")
        }
    }

    private fun ensureBuildReady(): Boolean {
        val ready = try {
            BuildInstallation.isReady(File(filesDir, "pkg"), buildSignature)
        } catch (e: java.io.IOException) {
            LauncherLog.log("Could not check the installed build", e)
            false
        }
        if (ready) return true
        LauncherLog.log("Launch held: the game installation is incomplete or out of date")
        // An install that reads its game from a folder the user chose is
        // copied into the app on this rebuild, and that needs room it may
        // not have. Said here, where the rebuild is agreed to.
        val copying = DepotLocation.resolve(this)?.let { DepotCopy.isNeeded(this, it) } == true
        android.app.AlertDialog.Builder(this)
            .setTitle("需要重新构建游戏")
            .setMessage(
                "上一次构建没有完成，或者已安装的游戏需要随本应用更新。\n\n" +
                    "继续构建后才能游玩。已经完成的转换和编译工作会被复用，游戏文件和存档都会保留。" +
                    if (copying) {
                        "\n\n本次重建还会把游戏文件复制进应用内，需要约 8 GB 可用空间。" +
                            "原来选择的文件夹不会改动，复制完成后可以删除它。"
                    } else "",
            )
            .setPositiveButton("继续构建") { _, _ ->
                startActivity(
                    Intent(this, SetupActivity::class.java)
                        .putExtra(SetupActivity.EXTRA_REBUILD, true),
                )
                finish()
            }
            // Here as well as on the setup screen, because "Resume build"
            // starts the port at once and that screen hides its own button
            // while one runs. An app update is what usually brings this
            // prompt up, and new game files often arrive at the same time.
            .setNeutralButton("更改游戏文件") { _, _ ->
                startActivity(
                    Intent(this, SetupActivity::class.java)
                        .putExtra(SetupActivity.EXTRA_CHOOSE_SOURCE, true),
                )
                finish()
            }
            .setNegativeButton("暂不", null)
            .show()
        return false
    }

    /**
     * Rebuilds the player classes, then launches -- or says why it cannot.
     *
     * A second or two, off the main thread because it dexes, with the launch
     * button held so it cannot be pressed into a second attempt on top of
     * this one. Silent when it works: this is a repair the user did not ask
     * for and does not need to know the details of, and the log has them.
     */
    private fun repairPlayerClasses() {
        if (repairAttempted) {
            // Once per visit to this screen. Dexing the same jar a third time
            // will not help, and a repair allowed to retry itself is a loop
            // waiting for a reason to happen.
            playerClassesBroken("无法重新生成游戏运行所需的 Java 类。")
            return
        }
        repairAttempted = true
        LauncherLog.log("Launch held: the player classes are not loadable")
        btnLaunch.isEnabled = false
        uiScope.launch {
            val problem = withContext(Dispatchers.IO) {
                UnityDex.repair(this@LauncherActivity)
            }
            btnLaunch.isEnabled = true
            if (problem == null) {
                // Straight to the start, NOT back through launchGame: see
                // startGameActivity for why re-checking here loops.
                startGameActivity()
            } else {
                playerClassesBroken(problem)
            }
        }
    }

    /**
     * The game cannot be started and rebuilding its classes did not help.
     *
     * A dialog rather than a log line for the same reason as
     * [missingGameFiles]: from the outside this is the app declining to open
     * the game with no explanation. Offering the reset is offering the thing
     * that used to be the only known cure -- and saying what it costs, since
     * the depot and the saves are not part of it.
     */
    private fun playerClassesBroken(problem: String) {
        android.app.AlertDialog.Builder(this)
            .setTitle("无法启动游戏")
            .setMessage(
                "$problem\n\n" +
                    "引擎的 Java 类是在本机生成的，没有它们游戏无法打开。重置构建会重新生成它们。" +
                    "游戏文件和你的存档不受影响。",
            )
            .setPositiveButton("重置构建") { _, _ ->
                startActivity(
                    Intent(this, SetupActivity::class.java)
                        .putExtra(SetupActivity.EXTRA_RESET, true),
                )
                finish()
            }
            .setNegativeButton("暂不", null)
            .show()
    }

    /**
     * The depot has gone since the game was built.
     *
     * Worth a dialog rather than a log line, because from the outside this
     * looks like the app breaking on its own. The content is not part of the
     * build -- it is several gigabytes, read from the app's own storage or, on
     * an install from before the game was copied there, from the folder the
     * user chose -- so losing it takes the game with it, and nothing about the
     * built engine says so.
     *
     * Nothing else is lost, and saying that matters: the toolchain, the engine
     * and the compiled objects are all still there, so supplying the files
     * again costs a rebuild and not the downloads of the first run.
     */
    private fun missingGameFiles() {
        android.app.AlertDialog.Builder(this)
            .setTitle("游戏文件缺失")
            .setMessage(
                "空洞骑士每次启动都会从游戏文件中读取内容，而这些文件已经不在本机上，所以游戏无法启动。\n\n" +
                    "请重新从 Steam 下载游戏文件，或选择一个包含这些文件的文件夹。工具和引擎仍然保留，" +
                    "所以不会像第一次那样久。",
            )
            .setPositiveButton("选择游戏文件") { _, _ ->
                startActivity(Intent(this, SetupActivity::class.java))
                finish()
            }
            .setNegativeButton("暂不", null)
            .show()
    }
}
