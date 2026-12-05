package com.tanguy.tabkiosk.core

import android.content.Context
import android.media.AudioManager

/** FEAT-013: volume and mute per audio stream. Default stream: `music` (media, TTS). */
object Volume {

    val STREAMS: Map<String, Int> = mapOf(
        "music" to AudioManager.STREAM_MUSIC,
        "alarm" to AudioManager.STREAM_ALARM,
        "notification" to AudioManager.STREAM_NOTIFICATION,
        "ring" to AudioManager.STREAM_RING,
        "system" to AudioManager.STREAM_SYSTEM,
    )

    fun stream(name: String?): Int {
        val key = name?.trim()?.lowercase()?.ifEmpty { null } ?: "music"
        return STREAMS[key] ?: throw CommandRouter.InvalidCommand(
            "unknown stream (allowed: ${STREAMS.keys.joinToString(", ")})",
        )
    }

    /** [percent] 0-100, rounded to the nearest step of the stream. Returns the applied percent. */
    fun set(context: Context, stream: Int, percent: Int): Int {
        val am = audio(context)
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        val index = Math.round(percent.coerceIn(0, 100) * max / 100f)
        am.setStreamVolume(stream, index, 0)
        return get(context, stream)
    }

    fun get(context: Context, stream: Int = AudioManager.STREAM_MUSIC): Int {
        val am = audio(context)
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        return Math.round(am.getStreamVolume(stream) * 100f / max)
    }

    fun setMuted(context: Context, stream: Int, muted: Boolean) {
        val direction = if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        audio(context).adjustStreamVolume(stream, direction, 0)
    }

    fun isMuted(context: Context, stream: Int = AudioManager.STREAM_MUSIC): Boolean =
        audio(context).isStreamMute(stream)

    private fun audio(context: Context) =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
}
