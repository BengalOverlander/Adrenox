package com.carncamp.tuvdash

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.util.Base64
import java.io.ByteArrayOutputStream

class MediaSessionBridgeService : NotificationListenerService() {

    companion object {
        var activeController: MediaController? = null
        var onMetadataChanged: ((title: String, artist: String, isPlaying: Boolean, artBase64: String, progressPct: Int) -> Unit)? = null

        fun sendCommand(cmd: String) {
            val controls = activeController?.transportControls ?: return
            when (cmd) {
                "playPause" -> {
                    val state = activeController?.playbackState?.state
                    if (state == PlaybackState.STATE_PLAYING) controls.pause() else controls.play()
                }
                "next" -> controls.skipToNext()
                "prev" -> controls.skipToPrevious()
            }
        }
    }

    private var sessionManager: MediaSessionManager? = null

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindYtMusicController(controllers)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        sessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val component = ComponentName(this, MediaSessionBridgeService::class.java)
        sessionManager?.addOnActiveSessionsChangedListener(sessionListener, component)
        bindYtMusicController(sessionManager?.getActiveSessions(component))
    }

    private fun bindYtMusicController(controllers: List<MediaController>?) {
        val ytController = controllers?.firstOrNull {
            it.packageName == "com.google.android.apps.youtube.music"
        } ?: controllers?.firstOrNull()

        activeController = ytController
        ytController?.registerCallback(object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) {
                pushUpdate(ytController)
            }
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                pushUpdate(ytController)
            }
        })
        if (ytController != null) pushUpdate(ytController)
    }

    private fun pushUpdate(controller: MediaController) {
        val meta = controller.metadata
        val state = controller.playbackState
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "YouTube Music"
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "Ready to Play"
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val pos = state?.position ?: 0L
        val pct = if (duration > 0) ((pos * 100) / duration).toInt().coerceIn(0, 100) else 0
        val isPlaying = state?.state == PlaybackState.STATE_PLAYING

        var artBase64 = ""
        val bmp = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        if (bmp != null) {
            val stream = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 75, stream)
            artBase64 = "data:image/jpeg;base64," + Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        }

        onMetadataChanged?.invoke(title, artist, isPlaying, artBase64, pct)
    }
}
