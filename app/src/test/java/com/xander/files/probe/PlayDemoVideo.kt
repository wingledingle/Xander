package com.xander.files.probe

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.printToString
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Frames for the Play Console permission-declaration video, from the real app UI. Not part of the normal suite:
 *   DEMO_VIDEO=1 ./gradlew :app:testMobileFilesDebugUnitTest --tests '*PlayDemoVideo*'
 * Output: app/build/demo-frames/<scene>-<n>.png and <scene>-<n>.txt (semantics dump).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi")
class PlayDemoVideo {
    init { StorageAccess.overrideForTests = true }
    @get:Rule val rule = createEmptyComposeRule()
    private val root get() = Environment.getExternalStorageDirectory()
    private var sc: ActivityScenario<MainActivity>? = null
    private val out = File("build/demo-frames").apply { mkdirs() }

    private fun setup() {
        assumeTrue(System.getenv("DEMO_VIDEO") == "1")
        org.robolectric.shadows.ShadowEnvironment.setExternalStorageDirectory(File("/storage/emulated/0").apply { deleteRecursively(); mkdirs() }.toPath())
        org.robolectric.shadows.ShadowStatFs.registerStats(root, 31_250_000, 12_400_000, 12_400_000)
        fun f(path: String, size: Int = 4096) = File(root, path).apply { parentFile!!.mkdirs(); writeBytes(ByteArray(size)) }
        listOf("Documents", "Download", "DCIM", "Movies", "Music", "Pictures").forEach { File(root, it).mkdirs() }
        listOf("Tax return 2025.pdf", "Budget.xlsx").forEach { f("Documents/$it", 180_000) }
        listOf("manual.pdf", "notes-app.apk", "photos.zip").forEach { f("Download/$it", 2_400_000) }
        listOf("Beach day.mp4", "Concert.mp4").forEach { f("Movies/$it", 40_000_000) }
        StoreScreenshots.SONGS.forEach { f("Music/${it[1]} - ${it[0]}.mp3", 6_000_000) }
        Robolectric.setupContentProvider(StoreScreenshots.FakeMedia::class.java, android.provider.MediaStore.AUTHORITY)
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.xander.files.data.music.PlaybackService::class.java))
        val spm = shadowOf(app.packageManager)
        listOf("Calendar" to "org.example.calendar", "Camera" to "org.example.camera", "Maps" to "org.example.maps", "Notes" to "org.example.notes",
            "Podcasts" to "org.example.podcasts", "Weather" to "org.example.weather", "Wallet" to "org.example.wallet").forEachIndexed { i, (label, pkg) ->
            val apk = f("../apps/$pkg/base.apk", 8_000_000 + i * 3_100_000)
            spm.installPackage(PackageInfo().apply {
                packageName = pkg; versionName = "2.${i + 1}.0"; firstInstallTime = 1_750_000_000_000L + i * 86_400_000L; lastUpdateTime = firstInstallTime
                applicationInfo = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label; sourceDir = apk.path; enabled = true; targetSdkVersion = 35 }
            })
        }
    }

    private fun launch(route: String) {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        sc = ActivityScenario.launch(Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOKEN, MainActivity.INTERNAL_TOKEN).putExtra(MainActivity.EXTRA_ROUTE, route))
        settle(3000)
    }
    private fun settle(ms: Long = 1500) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS); rule.waitForIdle() } }
    private fun shot(name: String) {
        settle()
        sc!!.onActivity { a ->
            val v = a.window.decorView
            val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(bmp))
            File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        File(out, "$name.txt").writeText(runCatching { rule.onRoot(useUnmergedTree = true).printToString() }.getOrDefault("?"))
    }
    private fun text(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).onFirst()
    private fun desc(d: String) = rule.onAllNodesWithContentDescription(d, useUnmergedTree = true).onFirst()
    private fun tryDo(name: String, block: () -> Unit) = runCatching(block).onFailure { File(out, "$name.err").writeText(it.toString()) }

    @Test fun a_apps() { setup(); launch("apps"); shot("a-1") }

    @Test fun b_installApk() {
        setup(); shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>().packageManager).setCanRequestPackageInstalls(true)
        launch("browser?path=" + Uri.encode(FsPath.local(File(root, "Download").path).toString())); shot("b-1")
        tryDo("b-2") { text("notes-app").performClick(); shot("b-2")
            val app = ApplicationProvider.getApplicationContext<android.app.Application>()
            File(out, "b-2.intent").writeText(generateSequence { shadowOf(app).nextStartedActivity }.joinToString("\n") { it.toString() + " " + it.extras?.keySet() }) }
    }

    @Test fun c_copy() {
        setup(); launch("browser?path=" + Uri.encode(FsPath.local(File(root, "Movies").path).toString())); shot("c-1")
        tryDo("c-2") { text("Beach day").performTouchInput { longClick() }; shot("c-2") }
        tryDo("c-3") { desc("Copy").performClick(); shot("c-3") }
        tryDo("c-4") { text("0").performClick(); settle(); text("Download").performClick(); shot("c-4") }
        tryDo("c-5") { text("Paste").performClick(); settle(300); shot("c-5"); settle(3000); shot("c-6") }
    }

    @Test fun d_music() {
        setup(); launch("music"); shot("d-1")
        tryDo("d-2") { text("Harbor Lights").performClick(); shot("d-2") }
    }

    @Test fun e_server() {
        setup(); launch("servers"); shot("e-1")
        val sw = { rule.onAllNodes(androidx.compose.ui.test.isToggleable(), useUnmergedTree = true) }
        tryDo("e-2") { sw()[2].performClick(); shot("e-2") }
        tryDo("e-3") { sw()[0].performClick(); settle(3000); shot("e-3") }
    }
}
