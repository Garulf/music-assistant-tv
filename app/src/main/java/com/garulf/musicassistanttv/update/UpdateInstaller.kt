package com.garulf.musicassistanttv.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest
import okio.ByteString.Companion.toByteString

internal data class PackageIdentity(
    val name: String,
    val version: String?,
    val code: Long,
    val signers: Set<String>,
) {
    fun verifyUpdate(candidate: PackageIdentity, release: Release) {
        if (name != candidate.name || candidate.version != release.version ||
            candidate.code != release.code || candidate.code <= code
        ) throw UpdateFailure("The download does not match the expected app and version.")
        if (signers.isEmpty() || signers != candidate.signers) {
            throw UpdateFailure("The update is signed with a different key. Installation blocked.")
        }
    }
}

internal class UpdateInstaller(private val app: Context) {
    private val packages = app.packageManager
    @Suppress("DEPRECATION")
    private val flags = if (Build.VERSION.SDK_INT >= 28) {
        PackageManager.GET_SIGNING_CERTIFICATES
    } else PackageManager.GET_SIGNATURES

    val installed = packages.getPackageInfo(app.packageName, flags).identity()

    fun verify(file: File, release: Release) {
        val archive = packages.getPackageArchiveInfo(file.path, flags)
            ?: throw UpdateFailure("Android could not verify this APK.")
        if ((archive.applicationInfo?.minSdkVersion ?: 0) > Build.VERSION.SDK_INT) {
            throw UpdateFailure("This update needs a newer version of Android TV.")
        }
        installed.verifyUpdate(archive.identity(), release)
    }

    fun installIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(app, app.packageName + ".updates", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.identity(): PackageIdentity {
        val certificates = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
        val fingerprints = certificates.orEmpty().mapTo(mutableSetOf()) {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toByteString().hex()
        }
        return PackageIdentity(packageName, versionName, PackageInfoCompat.getLongVersionCode(this), fingerprints)
    }
}
