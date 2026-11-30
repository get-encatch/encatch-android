package com.encatch.android

import android.app.Activity
import com.encatch.core.Encatch
import java.lang.ref.WeakReference

/**
 * The activity screen tracker (`EncatchConfig.autoTrackScreens`), fed by [EncatchFormHost]'s activity
 * callbacks on the main thread. The screen is the activity in focus: a screen when an activity
 * resumes, except when it is the one already tracked (back from the background, from the system
 * picker or a permission prompt, or a dialog closed over it) or the same screen recreated (a rotation,
 * a language change). Encatch's own helper activities are never screens. The core decides whether
 * activities are tracked and applies the session rules.
 */
internal object ActivityScreens {
    private var lastTracked: WeakReference<Activity>? = null
    /** The tracked activity's class, while it is recreated (a configuration change). */
    private var recreatingClass: Class<*>? = null
    /** Where a new activity screen goes (tests replace it). */
    internal var sink: (String) -> Unit = { Encatch.trackActivityScreen(it) }

    fun onResumed(activity: Activity) {
        if (isEncatchActivity(activity)) return
        if (lastTracked?.get() === activity) return
        val recreated = recreatingClass == activity.javaClass
        recreatingClass = null
        lastTracked = WeakReference(activity)
        if (recreated) return
        val name = screenName(activity) ?: return
        // a host callback: nothing here may crash the app
        runCatching { sink(name) }
    }

    fun onDestroyed(activity: Activity) = onDestroyed(activity, activity.isChangingConfigurations)

    internal fun onDestroyed(activity: Activity, changingConfigurations: Boolean) {
        // only the screen in focus: another activity recreated with it (one behind a translucent
        // activity) is not a screen until it resumes
        if (lastTracked?.get() === activity && changingConfigurations) recreatingClass = activity.javaClass
    }

    /** Tests: a new process. */
    internal fun reset() {
        lastTracked = null
        recreatingClass = null
    }

    /** The survey's file chooser and permission prompt: part of the survey, not the app's screens. */
    private fun isEncatchActivity(activity: Activity): Boolean =
        activity is EncatchFileChooserActivity || activity is EncatchPermissionActivity

    /**
     * The activity's class name (`CheckoutActivity`): the same in every language, unlike its title,
     * so survey targeting and `skippedScreens` match on every device.
     */
    fun screenName(activity: Activity): String? =
        runCatching { activity.javaClass.simpleName.ifEmpty { activity.localClassName.substringAfterLast('.') } }
            .getOrNull()?.takeIf { it.isNotBlank() }
}
