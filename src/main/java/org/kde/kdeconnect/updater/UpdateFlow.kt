/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

internal enum class InstallConsent { NONE, WAITING_FOR_PERMISSION, GRANTED }

internal class UpdateFlow(
    var available: UpdateRelease? = null,
    var consent: InstallConsent = InstallConsent.NONE,
) {
    fun found(release: UpdateRelease) {
        available = release
        consent = InstallConsent.NONE
    }

    fun clear() {
        available = null
        consent = InstallConsent.NONE
    }

    fun waitForPermission() {
        check(available != null)
        consent = InstallConsent.WAITING_FOR_PERMISSION
    }

    fun permissionReturned(allowed: Boolean): Boolean {
        if (consent != InstallConsent.WAITING_FOR_PERMISSION || available == null) return false
        consent = if (allowed) InstallConsent.GRANTED else InstallConsent.NONE
        return true
    }

    fun takeApprovedDownload(): UpdateRelease? {
        if (consent != InstallConsent.GRANTED) return null
        consent = InstallConsent.NONE
        return available
    }
}

internal data class UpdateCheckTiming(val dailyCheck: Long = 0, val failedCheck: Long = 0) {
    fun due(now: Long): Boolean =
        isAutomaticCheckDue(now, dailyCheck) &&
            (failedCheck <= 0 || failedCheck > now || now - failedCheck >= RETRY_INTERVAL_MS)

    fun upToDateOrDeferred(now: Long) = UpdateCheckTiming(dailyCheck = now)
    fun failed(now: Long) = copy(failedCheck = now)

    companion object {
        const val RETRY_INTERVAL_MS = 15 * 60 * 1000L
    }
}
