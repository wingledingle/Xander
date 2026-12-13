package app.quinten.standalone

import android.widget.FrameLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ReaderAppTest {
    @Test fun pageStaysClearOfCameraHoleWithoutDoublePaddingTheMenu() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val content = FrameLayout(ctx); val reader = FrameLayout(ctx); content.addView(reader)
        var seen: WindowInsetsCompat? = null
        ViewCompat.setOnApplyWindowInsetsListener(reader) { _, i -> seen = i; i }
        ReaderApp.avoidCutout(content)
        fun dispatch(statusTop: Int) = ViewCompat.dispatchApplyWindowInsets(content, WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, 90, 0, 0))
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusTop, 0, 0))
            .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 100, 0, 0)).build())
        dispatch(0) // reading: status bar hidden, camera hole still there
        assertEquals(90, content.paddingTop)
        assertEquals(0, seen!!.getInsets(WindowInsetsCompat.Type.statusBars()).top)
        assertEquals(10, seen!!.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top)
        dispatch(100) // menu open: status bar shown; the reader pads only what the hole doesn't already cover
        assertEquals(90, content.paddingTop)
        assertEquals(10, seen!!.getInsets(WindowInsetsCompat.Type.statusBars()).top)
    }
}
