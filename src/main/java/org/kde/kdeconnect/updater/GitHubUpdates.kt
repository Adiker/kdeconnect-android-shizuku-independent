/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.security.DigestOutputStream
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object GitHubUpdates {
    private val latestApi = URI("https://api.github.com/repos/$RELEASE_REPO/releases/latest")
    private const val MAX_METADATA_BYTES = 512L * 1024
    private const val MAX_REDIRECTS = 3

    suspend fun check(currentVersion: String): UpdateRelease? = withContext(Dispatchers.IO) {
        open(latestApi, allowAssetRedirects = false).useConnection { connection ->
            val bytes = ByteArrayOutputStream()
            connection.inputStream.use { copyBounded(it, bytes, MAX_METADATA_BYTES) }
            ReleasePolicy.select(bytes.toString(Charsets.UTF_8.name()), currentVersion)
        }
    }

    suspend fun download(release: UpdateRelease, destination: File) = withContext(Dispatchers.IO) {
        open(release.url, allowAssetRedirects = true).useConnection { connection ->
            connection.inputStream.use { input ->
                destination.outputStream().use { output -> copyVerifiedApk(release, input, output) }
            }
        }
    }

    private suspend fun open(start: URI, allowAssetRedirects: Boolean): HttpsURLConnection {
        var url = start
        repeat(MAX_REDIRECTS + 1) {
            currentCoroutineContext().ensureActive()
            val connection = url.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.setRequestProperty("User-Agent", "KDEConnect-Shizuku-Updater")
                connection.setRequestProperty("Accept-Encoding", "identity")
                if (!allowAssetRedirects) connection.setRequestProperty("Accept", "application/vnd.github+json")
                when (val status = connection.responseCode) {
                    200 -> return connection
                    301, 302, 303, 307, 308 -> {
                        if (!allowAssetRedirects) throw IOException("Unexpected GitHub API redirect")
                        url = assetRedirect(url, connection.getHeaderField("Location"))
                    }
                    else -> throw IOException("GitHub update request failed (HTTP $status)")
                }
            } catch (e: Exception) {
                connection.disconnect()
                throw e
            }
            connection.disconnect()
        }
        throw IOException("Too many release asset redirects")
    }
}

internal fun assetRedirect(from: URI, location: String?): URI {
    val target = try {
        from.resolve(location ?: throw IOException("Missing release asset redirect"))
    } catch (e: IllegalArgumentException) {
        throw IOException("Invalid release asset redirect", e)
    }
    if (target.scheme != "https" || target.rawUserInfo != null || target.port !in setOf(-1, 443) ||
        target.host !in setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com")
    ) throw IOException("Unexpected release asset redirect")
    return target
}

internal suspend fun copyVerifiedApk(release: UpdateRelease, input: InputStream, output: OutputStream) {
    val digest = MessageDigest.getInstance("SHA-256")
    val count = copyBounded(input, DigestOutputStream(output, digest), release.size, apk = true)
    val hex = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    if (count != release.size || hex != release.sha256) throw UpdateRejectedException(UpdateRejection.APK_INTEGRITY)
}

private suspend fun copyBounded(input: InputStream, output: OutputStream, limit: Long, apk: Boolean = false): Long {
    val coroutine = currentCoroutineContext()
    val buffer = ByteArray(32 * 1024)
    var total = 0L
    while (true) {
        coroutine.ensureActive()
        val count = input.read(buffer)
        if (count == -1) return total
        total += count
        if (total > limit) {
            if (apk) throw UpdateRejectedException(UpdateRejection.APK_INTEGRITY)
            throw IOException("Update metadata exceeded expected size")
        }
        output.write(buffer, 0, count)
    }
}

private inline fun <T> HttpsURLConnection.useConnection(block: (HttpsURLConnection) -> T): T =
    try {
        block(this)
    } finally {
        disconnect()
    }
