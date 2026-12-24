package kz.oyla.app.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kz.oyla.app.BuildConfig

/** What the server offers: written by deploy/scripts/publish-app.sh next to the APK. */
@Serializable
data class AppRelease(val versionCode: Long, val versionName: String, val file: String, val sha256: String) {
    /** A newer version, with a plain file name: the APK always comes from the same place as this description. */
    fun suits(current: Long) = versionCode > current && file.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]*\\.apk"))
}

data class UpdateState(
    val checking: Boolean = false,
    val checked: Boolean = false,
    val release: AppRelease? = null,
    /** 0…1 while the APK is on its way. */
    val progress: Float? = null,
    /** The APK is on the tablet, checked and ready to be installed. */
    val file: File? = null,
    val installing: Boolean = false,
    val error: String? = null
)

/** Finds a newer Oyla on our server, downloads it and hands it to Android, which asks before installing. */
object AppUpdater {
    private const val CheckAgainMs = 10 * 60_000L
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(UpdateState())
    val state = _state.asStateFlow()
    private var job: Job? = null
    private var lastCheck = 0L

    val enabled get() = BuildConfig.UPDATE_URL.isNotEmpty()

    /** Without [byHand] it is quiet: no connection is not something to tell a child. */
    fun check(context: Context, byHand: Boolean = false) {
        val now = System.currentTimeMillis()
        val state = _state.value
        if (!enabled || job?.isActive == true || state.installing || !byHand && (state.file != null || now - lastCheck < CheckAgainMs)) return
        lastCheck = now
        val app = context.applicationContext
        _state.update { it.copy(checking = true, error = null) }
        job = scope.launch {
            try {
                val folder = File(app.cacheDir, "updates").apply { mkdirs() }
                val release = json.decodeFromString<AppRelease>(open(URL(BuildConfig.UPDATE_URL)).inputStream.bufferedReader().use { it.readText() })
                    .takeIf { it.suits(BuildConfig.VERSION_CODE.toLong()) }
                // The version installed last time and half-loaded files are of no use any more.
                folder.listFiles()?.filter { it.name != release?.file }?.forEach { it.delete() }
                _state.value = UpdateState(checked = true, release = release)
                if (release != null) _state.value = UpdateState(checked = true, release = release, file = download(app, release, File(folder, release.file)))
            } catch (e: Exception) {
                lastCheck = 0
                _state.value = UpdateState(error = "Не получилось проверить обновления. Посмотрите, есть ли интернет.".takeIf { byHand })
            }
        }
    }

    private fun open(url: URL) = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 30_000; useCaches = false
        if (responseCode != 200) { disconnect(); throw IOException("HTTP $responseCode") }
    }

    private fun download(context: Context, release: AppRelease, target: File): File {
        if (!target.exists() || sha256(target) != release.sha256.lowercase()) {
            val part = File(target.path + ".part")
            val connection = open(URL(URL(BuildConfig.UPDATE_URL), release.file))
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n); done += n
                        if (total > 0) _state.update { it.copy(progress = (done.toFloat() / total).coerceAtMost(1f)) }
                    }
                }
            }
            if (sha256(part) != release.sha256.lowercase()) { part.delete(); throw IOException("The APK came damaged") }
            target.delete()
            if (!part.renameTo(target)) throw IOException("Cannot keep the APK")
        }
        // Android itself refuses an APK with another signature; another app or an older version is refused here.
        val info = context.packageManager.getPackageArchiveInfo(target.path, 0)
        if (info == null || info.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(info) <= BuildConfig.VERSION_CODE) {
            target.delete(); throw IOException("Not our APK")
        }
        return target
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun install(context: Context) {
        val file = _state.value.file ?: return
        if (_state.value.installing) return
        val app = context.applicationContext
        _state.update { it.copy(installing = true, error = null) }
        scope.launch {
            try {
                val installer = app.packageManager.packageInstaller
                installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(app.packageName); setSize(file.length()) }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite("oyla", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                    session.commit(PendingIntent.getBroadcast(app, id, Intent(app, UpdateReceiver::class.java), flags).intentSender)
                }
            } catch (e: Exception) {
                failed("Не получилось начать установку. Проверьте, есть ли на планшете свободное место.")
            }
        }
    }

    internal fun failed(message: String?) = _state.update { it.copy(installing = false, error = message) }
}

/** Android answers here: it either wants the adult's «Установить», or tells how it went. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // The window can be left without an answer, so the button has to work again, and not end in the settings left open last time.
                AppUpdater.failed(null)
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> AppUpdater.failed(null)
            PackageInstaller.STATUS_FAILURE_STORAGE -> AppUpdater.failed("Не хватает места на планшете")
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> AppUpdater.failed("Эта версия не ставится поверх прежней")
            else -> AppUpdater.failed("Обновление не установилось. Попробуйте ещё раз.")
        }
    }
}
