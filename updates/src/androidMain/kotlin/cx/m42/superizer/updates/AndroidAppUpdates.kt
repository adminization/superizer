package cx.m42.superizer.updates

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Self-update from GitHub Releases on Android, outside any store: check → «Update» → download,
 * verify (size, SHA-256, package, versionCode, the same signing key as the installed app) →
 * [PackageInstaller]. Android shows its own confirmation unless it lets an app update itself
 * silently (Android 12+, once the app has installed itself before).
 *
 * One per process — [get] — because an install's result arrives in a receiver, possibly with no
 * screen up. The host's manifest (its non-store build only) must declare
 * `REQUEST_INSTALL_PACKAGES`, [InstallResultReceiver] and [UpdatedReceiver]; this library declares
 * none of them, or every variant of every host would carry them into Play.
 */
public class AndroidAppUpdates private constructor(
    private val context: Context,
    override val source: GithubReleases,
) : AppUpdates {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val preferences = context.getSharedPreferences(PREFERENCES, 0)
    private var job: Job? = null
    private var resumeAfterPermission = false

    override var available: AvailableUpdate? by mutableStateOf(null); private set
    override var busy: AppUpdates.Busy? by mutableStateOf(null); private set
    override var progress: Float by mutableFloatStateOf(0f); private set
    override var message: UpdateMessage? by mutableStateOf(null); private set
    override var prompt: Boolean by mutableStateOf(false); private set
    override var lastChecked: Long by mutableLongStateOf(preferences.getLong("checkedAt", 0)); private set
    override val installedVersionCode: Int = installedCode(context)

    override fun onForeground() {
        InstallStatus.take()?.let { said ->
            message = said
            if (busy == AppUpdates.Busy.Installing) busy = null
        }
        if (resumeAfterPermission && canInstall()) {
            resumeAfterPermission = false
            install()
            return
        }
        if (System.currentTimeMillis() - lastChecked > CHECK_INTERVAL_MS) check(manual = false)
    }

    override fun check(manual: Boolean) {
        if (busy != null) return
        busy = AppUpdates.Busy.Checking
        if (manual) message = null
        job = scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { fetchUpdate() } }
            busy = null
            lastChecked = System.currentTimeMillis()
            preferences.edit().putLong("checkedAt", lastChecked).apply()
            result.onSuccess { update ->
                available = update
                when {
                    update == null -> if (manual) message = UpdateMessage.UpToDate
                    manual || preferences.getInt("dismissed", 0) != update.versionCode -> prompt = true
                }
            }.onFailure { if (manual) message = UpdateMessage.CheckFailed(reasonOf(it)) }
        }
    }

    override fun later() {
        prompt = false
        available?.let { preferences.edit().putInt("dismissed", it.versionCode).apply() }
    }

    override fun cancel() {
        job?.cancel()
        job = null
        if (busy != AppUpdates.Busy.Installing) busy = null
    }

    override fun install() {
        val update = available ?: return
        if (busy != null) return
        prompt = false
        message = null
        val installed = installedSigner()
        if (update.manifest.signer.isNotBlank() && installed != null && update.manifest.signer != installed) {
            message = UpdateMessage.OtherKey
            return
        }
        if (!canInstall()) {
            resumeAfterPermission = true
            message = UpdateMessage.AllowInstall
            val opened = runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            if (opened.isFailure) message = UpdateMessage.AllowInstallManual
            return
        }
        busy = AppUpdates.Busy.Downloading
        progress = 0f
        job = scope.launch {
            val result = runCatching {
                val apk = withContext(Dispatchers.IO) { download(update) }
                withContext(Dispatchers.IO) { verify(apk, update) }
                busy = AppUpdates.Busy.Installing
                withContext(Dispatchers.IO) { commit(apk, update) }
            }
            result.onFailure {
                busy = null
                if (it !is CancellationException) message = UpdateMessage.Failed(reasonOf(it))
            }
        }
    }

    override fun openReleases() {
        val url = available?.release?.pageUrl?.takeIf { it.isNotBlank() } ?: source.releasesPage
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    override fun languageChanged(langTag: String) {
        if (preferences.getString("lang", null) != langTag) preferences.edit().putString("lang", langTag).apply()
    }

    private fun canInstall() = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    private fun reasonOf(error: Throwable) = error.message ?: error.javaClass.simpleName

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Superizer-Updates/${context.packageName}/$installedVersionCode")
            setRequestProperty("Accept", if (url.startsWith("https://api.github.com/")) "application/vnd.github+json" else "*/*")
        }

    private fun get(url: String, limit: Int): String {
        val connection = open(url)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("GitHub HTTP $code")
            return connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > limit) throw IllegalStateException("response too large")
                }
                out.toByteArray().decodeToString()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun fetchUpdate(): AvailableUpdate? {
        val release = source.newestRelease(get(source.releasesUrl, 16 shl 20)) ?: return null
        val manifest = GithubReleases.manifest(get(release.manifestUrl, 64 shl 10))
        return source.offer(release, manifest, installedVersionCode, Build.VERSION.SDK_INT)
    }

    private suspend fun download(update: AvailableUpdate): File {
        val dir = File(context.cacheDir, "superizer-updates").apply { mkdirs() }
        val name = "${update.versionCode}.apk"
        dir.listFiles()?.filter { it.name != name }?.forEach { it.delete() }
        val target = File(dir, name)
        if (target.length() == update.manifest.size && sha256(target) == update.manifest.sha256) {
            withContext(Dispatchers.Main) { progress = 1f }
            return target
        }
        val partial = File(dir, "${update.versionCode}.part")
        val connection = open(update.apkUrl)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("APK HTTP $code")
            val total = update.manifest.size
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = -1
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (done > total) throw IllegalStateException("APK larger than update.json says")
                        val percent = (done * 100 / total).toInt()
                        if (percent != shown) {
                            shown = percent
                            withContext(Dispatchers.Main) { progress = percent / 100f }
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        if (!partial.renameTo(target)) throw IllegalStateException("could not store the APK")
        return target
    }

    private fun verify(apk: File, update: AvailableUpdate) {
        if (apk.length() != update.manifest.size) { apk.delete(); throw IllegalStateException("APK size mismatch") }
        if (sha256(apk) != update.manifest.sha256) { apk.delete(); throw IllegalStateException("APK checksum mismatch") }
        val info = archiveInfo(apk) ?: throw IllegalStateException("Android could not read the APK")
        if (info.packageName != context.packageName) throw IllegalStateException("APK of another app (${info.packageName})")
        val code = versionCodeOf(info)
        if (code != update.versionCode.toLong()) throw IllegalStateException("APK is build $code, not ${update.versionCode}")
        val signer = signers(info)
        val installed = installedSigner()
        if (signer != null && installed != null && signer != installed) throw IllegalStateException("APK signed with another key")
    }

    private fun commit(apk: File, update: AvailableUpdate) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("update.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                val callback = Intent(context, InstallResultReceiver::class.java)
                    .setPackage(context.packageName)
                    .putExtra(EXTRA_VERSION, update.versionCode)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getBroadcast(context, sessionId, callback, flags).intentSender)
            }
        } catch (error: Throwable) {
            runCatching { installer.abandonSession(sessionId) }
            throw error
        }
    }

    private fun archiveInfo(apk: File): PackageInfo? {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)?.takeIf { it.signingInfo != null }
                ?: @Suppress("DEPRECATION") pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES)
        } else {
            @Suppress("DEPRECATION") pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES)
        }
    }

    /** SHA-256 of the installed app's signing certificate (lowercase hex), null if unknown. */
    private fun installedSigner(): String? = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            @Suppress("DEPRECATION") pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        signers(info)
    }.getOrNull()

    private fun signers(info: PackageInfo): String? {
        val certs = if (Build.VERSION.SDK_INT >= 28 && info.signingInfo != null) {
            val signing = info.signingInfo!!
            if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory?.takeLast(1)?.toTypedArray()
        } else {
            @Suppress("DEPRECATION") info.signatures
        }
        val list = certs?.map { GithubReleases.hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }?.sorted()
        return list?.takeIf { it.isNotEmpty() }?.joinToString(",")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return GithubReleases.hex(digest.digest())
    }

    /** What the installer said while no screen was up; taken by the next [onForeground]. */
    internal object InstallStatus {
        @Volatile private var pending: UpdateMessage? = null
        fun put(message: UpdateMessage) { pending = message }
        fun take(): UpdateMessage? = pending.also { pending = null }
    }

    public companion object {
        public const val CHECK_INTERVAL_MS: Long = 6L * 60 * 60 * 1000
        internal const val EXTRA_VERSION = "cx.m42.superizer.updates.version"
        internal const val CHANNEL = "superizer-updates"
        internal const val PREFERENCES = "superizer-updates"

        @Volatile private var instance: AndroidAppUpdates? = null

        /**
         * The process's one instance. The first call fixes the [source]; a later call naming a
         * different one is a programming error and throws rather than quietly checking the wrong repository.
         */
        public fun get(context: Context, source: GithubReleases): AndroidAppUpdates {
            val existing = instance ?: synchronized(this) {
                instance ?: AndroidAppUpdates(context.applicationContext, source).also { instance = it }
            }
            check(existing.source.repository == source.repository && existing.source.tagPrefix == source.tagPrefix) {
                "AndroidAppUpdates already reads ${existing.source.repository}"
            }
            return existing
        }

        internal fun installedCode(context: Context): Int = runCatching {
            versionCodeOf(context.packageManager.getPackageInfo(context.packageName, 0)).toInt()
        }.getOrDefault(0)

        private fun versionCodeOf(info: PackageInfo): Long =
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()

        internal fun words(context: Context): UpdateStrings =
            updateStringsFor(context.getSharedPreferences(PREFERENCES, 0).getString("lang", null) ?: "en")
    }
}

/** The PackageInstaller session's answer: Android's confirmation screen, or why it refused. */
public class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm == null) {
                    AndroidAppUpdates.InstallStatus.put(UpdateMessage.Failed("no confirmation screen"))
                } else {
                    runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { AndroidAppUpdates.InstallStatus.put(UpdateMessage.Failed(it.message ?: "confirmation")) }
                }
            }
            // This process is about to be replaced; UpdatedReceiver greets the new one.
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> AndroidAppUpdates.InstallStatus.put(UpdateMessage.Cancelled)
            else -> AndroidAppUpdates.InstallStatus.put(
                UpdateMessage.Failed("$status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()}".trim()),
            )
        }
    }
}

/** The update killed the process; one notification brings the person back with a tap. */
public class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        val words = AndroidAppUpdates.words(context)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(AndroidAppUpdates.CHANNEL, words.channel, NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            context, 0, launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, AndroidAppUpdates.CHANNEL)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(context)
        }
        val label = context.applicationInfo.loadLabel(context.packageManager)
        val notification = builder
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("$label · ${words.updated(AndroidAppUpdates.installedCode(context))}")
            .setContentText(words.updatedHint)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private companion object {
        const val NOTIFICATION_ID = 47_11 // arbitrary, stable
    }
}
