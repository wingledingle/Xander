package com.xander.files.music

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xander.files.data.music.MusicController
import com.xander.files.data.music.QueueStore
import com.xander.files.domain.fs.FsPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The music queue picked by the user comes back after the player (app) is closed. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class QueueStoreTest {
    @Test fun queueSurvivesPlayerRestart() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val songs = listOf("a", "b", "c").map { MusicController.item(FsPath.local("/sdcard/Music/$it.mp3"), "Song $it", "Artist") }
        val first = ExoPlayer.Builder(ctx).build()
        first.setMediaItems(songs, 1, 0)
        first.shuffleModeEnabled = true
        first.repeatMode = Player.REPEAT_MODE_ALL
        QueueStore.save(ctx, first)
        first.release()

        val second = ExoPlayer.Builder(ctx).build()
        QueueStore.restore(ctx, second)
        assertEquals(3, second.mediaItemCount)
        assertEquals(1, second.currentMediaItemIndex)
        assertEquals("Song b", second.currentMediaItem!!.mediaMetadata.title.toString())
        assertEquals(songs[2].mediaId, second.getMediaItemAt(2).mediaId)
        assertTrue(second.shuffleModeEnabled)
        assertEquals(Player.REPEAT_MODE_ALL, second.repeatMode)
        assertTrue("restored paused", !second.playWhenReady)
        second.release()
    }
}
