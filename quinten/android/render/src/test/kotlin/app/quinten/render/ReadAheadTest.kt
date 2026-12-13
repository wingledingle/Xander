package app.quinten.render

import app.quinten.model.BookDocument
import app.quinten.model.BookFormat
import app.quinten.model.BookMetadata
import app.quinten.model.Chapter
import app.quinten.model.CleanOptions
import app.quinten.model.TocEntry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Collections

/** Turning to a page keeps the next four sections loading in the background, not just two. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReadAheadTest {
    private val loaded = Collections.synchronizedSet(HashSet<Int>())
    private val doc = object : BookDocument {
        override val format = BookFormat.PDF
        override val metadata = BookMetadata(title = "t")
        override val toc = emptyList<TocEntry>()
        override val chapterCount = 40
        override fun loadChapter(index: Int, clean: CleanOptions): Chapter { loaded += index; return Chapter(index, null, emptyList()) }
    }

    @Test fun keepsFourSectionsAheadAndOneBehind() {
        val c = ReaderController(doc, 2f, 2f)
        c.prefetchAround(10)
        val end = System.currentTimeMillis() + 5000
        while (loaded.size < 5 && System.currentTimeMillis() < end) Thread.sleep(10)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(setOf(9, 11, 12, 13, 14), loaded.toSet())
        for (i in listOf(9, 11, 12, 13, 14)) assertEquals("section $i ready", i, c.chapter(i)?.index)
    }
}
