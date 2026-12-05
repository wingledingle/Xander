package com.xander.files.probe

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xander.files.MainActivity
import com.xander.files.data.storage.StorageAccess
import com.xander.files.domain.fs.FsPath
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Play Store phone screenshots (1080x1920) with demo files. Not part of the normal suite:
 *   STORE_SHOTS=1 ./gradlew :app:testMobileFilesDebugUnitTest --tests '*StoreScreenshots*'
 * Output: app/build/store-shots/<name>.png
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi")
class StoreScreenshots {
    init { StorageAccess.overrideForTests = true }
    @get:Rule val rule = createEmptyComposeRule()
    private val root get() = Environment.getExternalStorageDirectory()

    /** Fake MediaStore audio table so the music library has songs to show. */
    class FakeMedia : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, proj: Array<out String>?, sel: String?, args: Array<out String>?, sort: String?): Cursor? {
            if (!uri.toString().contains("audio")) return null
            val cols = proj ?: return null
            val c = MatrixCursor(cols)
            SONGS.forEachIndexed { i, s ->
                val (title, artist, album, genre) = s
                val v = mapOf(MediaStore.Audio.Media._ID to i + 1L, MediaStore.Audio.Media.TITLE to title, MediaStore.Audio.Media.ARTIST to artist,
                    MediaStore.Audio.Media.ALBUM to album, MediaStore.Audio.Media.ALBUM_ID to album.hashCode().toLong(), MediaStore.Audio.Media.DURATION to 150_000L + i * 17_000L,
                    MediaStore.Audio.Media.DATA to "${Environment.getExternalStorageDirectory()}/Music/$artist - $title.mp3", MediaStore.Audio.Media.TRACK to i % 10 + 1,
                    MediaStore.Audio.Media.YEAR to 2019 + i % 6, MediaStore.Audio.Media.DATE_MODIFIED to 1_760_000_000L - i * 86_400L, MediaStore.Audio.Media.GENRE to genre)
                c.addRow(cols.map { v[it] })
            }
            return c
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, sel: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, sel: String?, args: Array<out String>?) = 0
    }

    private fun seed() {
        fun f(path: String, size: Int = 4096) = File(root, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size)) }
        listOf("Alarms", "Android", "Documents", "Download", "DCIM", "Movies", "Music", "Pictures", "Podcasts", "Recordings").forEach { File(root, it).mkdirs() }
        listOf("Tax return 2025.pdf", "Lease agreement.pdf", "Budget.xlsx", "Meeting notes.docx", "Recipes.txt").forEach { f("Documents/$it", 180_000) }
        listOf("holiday-photos.zip", "manual.pdf", "podcast-episode-42.mp3", "setup.apk").forEach { f("Download/$it", 2_400_000) }
        listOf("Beach day.mp4", "Birthday party.mp4", "Concert.mp4").forEach { f("Movies/$it", 40_000_000) }
        (1..12).forEach { f("DCIM/Camera/IMG_2026${"%04d".format(it)}.jpg", 3_000_000) }
        SONGS.forEach { f("Music/${it[1]} - ${it[0]}.mp3", 6_000_000) }
    }

    private fun shot(route: String?, name: String, settleMs: Long = 4000) {
        assumeTrue(System.getenv("STORE_SHOTS") == "1")
        org.robolectric.shadows.ShadowEnvironment.setExternalStorageDirectory(File("/storage/emulated/0").apply { mkdirs() }.toPath())
        org.robolectric.shadows.ShadowStatFs.registerStats(root, 31_250_000, 12_400_000, 12_400_000) // 128 GB, 51 GB free
        seed()
        Robolectric.setupContentProvider(FakeMedia::class.java, MediaStore.AUTHORITY)
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.xander.files.data.music.PlaybackService::class.java))
        val i = Intent(app, MainActivity::class.java)
        if (route != null) i.putExtra(MainActivity.EXTRA_TOKEN, MainActivity.INTERNAL_TOKEN).putExtra(MainActivity.EXTRA_ROUTE, route)
        ActivityScenario.launch<MainActivity>(i).use { sc ->
            val end = System.currentTimeMillis() + settleMs
            while (System.currentTimeMillis() < end) { ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); rule.waitForIdle() }
            lateinit var bmp: Bitmap
            sc.onActivity { a ->
                val v = a.window.decorView
                bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(bmp))
            }
            val out = File("build/store-shots").apply { mkdirs() }
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun s1_home() = shot(null, "1-home", 10000)
    @Test fun s2_browser() = shot("browser?path=" + Uri.encode(FsPath.local(root.path).toString()), "2-browser")
    @Test fun s3_music() = shot("music", "3-music")
    @Test fun s4_analyzer() = shot("analyzer", "4-analyzer", 8000)
    @Test fun s5_servers() = shot("servers", "5-servers")

    companion object {
        val SONGS = listOf(
            listOf("Harbor Lights", "Northbound", "Coastline", "Indie"), listOf("Paper Moons", "The Lanterns", "Night Market", "Pop"),
            listOf("Slow Rivers", "Ada Vale", "Fieldnotes", "Folk"), listOf("Static Hearts", "Northbound", "Coastline", "Indie"),
            listOf("City After Rain", "Mono Park", "Concrete Bloom", "Electronic"), listOf("Golden Hour", "The Lanterns", "Night Market", "Pop"),
            listOf("Low Tide", "Ada Vale", "Fieldnotes", "Folk"), listOf("Signal Fire", "Kestrel", "High Ground", "Rock"),
            listOf("Neon Avenue", "Mono Park", "Concrete Bloom", "Electronic"), listOf("Open Road", "Kestrel", "High Ground", "Rock"),
            listOf("Morning Glass", "Juniper Lane", "Small Hours", "Jazz"), listOf("Echo Valley", "Northbound", "Coastline", "Indie"),
        )
    }
}
