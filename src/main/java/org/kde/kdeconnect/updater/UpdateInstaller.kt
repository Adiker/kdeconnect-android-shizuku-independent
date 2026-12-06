/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object UpdateInstaller {
    private const val CACHE_SUBDIR = "app-updates"
    private const val RETENTION_MS = 24 * 60 * 60 * 1000L

    suspend fun prepare(context: Context, release: UpdateRelease): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, CACHE_SUBDIR)
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("Could not create update cache")
        directory.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - RETENTION_MS }
            ?.forEach { it.delete() }
        val apk = File.createTempFile("update-", ".apk", directory)
        var verified = false
        try {
            GitHubUpdates.download(release, apk)
            verifyArchive(context, apk, release.version)
            currentCoroutineContext().ensureActive()
            verified = true
            apk
        } finally {
            if (!verified) apk.delete()
        }
    }

    fun installIntent(context: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyArchive(context: Context, apk: File, expectedVersion: String) {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val installed = manager.getPackageInfo(context.packageName, flags)
        val candidate = manager.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw IOException("Invalid APK archive")
        if (!isAcceptedIdentity(installed.identity(), candidate.identity(), expectedVersion)) {
            throw IOException("APK package, version or signer does not match the update")
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.identity(): ApkIdentity<Signature> = ApkIdentity(
        packageName,
        versionName,
        PackageInfoCompat.getLongVersionCode(this),
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) signingInfo?.apkContentsSigners else signatures)
            ?.toSet().orEmpty(),
    )
}
