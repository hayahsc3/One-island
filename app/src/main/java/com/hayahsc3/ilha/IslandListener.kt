package com.hayahsc3.ilha

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Lê notificações e sessões de mídia e entrega tudo ao [Hub]. */
class IslandListener : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private var msm: MediaSessionManager? = null
    private var controllers: List<MediaController> = emptyList()
    private val seen = HashSet<String>()
    private val component by lazy { ComponentName(this, IslandListener::class.java) }

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refreshMedia()
        override fun onMetadataChanged(metadata: MediaMetadata?) = refreshMedia()
        override fun onSessionDestroyed() = refreshMedia()
    }

    private val sessionsChanged =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> setControllers(list ?: emptyList()) }

    private val prefsListener: () -> Unit = {
        Hub.removeWithPrefix("n:")
        refreshMedia()
        rescan()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Hub.addPrefsListener(prefsListener)
        try {
            val m = getSystemService(MediaSessionManager::class.java)
            msm = m
            m.addOnActiveSessionsChangedListener(sessionsChanged, component, handler)
            setControllers(m.getActiveSessions(component))
        } catch (_: SecurityException) {
        }
        try {
            activeNotifications?.forEach { seen.add(it.key) }
        } catch (_: Exception) {
        }
        rescan()
    }

    override fun onListenerDisconnected() {
        Hub.removePrefsListener(prefsListener)
        try {
            msm?.removeOnActiveSessionsChangedListener(sessionsChanged)
        } catch (_: Exception) {
        }
        controllers.forEach { it.unregisterCallback(mediaCallback) }
        controllers = emptyList()
        Hub.remove("media")
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        handle(sbn)
        updateRecent()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        Hub.remove("n:" + sbn.key)
        Hub.remove("a:" + sbn.key)
        seen.remove(sbn.key)
        updateRecent()
    }

    // ---------------------------------------------------------------- mídia

    private fun setControllers(list: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(mediaCallback) }
        controllers = list
        controllers.forEach { it.registerCallback(mediaCallback, handler) }
        refreshMedia()
    }

    private fun refreshMedia() {
        val c = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PAUSED && it.metadata != null
            }
        if (c == null || !Prefs.showMedia(this)) {
            Hub.remove("media")
            return
        }
        val md = c.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        if (title.isBlank()) {
            Hub.remove("media")
            return
        }
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val bmp = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val art: Drawable? = bmp?.let { BitmapDrawable(resources, it) }
        val appIcon = appIcon(c.packageName)
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        val prev = Hub.get("media")
        val expires = when {
            playing -> 0L
            prev != null && !prev.playing && prev.expires > 0 -> prev.expires
            else -> System.currentTimeMillis() + 20_000L // pausada: some em 20 s
        }
        Hub.put(
            Live(
                key = "media", kind = Kind.MEDIA, title = title, text = artist,
                icon = art ?: appIcon, art = art ?: appIcon,
                controller = c, playing = playing, expires = expires
            )
        )
    }

    // ---------------------------------------------------------- notificações

    private fun rescan() {
        try {
            activeNotifications?.forEach { handle(it) }
        } catch (_: Exception) {
        }
        updateRecent()
    }

    private fun handle(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (sbn.packageName == packageName) return
        if (sbn.packageName in Prefs.ignorePackages(this)) return
        val ex = n.extras
        if (ex.getString(Notification.EXTRA_TEMPLATE)?.endsWith("MediaStyle") == true) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0
        val cat = n.category
        val max = ex.getInt(Notification.EXTRA_PROGRESS_MAX)
        val prog = ex.getInt(Notification.EXTRA_PROGRESS)
        val indet = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        val hasProgress = max > 0 || indet
        val liveApp = sbn.packageName in Prefs.livePackages(this)
        val firstTime = seen.add(sbn.key)

        val kind: Kind? = when {
            cat == Notification.CATEGORY_CALL && Prefs.showCalls(this) -> Kind.CALL
            cat == Notification.CATEGORY_NAVIGATION && Prefs.showOngoing(this) -> Kind.NAV
            liveApp && Prefs.showOngoing(this) -> Kind.ONGOING
            ongoing && Prefs.showOngoing(this) &&
                    (hasProgress || cat == Notification.CATEGORY_PROGRESS ||
                            cat == Notification.CATEGORY_ALARM || cat == "stopwatch" || cat == "workout") ->
                Kind.ONGOING
            !ongoing && Prefs.showNotifs(this) && firstTime && !isSilent(sbn) -> Kind.ALERT
            else -> null
        }
        if (kind == null) return

        val large: Drawable? = try {
            n.getLargeIcon()?.loadDrawable(this)
        } catch (_: Exception) {
            null
        }
        val app = appIcon(sbn.packageName)
        val label = appLabel(sbn.packageName)
        val shownTitle = title.ifBlank { label }

        if (kind == Kind.ALERT) {
            Hub.put(
                Live(
                    key = "a:" + sbn.key, kind = Kind.ALERT,
                    title = if (title.isBlank()) label else title,
                    text = if (title.isBlank()) "" else text,
                    icon = app, art = large ?: app,
                    intent = n.contentIntent,
                    expires = System.currentTimeMillis() + 5_000L, popup = true
                )
            )
        } else {
            Hub.put(
                Live(
                    key = "n:" + sbn.key, kind = kind, title = shownTitle, text = text,
                    icon = app ?: large, art = large ?: app,
                    progress = prog, max = max, indeterminate = indet,
                    intent = n.contentIntent,
                    popup = kind == Kind.CALL || liveApp
                )
            )
        }
    }

    private fun isSilent(sbn: StatusBarNotification): Boolean {
        return try {
            val rank = Ranking()
            currentRanking.getRanking(sbn.key, rank) && rank.importance < NotificationManager.IMPORTANCE_DEFAULT
        } catch (_: Exception) {
            false
        }
    }

    private fun updateRecent() {
        try {
            val list = (activeNotifications ?: emptyArray()).filter { s ->
                val n = s.notification
                s.packageName != packageName &&
                        n.flags and Notification.FLAG_ONGOING_EVENT == 0 &&
                        n.flags and Notification.FLAG_GROUP_SUMMARY == 0 &&
                        n.extras.getString(Notification.EXTRA_TEMPLATE)?.endsWith("MediaStyle") != true &&
                        s.packageName !in Prefs.ignorePackages(this) &&
                        !n.extras.getCharSequence(Notification.EXTRA_TITLE).isNullOrBlank()
            }.sortedByDescending { it.postTime }.take(3).map { s ->
                NotifLine(
                    app = appLabel(s.packageName),
                    title = s.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString(),
                    text = s.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                    intent = s.notification.contentIntent
                )
            }
            Hub.recent = list
        } catch (_: Exception) {
        }
        Hub.changed()
    }

    private fun appIcon(pkg: String): Drawable? = try {
        packageManager.getApplicationIcon(pkg)
    } catch (_: Exception) {
        null
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }
}
