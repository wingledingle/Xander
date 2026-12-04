package com.xander.files

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate

/**
 * Localized strings for code that has no Activity context (exceptions, view models, workers).
 * Follows the in-app language picker: below Android 13 AppCompat only applies it to activities, not the Application.
 */
object L {
    @Volatile var app: Context? = null
    @Volatile private var cached: Pair<String, Resources>? = null

    private fun res(c: Context): Resources {
        val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (tags.isEmpty()) return c.resources
        cached?.takeIf { it.first == tags }?.let { return it.second }
        val conf = Configuration(c.resources.configuration).apply { setLocales(LocaleList.forLanguageTags(tags)) }
        return c.createConfigurationContext(conf).resources.also { cached = tags to it }
    }

    /** Falls back to the resource name in JVM unit tests, where no Application exists. */
    fun s(@StringRes id: Int, vararg args: Any?): String {
        val c = app ?: return "string#$id"
        return res(c).getString(id, *args)
    }
}
