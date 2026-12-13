package app.quinten.standalone

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Keeps the reader clear of the camera hole. The reader draws edge to edge and hides the status bar while you read,
 * so page text ran under the front camera. The app's content is inset by the cutout; the status-bar inset the reader
 * sees is reduced by the same amount so its menu bar isn't pushed down twice. The reader's own code is unchanged.
 */
class ReaderApp : Application() {
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, s: Bundle?) { avoidCutout(a.findViewById(android.R.id.content)) }
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, s: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    companion object {
        fun avoidCutout(content: View) = ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
            val cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(cut.left, cut.top, cut.right, cut.bottom)
            fun minus(i: Insets) = Insets.of(maxOf(0, i.left - cut.left), maxOf(0, i.top - cut.top), maxOf(0, i.right - cut.right), maxOf(0, i.bottom - cut.bottom))
            val b = WindowInsetsCompat.Builder(insets).setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.NONE)
            for (t in listOf(WindowInsetsCompat.Type.statusBars(), WindowInsetsCompat.Type.navigationBars(), WindowInsetsCompat.Type.captionBar())) {
                b.setInsets(t, minus(insets.getInsets(t)))
                b.setInsetsIgnoringVisibility(t, minus(insets.getInsetsIgnoringVisibility(t)))
            }
            b.build()
        }
    }
}
