/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

private const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L

internal fun isAutomaticCheckDue(now: Long, lastCheck: Long): Boolean =
    lastCheck <= 0 || lastCheck > now || now - lastCheck >= CHECK_INTERVAL_MS

internal data class ApkIdentity<T>(
    val packageName: String,
    val versionName: String?,
    val versionCode: Long,
    val signers: Set<T>,
)

internal fun <T> apkIdentityRejection(
    installed: ApkIdentity<T>,
    candidate: ApkIdentity<T>,
    expectedVersion: String,
): UpdateRejection? = when {
    candidate.packageName != installed.packageName -> UpdateRejection.APK_PACKAGE
    candidate.versionName != expectedVersion -> UpdateRejection.APK_VERSION_NAME
    candidate.versionCode <= installed.versionCode -> UpdateRejection.APK_VERSION_CODE
    installed.signers.isEmpty() || installed.signers != candidate.signers -> UpdateRejection.APK_SIGNER
    else -> null
}
