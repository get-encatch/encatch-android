package com.encatch.sdk.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.encatch.sdk.Encatch
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Automatic screen tracking for Compose (Android and iOS), the counterpart of React Native's
 * `navigationType` and Flutter's `EncatchNavigatorObserver`: put it once near the root and give it
 * the current screen's name. Each new name is tracked with [Encatch.trackScreenAutomatically], so
 * it follows the session rules (nothing goes out while a visitor's session isn't running or after
 * `stopSession()`; the current screen is then sent when the session starts) and skips
 * `EncatchConfig.skippedScreens`. A `null` or blank name tracks nothing, and the same name again
 * (a recomposition, or the composition recreated by a rotation) isn't a new screen.
 *
 * It needs no navigation library. With Jetpack / Compose Multiplatform Navigation, pass the
 * destination's route pattern (`profile/{id}`: the same for every id), leaving out dialog
 * destinations so closing a dialog isn't a new screen:
 *
 * ```kotlin
 * val entry by navController.currentBackStackEntryAsState()
 * val destination = entry?.destination
 * EncatchScreenTracker(destination?.takeIf { it.navigatorName != "dialog" }?.route)
 * ```
 *
 * With type-safe routes (Navigation 2.8+) `route` is the route class's serial name with its
 * arguments (`com.example.Profile/{id}`); to send `Profile`, pass
 * `route?.substringBefore('/')?.substringBefore('?')?.substringAfterLast('.')`. Whatever you pass is
 * the name survey targeting and `skippedScreens` match. With Voyager, Decompose or your own state,
 * pass whatever names the current screen. Leave `EncatchConfig.autoTrackScreens` off in a Compose
 * app: it would track the single activity / view controller that hosts every screen.
 */
@Composable
fun EncatchScreenTracker(screenName: String?) {
    val state = remember { TrackerState() }
    LaunchedEffect(screenName) {
        val first = state.first
        state.first = false
        if (screenName.isNullOrBlank()) return@LaunchedEffect
        // the first name of a composition recreated just now (a rotation, a theme or language
        // change) is the screen already tracked
        val recreated = first && screenName == LastTracked.name &&
            LastTracked.disposedAt?.let { it.elapsedNow() < RECREATION_WINDOW } == true
        LastTracked.name = screenName
        if (!recreated) Encatch.trackScreenAutomatically(screenName)
    }
    DisposableEffect(Unit) {
        onDispose { LastTracked.disposedAt = TimeSource.Monotonic.markNow() }
    }
}

private class TrackerState {
    var first = true
}

/** The last screen any tracker sent, and when a tracker last left the composition (main thread only). */
private object LastTracked {
    var name: String? = null
    var disposedAt: TimeSource.Monotonic.ValueTimeMark? = null
}

private val RECREATION_WINDOW = 2.seconds
