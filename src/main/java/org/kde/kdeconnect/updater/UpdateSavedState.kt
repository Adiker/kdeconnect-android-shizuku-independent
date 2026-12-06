/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.updater

import android.content.SharedPreferences
import android.os.Bundle
import androidx.core.content.edit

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

// The offer can survive a cold restart. Permission and download consent only
// survive Android's recreation of the same task (via its saved state).
internal class UpdateOfferStore(private val preferences: SharedPreferences) {
    fun read(currentVersion: String): UpdateRelease? {
        val version = preferences.getString(VERSION, null) ?: return null
        return ReleasePolicy.fromSavedState(version, currentVersion, preferences.getLong(SIZE, 0), preferences.getString(SHA, null))
    }

    fun write(release: UpdateRelease?) = preferences.edit {
        if (release == null) {
            remove(VERSION)
            remove(SIZE)
            remove(SHA)
        } else {
            putString(VERSION, release.version)
            putLong(SIZE, release.size)
            putString(SHA, release.sha256)
        }
    }

    private companion object {
        const val VERSION = "github_update_offer_version"
        const val SIZE = "github_update_offer_size"
        const val SHA = "github_update_offer_sha256"
    }
}
