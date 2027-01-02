package dev.paperlab.noatnative

import android.app.Application
import com.google.android.material.color.DynamicColors

/**
 * Application subclass that opts activities into wallpaper-derived Material You
 * colour via [DynamicColors.applyToActivitiesIfAvailable].
 *
 * On Android 12+ devices that support dynamic colour, the seed palette defined
 * in the theme is replaced with colours derived from the wallpaper. On older
 * devices (and on OEM builds such as HyperOS that ignore dynamic colour) the
 * fallback seed palette in [Theme.NoatNative] is used instead.
 *
 * The page canvas colours are never derived from dynamic colour: the paper stays
 * cream and the ink stays black in both light and dark themes, so exports are
 * identical. Only the chrome around the page is themed.
 */
class NoatApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
        // AGSL self-test, once per process, off the UI thread; enables the
        // ink/paper grain when the device can render AGSL (see ShaderProbe).
        ShaderProbe.start(this)
    }
}
