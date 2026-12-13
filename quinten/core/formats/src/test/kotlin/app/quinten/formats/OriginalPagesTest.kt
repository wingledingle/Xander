package app.quinten.formats

import app.quinten.model.BookDocument
import app.quinten.model.BookFormat
import app.quinten.model.BookMetadata
import app.quinten.model.Chapter
import app.quinten.model.CleanOptions
import app.quinten.model.ImageBlock
import app.quinten.model.ImageData
import app.quinten.model.TocEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class OriginalPagesTest {
    /** Page blocks carry their size, so the reader can lay a page out without rendering it on the UI thread. */
    @Test fun pageBlocksCarryTheirSize() {
        var renders = 0
        val inner = object : BookDocument {
            override val format = BookFormat.PDF
            override val metadata = BookMetadata(title = "t")
            override val toc = emptyList<TocEntry>()
            override val chapterCount = 1
            override fun loadChapter(index: Int, clean: CleanOptions) = Chapter(index, null, emptyList())
            override fun chapterTitle(index: Int): String? = null
            override fun image(resource: String): ImageData? { renders++; return null }
            override val originalPageCount = 3
            override fun originalPage(page: Int, targetWidth: Int): ImageData? { renders++; return null }
            override fun originalPageSize(page: Int) = 612 to 792
        }
        val block = OriginalPagesDocument(inner).loadChapter(1, CleanOptions()).blocks.single() as ImageBlock
        assertEquals(612 to 792, block.width to block.height)
        assertEquals(0, renders)
    }
}
