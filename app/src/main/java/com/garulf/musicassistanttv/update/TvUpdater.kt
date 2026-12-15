package com.garulf.musicassistanttv.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.toByteString

data class UpdateState(
    val installed: String,
    val beta: Boolean,
    val version: String? = null,
    val notes: String = "",
    val checking: Boolean = false,
    val progress: Int? = null,
    val ready: Boolean = false,
    val error: String? = null,
    val checkedAt: Long? = null,
) {
    val busy get() = checking || progress != null
}

class TvUpdater internal constructor(
    context: Context,
    private val scope: CoroutineScope,
    private val feed: ReleaseFeed,
) {
    constructor(context: Context, scope: CoroutineScope) : this(context, scope, ReleaseFeed())

    private val app = context.applicationContext
    private val installer = UpdateInstaller(app)
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val cache = File(app.cacheDir, "updates")
    private var available: Release? = null
    private var prepared: Prepared? = null
    private val mutable = MutableStateFlow(
        UpdateState(
            installed = installer.installed.version.orEmpty(),
            beta = prefs.getBoolean("beta", false),
            checkedAt = prefs.getLong("checked", 0).takeIf {
                it > 0 && prefs.getLong("current", -1) == installer.installed.code
            }
        )
    )
    val state: StateFlow<UpdateState> = mutable.asStateFlow()

    fun setBeta(beta: Boolean) {
        val old = state.value
        if (old.busy || old.beta == beta) return
        prefs.edit().putBoolean("beta", beta).remove("checked").apply()
        available = null
        prepared = null
        mutable.value = UpdateState(old.installed, beta)
    }

    fun check(force: Boolean = true) {
        val old = state.value
        if (old.busy) return
        val recent = old.checkedAt?.let { System.currentTimeMillis() - it in 0L until 6 * 60 * 60 * 1000L }
        if (!force && (recent == true || old.ready)) return
        mutable.value = old.copy(checking = true, error = null)
        runUpdate {
            val latest = withContext(Dispatchers.IO) { feed.latest(old.beta) }
            available = latest.takeIf { it.code > installer.installed.code }
            prepared = prepared?.takeIf { it.release == available && it.file.isFile }
            val now = System.currentTimeMillis()
            // Persist only a successful no-update check. A pending release needs fresh metadata on launch.
            prefs.edit().putLong("current", installer.installed.code)
                .putLong("checked", if (available == null) now else 0).apply()
            mutable.value = UpdateState(
                old.installed, old.beta, available?.version, available?.notes.orEmpty(),
                ready = prepared != null, checkedAt = now,
            )
        }
    }

    fun download() {
        val release = available ?: return
        if (state.value.busy || state.value.ready) return
        mutable.update { it.copy(progress = 0, error = null) }
        runUpdate {
            prepared = withContext(Dispatchers.IO) {
                cache.mkdirs()
                if (cache.usableSpace < release.bytes) throw UpdateFailure("Free up space on this TV and try again.")
                val temp = File.createTempFile("download-", ".apk", cache)
                try {
                    val digest = feed.download(release, temp) { percent ->
                        ensureActive()
                        mutable.update { it.copy(progress = percent) }
                    }
                    installer.verify(temp, release)
                    val file = File(cache, "update.apk")
                    if (!temp.renameTo(file)) throw UpdateFailure("Cannot save this update on the TV.")
                    Prepared(release, file, digest)
                } finally {
                    temp.delete()
                }
            }
            mutable.update { it.copy(progress = null, ready = true) }
        }
    }

    fun canInstall() = app.packageManager.canRequestPackageInstalls()

    fun requestInstallAccess(activity: Activity) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.packageName))
        try {
            activity.startActivity(intent)
        } catch (_: RuntimeException) {
            mutable.update { it.copy(error = "Allow Music Assistant to install apps in Android TV settings.") }
        }
    }

    fun install(activity: Activity) {
        val update = prepared ?: return
        if (state.value.busy) return
        if (!canInstall()) return requestInstallAccess(activity)
        mutable.update { it.copy(progress = 100, error = null) }
        runUpdate {
            if (!withContext(Dispatchers.IO) { update.isIntact() }) {
                prepared = null
                mutable.update { it.copy(ready = false) }
                throw UpdateFailure("The saved APK is missing or has changed. Download it again.")
            }
            mutable.update { it.copy(progress = null) }
            if (!activity.isFinishing && !activity.isDestroyed) {
                try {
                    activity.startActivity(installer.installIntent(update.file))
                } catch (_: RuntimeException) {
                    throw UpdateFailure("Android TV could not open the package installer.")
                }
            }
        }
    }

    private fun runUpdate(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = when (e) {
                    is UpdateFailure -> e.message
                    is IOException -> "Could not fetch the update. Check your connection and try again."
                    else -> "Could not verify the release. Try again later."
                }
                mutable.update { it.copy(checking = false, progress = null, error = message) }
            }
        }
    }

    private data class Prepared(val release: Release, val file: File, val digest: String) {
        fun isIntact(): Boolean {
            if (file.length() != release.bytes) return false
            val sha = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    sha.update(buffer, 0, count)
                }
            }
            return sha.digest().toByteString().hex() == digest
        }
    }
}
