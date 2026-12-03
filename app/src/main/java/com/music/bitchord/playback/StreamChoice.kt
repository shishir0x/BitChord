package com.music.bitchord.playback

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

/**
 * Which copy of a track is being served, remembered for as long as the track
 * is being served from it.
 */
object StreamChoice {

    data class Entry(
        val url: String,
        val headers: Map<String, String> = emptyMap(),
    )

    private class Choice(val stream: Entry, val at: Long)

    private val chosen = ConcurrentHashMap<String, Choice>()

    fun of(videoId: String): Entry? {
        val choice = chosen[videoId] ?: return null
        if (SystemClock.elapsedRealtime() - choice.at > TTL_MS) {
            chosen.remove(videoId)
            return null
        }
        return choice.stream
    }

    fun remember(videoId: String, url: String, headers: Map<String, String> = emptyMap()) {
        if (chosen.size >= MAX_REMEMBERED) {
            val now = SystemClock.elapsedRealtime()
            chosen.entries.removeIf { now - it.value.at > TTL_MS }
            if (chosen.size >= MAX_REMEMBERED) {
                chosen.minByOrNull { it.value.at }?.let { chosen.remove(it.key) }
            }
        }
        chosen[videoId] = Choice(Entry(url, headers), SystemClock.elapsedRealtime())
    }

    fun isSubstitute(videoId: String): Boolean = false

    fun isYouTube(videoId: String): Boolean = chosen[videoId] != null

    fun forget(videoId: String) {
        chosen.remove(videoId)
    }

    fun forgetWhere(keep: Set<String>, drop: (Entry) -> Boolean) {
        chosen.entries.removeIf { (videoId, choice) -> videoId !in keep && drop(choice.stream) }
    }

    fun refuseSubstitutes(videoId: String) {}

    fun substitutesRefused(videoId: String): Boolean = false

    private const val TTL_MS = 15 * 60 * 1000L
    private const val MAX_REMEMBERED = 32
}
