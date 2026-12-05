package com.xander.files.data.music

import com.xander.files.L
import com.xander.files.R
import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.xander.files.data.db.PlaylistDao
import com.xander.files.data.db.PlaylistEntity
import com.xander.files.data.db.PlaylistItemEntity
import com.xander.files.domain.fs.FsPath
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class Song(val id: Long, val title: String, val artist: String, val album: String, val albumId: Long, val durationMs: Long, val path: String,
                val track: Int, val year: Int, val modified: Long = 0, val genre: String = "") {
    val fsPath get() = FsPath.local(path)
    val folder get() = path.substringBeforeLast('/')
}

data class Album(val id: Long, val title: String, val artist: String, val songs: List<Song>) {
    val year get() = songs.maxOf { it.year }
    val modified get() = songs.maxOf { it.modified }
}
data class Artist(val name: String, val songs: List<Song>) { val albums get() = songs.map { it.album }.distinct().size }
data class Genre(val name: String, val songs: List<Song>)
data class MusicFolder(val path: String, val songs: List<Song>) { val name get() = path.substringAfterLast('/') }

@Singleton
class MusicLibrary @Inject constructor(
    @ApplicationContext val context: Context,
    private val playlists: PlaylistDao,
    private val index: com.xander.files.data.index.LibraryRepository,
) {
    @Volatile private var cache: List<Song>? = null

    suspend fun songs(refresh: Boolean = false): List<Song> = withContext(Dispatchers.IO) {
        if (!refresh) cache?.let { return@withContext it }
        query().also { cache = it }
    }

    private val scanned = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * Audio files Xander's own index knows about but Android's media database doesn't (never scanned) are scanned now,
     * so their tags (title, artist, album, genre, year) get read too. True if anything was scanned: reload [songs].
     */
    suspend fun scanMissing(): Boolean = withContext(Dispatchers.IO) {
        val known = songs().mapTo(HashSet()) { it.path }
        val missing = runCatching { index.files(com.xander.files.data.index.LibraryKind.MUSIC) }.getOrDefault(emptyList())
            .map { it.path.path }.filter { it !in known && it !in scanned && !it.contains("/Android/") }.take(MAX_SCAN)
        if (missing.isEmpty()) return@withContext false
        scanned += missing
        kotlinx.coroutines.withTimeoutOrNull(120_000) {
            kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                val left = java.util.concurrent.atomic.AtomicInteger(missing.size)
                android.media.MediaScannerConnection.scanFile(context, missing.toTypedArray(), null) { _, _ ->
                    if (left.decrementAndGet() == 0 && cont.isActive) cont.resumeWith(Result.success(Unit))
                }
            }
        }
        songs(refresh = true)
        true
    }

    private fun query(): List<Song> {
        val genreCol = if (android.os.Build.VERSION.SDK_INT >= 30) MediaStore.Audio.Media.GENRE else MediaStore.Audio.Media.TITLE
        val proj = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_MODIFIED, genreCol)
        val out = ArrayList<Song>()
        runCatching {
            context.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 30000", null, null)?.use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(6) ?: continue
                    val file = path.substringAfterLast('/').substringBeforeLast('.')
                    val tagTitle = c.getString(1)?.takeIf { it.isNotBlank() }
                    val tagArtist = c.getString(2)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                    // Untagged files: "Artist - Title.mp3" is the common naming, so use it.
                    val split = if (tagArtist == null && (tagTitle == null || tagTitle == file)) splitName(file) else null
                    out += Song(c.getLong(0), split?.second ?: tagTitle ?: file, tagArtist ?: split?.first ?: L.s(R.string.m_unknown_artist),
                        c.getString(3)?.takeIf { it != "<unknown>" } ?: "", c.getLong(4), c.getLong(5), path, c.getInt(7) % 1000, c.getInt(8),
                        c.getLong(9) * 1000, if (android.os.Build.VERSION.SDK_INT >= 30) c.getString(10)?.takeIf { it.isNotBlank() } ?: "" else "")
                }
            }
        }
        return out
    }

    suspend fun albums() = songs().groupBy { it.albumId }.map { (id, s) -> Album(id, s.first().album, s.groupingBy { it.artist }.eachCount().maxBy { it.value }.key, s.sortedWith(compareBy({ it.track }, { it.title.lowercase() }))) }
    suspend fun artists() = songs().groupBy { it.artist }.map { (n, s) -> Artist(n, s) }
    suspend fun genres() = songs().groupBy { it.genre.ifEmpty { L.s(R.string.m_unknown_genre) } }.map { (n, s) -> Genre(n, s) }.sortedBy { it.name.lowercase() }
    suspend fun folders() = songs().groupBy { it.folder }.map { (p, s) -> MusicFolder(p, s.sortedBy { it.path.lowercase() }) }.sortedBy { it.name.lowercase() }

    companion object {
        private const val MAX_SCAN = 3000
        /** "Artist - Title" (also with en dash), else null. */
        fun splitName(name: String): Pair<String, String>? {
            val i = name.indexOf(" - ").takeIf { it > 0 } ?: name.indexOf(" – ").takeIf { it > 0 } ?: return null
            val a = name.substring(0, i).trim().trimStart { it.isDigit() || it == '.' || it == ' ' }.trim(); val t = name.substring(i + 3).trim()
            return if (a.isEmpty() || t.isEmpty()) null else a to t
        }
    }

    fun contentUri(s: Song) = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, s.id)

    // ---- playlists (stored in Room, may reference any backend) ----
    val playlistFlow = playlists.observePlaylists()
    fun items(id: Long) = playlists.observeItems(id)
    suspend fun itemsOf(id: Long) = playlists.items(id)
    suspend fun createPlaylist(name: String) = playlists.insert(PlaylistEntity(name = name))
    suspend fun renamePlaylist(id: Long, name: String) = playlists.rename(id, name)
    suspend fun deletePlaylist(id: Long) { playlists.clearItems(id); playlists.deletePlaylist(id) }
    suspend fun addToPlaylist(id: Long, songs: List<Song>) {
        val cur = playlists.items(id)
        playlists.replaceItems(id, cur + songs.map { PlaylistItemEntity(id, 0, FsPath.local(it.path).toString(), it.title, it.artist, it.album, it.durationMs) })
    }
    suspend fun removeFromPlaylist(id: Long, position: Int) {
        playlists.replaceItems(id, playlists.items(id).filterIndexed { i, _ -> i != position })
    }
    suspend fun movePlaylistItem(id: Long, from: Int, to: Int) {
        val l = playlists.items(id).toMutableList(); if (from !in l.indices || to !in l.indices) return
        val x = l.removeAt(from); l.add(to, x); playlists.replaceItems(id, l)
    }
}
