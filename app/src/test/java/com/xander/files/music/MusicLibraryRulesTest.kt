package com.xander.files.music

import com.xander.files.data.music.MusicLibrary
import com.xander.files.data.music.Song
import com.xander.files.ui.music.SongSort
import com.xander.files.ui.music.matches
import com.xander.files.ui.music.sortSongs
import com.xander.files.ui.music.words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicLibraryRulesTest {
    private fun song(id: Long, title: String, artist: String, modified: Long) = Song(id, title, artist, "", 0, 1000, "/m/$title.mp3", 0, 0, modified)

    @Test fun untaggedFileNamesSplitIntoArtistAndTitle() {
        assertEquals("Daft Punk" to "One More Time", MusicLibrary.splitName("Daft Punk - One More Time"))
        assertEquals("Artist" to "Song", MusicLibrary.splitName("03. Artist – Song"))
        assertNull(MusicLibrary.splitName("Just a title"))
        assertNull(MusicLibrary.splitName(" - Title"))
    }

    @Test fun searchNeedsEveryWordSomewhere() {
        assertTrue(matches(words("punk  one"), "One More Time", "Daft Punk"))
        assertFalse(matches(words("punk two"), "One More Time", "Daft Punk"))
    }

    @Test fun dateSortIsNewestFirst() {
        val l = listOf(song(1, "a", "x", 100), song(2, "b", "x", 300), song(3, "c", "x", 200))
        assertEquals(listOf(2L, 3L, 1L), sortSongs(l, SongSort.DATE).map { it.id })
    }
}
