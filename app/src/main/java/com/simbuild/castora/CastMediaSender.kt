package com.simbuild.castora

import android.content.Context
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaTrack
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
        require(streamUrl.startsWith("http://") || streamUrl.startsWith("https://")) {
            "This receiver needs an HTTP(S) media URL."
        }
        val mimeType = mimeOf(context, video).ifBlank { "video/mp4" }
        val path = runCatching { android.net.Uri.parse(streamUrl).path.orEmpty() }.getOrDefault(streamUrl)
        val isAdaptiveManifest = path.endsWith(".m3u8", true) ||
            path.endsWith(".mpd", true) || path.endsWith(".ism/manifest", true)
        val isLiveStream = isAdaptiveManifest &&
            (path.contains("/live/", true) ||
                runCatching { android.net.Uri.parse(streamUrl).getQueryParameter("live").equals("true", true) }.getOrDefault(false))
        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, video.name)
            putString(MediaMetadata.KEY_SUBTITLE, "Castora")
        }
        val mediaInfo = MediaInfo.Builder(streamUrl)
            .setContentType(mimeType)
            .setStreamType(if (isLiveStream) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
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

    fun tracks(context: Context): List<MediaTrack> = runCatching {
        CastContext.getSharedInstance(context).sessionManager.currentCastSession
            ?.remoteMediaClient?.mediaStatus?.mediaInfo?.mediaTracks.orEmpty()
    }.getOrDefault(emptyList())

    fun activateTrack(context: Context, trackId: Long?, trackType: Int) {
        runCatching {
            val client = CastContext.getSharedInstance(context).sessionManager.currentCastSession?.remoteMediaClient ?: return
            val tracks = client.mediaStatus?.mediaInfo?.mediaTracks.orEmpty()
            val active = client.mediaStatus?.activeTrackIds?.toSet().orEmpty()
            val retained = tracks.filter { track ->
                track.type != trackType && track.id in active
            }.map { it.id }.toMutableSet()
            if (trackId != null) retained.add(trackId)
            client.setActiveMediaTracks(retained.toLongArray())
        }
    }

    fun setVolume(context: Context, volume: Double) {
        runCatching {
            CastContext.getSharedInstance(context).sessionManager.currentCastSession?.setVolume(volume.coerceIn(0.0, 1.0))
        }
    }
}
