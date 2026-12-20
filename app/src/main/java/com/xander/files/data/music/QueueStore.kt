package com.xander.files.data.music

import android.content.Context
import androidx.media3.common.Player
import com.xander.files.domain.fs.FsPath
import org.json.JSONArray
import org.json.JSONObject

/** Saves the music queue, current song, position, shuffle and repeat, so closing the app doesn't lose them. */
object QueueStore {
    private const val KEY = "saved_queue"

    fun save(context: Context, p: Player) {
        val items = JSONArray()
        for (i in 0 until p.mediaItemCount) {
            val m = p.getMediaItemAt(i)
            if (!m.mediaId.contains("://")) continue
            val md = m.mediaMetadata
            items.put(JSONObject().put("id", m.mediaId).put("t", md.title?.toString()).put("a", md.artist?.toString()).put("al", md.albumTitle?.toString()))
        }
        val o = JSONObject().put("items", items).put("index", p.currentMediaItemIndex).put("pos", p.currentPosition.coerceAtLeast(0))
            .put("shuffle", p.shuffleModeEnabled).put("repeat", p.repeatMode)
        MusicController.prefs(context).edit().putString(KEY, o.toString()).apply()
    }

    /** Loads the saved queue into an empty player, paused at the saved spot. */
    fun restore(context: Context, p: Player) {
        if (p.mediaItemCount > 0) return
        val o = runCatching { JSONObject(MusicController.prefs(context).getString(KEY, null) ?: return) }.getOrNull() ?: return
        val arr = o.optJSONArray("items") ?: return
        val items = (0 until arr.length()).mapNotNull { i ->
            val j = arr.getJSONObject(i)
            val path = runCatching { FsPath.parse(j.getString("id")) }.getOrNull() ?: return@mapNotNull null
            MusicController.item(path, j.optString("t").ifEmpty { path.name }, j.optString("a").ifEmpty { null }, j.optString("al").ifEmpty { null })
        }
        if (items.isEmpty()) return
        p.setMediaItems(items, o.optInt("index").coerceIn(0, items.size - 1), o.optLong("pos"))
        p.shuffleModeEnabled = o.optBoolean("shuffle")
        p.repeatMode = o.optInt("repeat")
        p.prepare()
    }
}
