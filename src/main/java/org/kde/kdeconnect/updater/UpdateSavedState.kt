/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import android.os.Bundle

internal fun UpdateFlow.toSavedState(): Bundle = Bundle().apply {
    available?.let { release ->
        putString("version", release.version)
        putLong("size", release.size)
        putString("sha256", release.sha256)
        putString("consent", consent.name)
    }
}

internal fun restoreUpdateFlow(bundle: Bundle?, currentVersion: String): UpdateFlow {
    val version = bundle?.getString("version") ?: return UpdateFlow()
    val release = ReleasePolicy.fromSavedState(version, currentVersion, bundle.getLong("size"), bundle.getString("sha256"))
        ?: return UpdateFlow()
    val consent = InstallConsent.entries.firstOrNull { it.name == bundle.getString("consent") } ?: InstallConsent.NONE
    return UpdateFlow(release, consent)
}
