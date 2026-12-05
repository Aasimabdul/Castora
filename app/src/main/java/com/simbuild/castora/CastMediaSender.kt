package com.simbuild.castora

import android.content.Context
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext

object CastMediaSender {
    fun isConnected(context: Context): Boolean = runCatching {
        CastContext.getSharedInstance(context).sessionManager.currentCastSession?.isConnected == true
    }.getOrDefault(false)

    fun connectedDeviceName(context: Context): String? = runCatching {
        CastContext.getSharedInstance(context).sessionManager.currentCastSession
            ?.castDevice?.friendlyName
    }.getOrNull()

    fun play(context: Context, video: LocalVideo): Boolean {
        val session = runCatching {
            CastContext.getSharedInstance(context).sessionManager.currentCastSession
        }.getOrNull() ?: return false
        val remoteClient = session.remoteMediaClient ?: return false
        val streamUrl = LocalMediaHttpServer.urlFor(context, video)
        val mimeType = context.contentResolver.getType(video.uri) ?: "video/mp4"
        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, video.name)
        }
        val mediaInfo = MediaInfo.Builder(streamUrl)
            .setContentType(mimeType)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(metadata)
            .build()
        remoteClient.load(mediaInfo, true)
        return true
    }

    fun pause(context: Context) {
        runCatching { CastContext.getSharedInstance(context).sessionManager.currentCastSession?.remoteMediaClient?.pause() }
    }

    fun resume(context: Context) {
        runCatching { CastContext.getSharedInstance(context).sessionManager.currentCastSession?.remoteMediaClient?.play() }
    }

    fun stop(context: Context) {
        runCatching { CastContext.getSharedInstance(context).sessionManager.currentCastSession?.remoteMediaClient?.stop() }
    }

    fun seek(context: Context, positionMs: Long) {
        runCatching { CastContext.getSharedInstance(context).sessionManager.currentCastSession?.remoteMediaClient?.seek(positionMs) }
    }
}
