package com.xander.files.data.media

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import androidx.core.content.ContextCompat
import com.xander.files.R

/**
 * Play/pause (and next/previous/stop) in the notification shade and on the lock screen for a player that isn't the
 * music service: the video player and the sound layers. A media session backs it, so Android 13+ shows it as media
 * controls without the notification permission (media-session notifications are exempt).
 */
class MediaControls(
    private val context: Context,
    tag: String,
    val notificationId: Int,
    private val onPlay: () -> Unit,
    private val onPause: () -> Unit,
    private val onNext: (() -> Unit)? = null,
    private val onPrevious: (() -> Unit)? = null,
    private val onStop: (() -> Unit)? = null,
) {
    private val action = "${context.packageName}.controls.$tag"
    private val nm = context.getSystemService(NotificationManager::class.java)

    private val session = MediaSession(context, tag).apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() = this@MediaControls.onPlay()
            override fun onPause() = this@MediaControls.onPause()
            override fun onSkipToNext() { onNext?.invoke() }
            override fun onSkipToPrevious() { onPrevious?.invoke() }
            override fun onStop() { onStop?.invoke() }
        })
        isActive = true
    }

    // Notification buttons (Android 12 and older draw these; 13+ draws its own from the session).
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.getStringExtra(CMD)) { "play" -> onPlay(); "pause" -> onPause(); "next" -> onNext?.invoke(); "prev" -> onPrevious?.invoke(); "stop" -> onStop?.invoke() }
        }
    }.also { ContextCompat.registerReceiver(context, it, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED) }

    private fun button(icon: Int, label: Int, cmd: String): Notification.Action {
        val pi = PendingIntent.getBroadcast(context, (action + cmd).hashCode(), Intent(action).setPackage(context.packageName).putExtra(CMD, cmd),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        @Suppress("DEPRECATION")
        return Notification.Action.Builder(icon, context.getString(label), pi).build()
    }

    fun notification(title: String, text: String?, playing: Boolean): Notification {
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE
        if (onNext != null) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        if (onPrevious != null) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (onStop != null) actions = actions or PlaybackState.ACTION_STOP
        session.setPlaybackState(PlaybackState.Builder().setActions(actions)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build())
        session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, text.orEmpty()).build())

        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.m_playback_channel), NotificationManager.IMPORTANCE_LOW))
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL) else Notification.Builder(context)
        val buttons = buildList {
            if (onPrevious != null) add(button(android.R.drawable.ic_media_previous, R.string.previous, "prev"))
            add(if (playing) button(android.R.drawable.ic_media_pause, R.string.pause, "pause") else button(android.R.drawable.ic_media_play, R.string.play, "play"))
            if (onNext != null) add(button(android.R.drawable.ic_media_next, R.string.next, "next"))
            if (onStop != null) add(button(android.R.drawable.ic_menu_close_clear_cancel, R.string.stop, "stop"))
        }
        buttons.forEach { b.addAction(it) }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, notificationId, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        return b.setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text).setContentIntent(open)
            .setOngoing(playing).setShowWhen(false).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(*IntArray(minOf(3, buttons.size)) { it }))
            .build()
    }

    @SuppressLint("MissingPermission") // media-session notifications are exempt from POST_NOTIFICATIONS
    fun show(title: String, text: String?, playing: Boolean) { runCatching { nm.notify(notificationId, notification(title, text, playing)) } }

    fun hide() = nm.cancel(notificationId)

    fun release() {
        hide()
        session.release()
        runCatching { context.unregisterReceiver(receiver) }
    }

    private companion object {
        const val CHANNEL = "playback_controls"
        const val CMD = "cmd"
    }
}
