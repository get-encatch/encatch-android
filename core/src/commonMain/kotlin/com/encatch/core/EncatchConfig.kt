package com.encatch.core

const val DEFAULT_API_BASE_URL = "https://api.encatch.com"
const val DEFAULT_WEB_HOST = "https://form.encatch.com"

/**
 * Optional interceptor called before any form is shown (manual or automatic).
 * If it returns false, the SDK form will not open; the host app can show a
 * custom widget using the payload. Prefills are cleared when false.
 */
typealias BeforeShowFormInterceptor = suspend (ShowFormInterceptorPayload) -> Boolean

/** Passed to [EncatchConfig.onSignatureExpired]: the user whose secure-identify signature expired. */
data class SignatureExpiredInfo(val userName: String)

/** See [EncatchConfig.onSignatureExpired]. */
typealias SignatureExpiredListener = suspend (SignatureExpiredInfo) -> Unit

data class EncatchConfig(
    /** Base URL used for all API calls. Defaults to [DEFAULT_API_BASE_URL]. */
    val apiBaseUrl: String = DEFAULT_API_BASE_URL,
    /** Base URL used to load the hosted form WebView page. Defaults to [DEFAULT_WEB_HOST]. */
    val webHost: String = DEFAULT_WEB_HOST,
    /** Default theme for forms. Defaults to [Theme.SYSTEM]. */
    val theme: Theme = Theme.SYSTEM,
    /** When true, the form overlay is displayed full-screen. */
    val isFullScreen: Boolean = false,
    /** Enable verbose SDK logging. */
    val debugMode: Boolean = false,
    /** Override app version (default: auto-detected from the host app's PackageInfo). */
    val appVersion: String? = null,
    /**
     * Keep the identified user after an app restart (the default). When false, the user (name, user
     * id, secure signature, survey history) lives in memory for the current app run only: the next
     * launch starts as a visitor until the app identifies again, and user data an earlier run saved is
     * deleted at [Encatch.init]. The device id, a saved `stopSession()` and the locale and country
     * preferences are still saved.
     */
    val persistUserAcrossRestarts: Boolean = true,
    /**
     * Called when the current user's secure-identify signature has expired, so the app can get a
     * fresh one from its own server and call [Encatch.identifyUser] again with it. A rejected new
     * signature tells it once per user until an identify for them succeeds (a signature that keeps
     * being rejected doesn't loop); the stored signature expiring always does, so at most twice. Called
     * after the SDK has handled the reply, and only while that user is still the current one. May be
     * called on any thread; an exception it throws is logged and otherwise ignored.
     *
     * The SDK only learns of the expiry when a request the API checks goes out (today identify-user:
     * [Encatch.identifyUser] and [Encatch.setUserProperties]); it can't warn at launch. The signed
     * time (`generatedDateTimeInUtc`) must be epoch milliseconds (13 digits) from a server clock
     * within 5 minutes of real time.
     */
    val onSignatureExpired: SignatureExpiredListener? = null,
    val onBeforeShowForm: BeforeShowFormInterceptor? = null,
    /**
     * Whether the session starts by itself at [Encatch.init] for a visitor (a user who is not
     * identified). Defaults to true, as in the React Native and Flutter SDKs.
     *
     * - true: every launch starts the session (the background ping, and automatic screen tracking
     *   where it is turned on), for visitors too, and [Encatch.resetUser] keeps it running as a
     *   visitor.
     * - false: a visitor gets no ping and no automatic screens. The session starts when
     *   [Encatch.identifyUser] succeeds (the current screen is then sent once) or when the app calls
     *   [Encatch.startSession], and stops again on [Encatch.resetUser].
     *
     * Either way a user restored with their id at launch starts as usual, a saved
     * [Encatch.stopSession] still wins, and after [Encatch.clearAll] nothing automatic runs until
     * [Encatch.startSession] or a successful identify. Calls the app makes itself (trackScreen,
     * trackEvent, showForm, submits) are always sent. With false, surveys set to show immediately,
     * after a delay or on a page visit can't reach visitors: they arrive in ping and screen replies.
     */
    val autoStartVisitorSession: Boolean = true,
    /**
     * Screen names automatic screen tracking never sends (compared ignoring case). Screens the app
     * sends with [Encatch.trackScreen] are always sent.
     */
    val skippedScreens: List<String> = emptyList(),
    /**
     * Tracks the Activity in focus as a screen (Android; off by default, like React Native's and
     * Flutter's automatic screen tracking), named by its class (`CheckoutActivity`), the same in every
     * language. Coming back to the same activity (from the background, a dialog, the system picker)
     * or a rotation isn't a new screen; Encatch's own helper activities are never screens.
     *
     * Leave it off for single-activity apps (most Compose apps): every screen would be the one
     * activity. Use the Compose screen tracker, or [Encatch.trackScreenAutomatically] from your own
     * navigation listener, instead. Automatic screens follow the session rules (see
     * [autoStartVisitorSession]) and skip [skippedScreens].
     */
    val autoTrackScreens: Boolean = false,
)
