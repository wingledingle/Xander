package app.quinten.pdf

import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Manual timing probe: PROBE_PDF=/path/book.pdf. Encrypts a copy with a blank user password (like most PDFs) and times opening it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EncryptedOpenProbe {
    @Test fun timings() {
        val path = System.getenv("PROBE_PDF"); assumeTrue(path != null)
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        PDFBoxResourceLoader.init(ctx)
        val enc = File(ctx.cacheDir, "enc.pdf")
        PDDocument.load(File(path!!)).use { d -> d.protect(StandardProtectionPolicy("owner", "", AccessPermission()).apply { encryptionKeyLength = 128 }); d.save(enc) }
        var t = System.nanoTime()
        fun lap(what: String) { val n = System.nanoTime(); println("PROBE $what: ${(n - t) / 1_000_000} ms"); t = n }
        val src = PdfPageSource(ctx, enc); lap("open encrypted (${src.pageCount} pages)")
        src.cover(); lap("cover")
        src.textLayer(100); lap("1 textLayer")
        println("PROBE decrypted copies: " + (File(ctx.cacheDir, "decrypted").listFiles()?.map { it.length() / 1024 / 1024 }))
        src.close()
        PDDocument.load(enc, "").use { d -> d.isAllSecurityToBeRemoved = true; val o = File(ctx.cacheDir, "o.pdf"); t = System.nanoTime(); d.save(o); lap("full decrypted save") }
    }
}
