/*
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.mpris

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.os.Build
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkConstructor
import io.mockk.unmockkObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.NetworkPacket
import org.kde.kdeconnect.plugins.systemvolume.SystemVolumePlugin
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSystemProperties

@RunWith(RobolectricTestRunner::class)
// Each property scenario needs its own Robolectric SDK sandbox because the detector caches its result.
@Config(application = Application::class, sdk = [37])
class MprisMediaSessionTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val session = MprisMediaSession.instance
    private val plugin = MprisPlugin()
    private val requests = mutableListOf<NetworkPacket>()
    private val metadata = slot<MediaMetadataCompat>()
    private val callback = slot<MediaSessionCompat.Callback>()
    private val playback = slot<PlaybackStateCompat>()

    @Before
    fun connect() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
        val device = mockk<Device> {
            every { deviceId } returns "pc"
            every { name } returns "Desktop"
            every { getPlugin(MprisPlugin::class.java) } returns plugin
            every { getPlugin(SystemVolumePlugin::class.java) } returns null
            every { sendPacket(capture(requests)) } returns Unit
        }
        val kde = KdeConnect().apply { devices["pc"] = device }
        mockkObject(KdeConnect.Companion)
        every { KdeConnect.getInstance() } returns kde

        // Robolectric's media controller does not mirror what the session publishes.
        mockkConstructor(MediaSessionCompat::class)
        every { anyConstructed<MediaSessionCompat>().setMetadata(capture(metadata)) } returns Unit
        every { anyConstructed<MediaSessionCompat>().setCallback(capture(callback), any()) } returns Unit
        every { anyConstructed<MediaSessionCompat>().setPlaybackState(capture(playback)) } returns Unit

        plugin.setContext(app, device)
        session.addDevice(app, plugin, "pc")
        plugin.onPacketReceived(NetworkPacket("kdeconnect.mpris").apply { this["playerList"] = listOf("VLC") })
        requests.clear()
    }

    @After
    fun disconnect() {
        try {
            session.removeDevice(plugin, "pc")
        } finally {
            unmockkConstructor(MediaSessionCompat::class)
            unmockkObject(KdeConnect.Companion)
        }
    }

    private fun startPlayback() {
        plugin.onPacketReceived(NetworkPacket("kdeconnect.mpris").apply {
            this["player"] = "VLC"
            this["isPlaying"] = true
            this["title"] = "Track"
            this["artist"] = "Artist"
            this["album"] = "Album"
            this["length"] = 120000L
        })
        plugin.fetchedAlbumArt("", Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))
        assertEquals(PlaybackStateCompat.STATE_PLAYING, playback.captured.state)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun hyperOsKeepsNotificationAndManualControlsWithoutSessionMetadata() {
        ShadowSystemProperties.override("ro.mi.os.version.name", "OS2.0.1.0")
        startPlayback()
        assertTrue(metadata.captured.keySet().isEmpty())
        val manager = checkNotNull(app.getSystemService(NotificationManager::class.java))
        val notification = manager.activeNotifications.single().notification
        assertEquals("Track", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Artist - Album (VLC)", notification.extras.getString(Notification.EXTRA_TEXT))
        assertNotNull(notification.getLargeIcon())

        callback.captured.onPause()
        callback.captured.onPlay()
        assertEquals(listOf("Pause", "Play"), requests.map { it.getString("action") })
        assertTrue(requests.all { it.type == "kdeconnect.mpris.request" && it.getString("player") == "VLC" })
    }

    @Test
    fun hyperOsNotificationButtonsControlTheRemotePlayer() {
        ShadowSystemProperties.override("ro.mi.os.version.name", "OS2.0")
        startPlayback()
        val manager = checkNotNull(app.getSystemService(NotificationManager::class.java))
        fun press(action: String) {
            val notification = manager.activeNotifications.single().notification
            val intent = notification.actions.map { shadowOf(it.actionIntent).savedIntent }
                .single { it.action == action }
            MprisMediaNotificationReceiver().onReceive(app, intent)
        }

        press(MprisMediaNotificationReceiver.ACTION_PAUSE)
        plugin.onPacketReceived(NetworkPacket("kdeconnect.mpris").apply {
            this["player"] = "VLC"
            this["isPlaying"] = false
        })
        assertEquals(PlaybackStateCompat.STATE_PAUSED, playback.captured.state)
        assertTrue(metadata.captured.keySet().isEmpty())
        press(MprisMediaNotificationReceiver.ACTION_PLAY)
        assertEquals(listOf("Pause", "Play"), requests.map { it.getString("action") })
    }

    @Test
    @Config(sdk = [28])
    fun missingPropertyKeepsAndroidMetadataAndSeeking() {
        startPlayback()
        assertEquals("Track", metadata.captured.getString(MediaMetadataCompat.METADATA_KEY_TITLE))
        assertEquals("Artist", metadata.captured.getString(MediaMetadataCompat.METADATA_KEY_ARTIST))
        assertEquals("Album", metadata.captured.getString(MediaMetadataCompat.METADATA_KEY_ALBUM))
        assertEquals(120000L, metadata.captured.getLong(MediaMetadataCompat.METADATA_KEY_DURATION))
        assertNotNull(metadata.captured.getBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART))
        callback.captured.onSeekTo(12345)
        assertEquals(12345, requests.single().getInt("SetPosition"))
    }

    @Test
    @Config(sdk = [24])
    fun nonHyperOsVersionKeepsMetadata() {
        ShadowSystemProperties.override("ro.mi.os.version.name", "V14")
        startPlayback()
        assertEquals("Track", metadata.captured.getString(MediaMetadataCompat.METADATA_KEY_TITLE))
    }

    @Test
    @Config(sdk = [27], shadows = [BlockedProperty::class])
    fun failedReflectiveReadKeepsMetadata() {
        startPlayback()
        assertTrue(BlockedProperty.attempted)
        assertEquals("Track", metadata.captured.getString(MediaMetadataCompat.METADATA_KEY_TITLE))
    }

    @Implements(className = "android.os.SystemProperties", isInAndroidSdk = false)
    class BlockedProperty : ShadowSystemProperties() {
        companion object {
            var attempted = false

            @JvmStatic
            @Implementation
            fun get(key: String): String {
                if (key == "ro.mi.os.version.name") {
                    attempted = true
                    throw SecurityException("Property access denied")
                }
                return native_get(key)
            }
        }
    }
}
