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

internal fun <T> isAcceptedIdentity(installed: ApkIdentity<T>, candidate: ApkIdentity<T>, expectedVersion: String): Boolean =
    candidate.packageName == installed.packageName &&
        candidate.versionName == expectedVersion &&
        candidate.versionCode > installed.versionCode &&
        installed.signers.isNotEmpty() &&
        installed.signers == candidate.signers
