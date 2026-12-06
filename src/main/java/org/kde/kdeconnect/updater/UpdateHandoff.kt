/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal enum class UpdateRejection {
    APK_INTEGRITY, INVALID_ARCHIVE, APK_PACKAGE, APK_VERSION_NAME, APK_VERSION_CODE, APK_SIGNER,
}

internal class UpdateRejectedException(val reason: UpdateRejection) : IOException(reason.name)

internal suspend fun deliverVerifiedApk(
    file: File,
    dispatcher: CoroutineDispatcher,
    prepare: suspend () -> Unit,
    handoff: (File) -> Boolean,
) {
    var handedOff = false
    try {
        prepare()
        // Record the result in the receiving context, so cancellation on return
        // cannot remove a file whose URI the system installer already received.
        withContext(dispatcher) { handedOff = handoff(file) }
    } finally {
        if (!handedOff) file.delete()
    }
}
