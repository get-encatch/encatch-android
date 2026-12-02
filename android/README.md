# com.encatch:android

The Encatch Android SDK lets you collect user feedback in your Android apps. Display feedback
forms via a WebView overlay, identify users, track screens and events, and submit responses to
the Encatch backend — functionally equivalent to `@encatch/react-native-sdk`.

## Installation

Encatch's libraries come from Encatch's own Maven repository. Add it once, in your
`settings.gradle.kts` (or wherever your project declares its repositories, such as the root
`build.gradle.kts`):

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        exclusiveContent {
            forRepository {
                maven {
                    name = "Encatch"
                    url = uri("https://packages.encatch.com/maven")
                }
            }
            filter {
                includeGroupAndSubgroups("com.encatch")
            }
        }
    }
}
```

`exclusiveContent` takes `com.encatch` libraries only from that repository and uses it for nothing
else (`includeGroupAndSubgroups` needs Gradle 8.1 or later; older: `includeGroupByRegex("com\\.encatch(\\..+)?")`).
Every version is listed, with its setup lines and checksums, at https://packages.encatch.com/.
Versions 0.1.0 and 0.1.1 are also on Maven Central; later versions are only here.

Then add the dependency:

```kotlin
dependencies {
    implementation("com.encatch:android:1.0.0")
}
```

## Setup

Nothing to install: the form UI (the modal survey host) installs itself at app start through
AndroidX App Startup, before `Application.onCreate`.

`EncatchFormHost.install(this)` in `Application.onCreate` still works and is a no-op once the host
is installed — keep it if you have it. You need it only if your app removed App Startup's
`InitializationProvider` from its manifest.

## Usage

```kotlin
lifecycleScope.launch {
    Encatch.init("YOUR_API_KEY")
    Encatch.identifyUser("user-123")
    Encatch.showForm("your-form-id")
}

val unsubscribe = Encatch.on { eventType, payload ->
    // handle form:show / form:complete / form:close / etc.
}
```

### Sign-in state

`Encatch.isIdentified()` says whether the SDK has a confirmed identity: `true` once
`identifyUser` succeeded, or at launch when the user saved by an earlier run is restored. While you
switch to another user it keeps describing the previous one until the new identify succeeds;
`resetUser()` and `clearAll()` make it `false`.

By default the identified user is saved and restored at the next launch. To keep the user for the
current app run only (every launch starts as a visitor until you identify again), pass
`EncatchConfig(persistUserAcrossRestarts = false)` to `Encatch.init`.

### Repeat identifies and user properties

After the first `identifyUser` of each app run, calling it again for the same user with the same
traits, or with none, sends nothing, so it is safe to call on every launch or screen. A different
user, a new signature, a locale or country the last identify didn't carry, and changed traits are
sent.

To update the user's properties on purpose (a counter, say), use `setUserProperties`. It takes the
same traits, is never skipped, and is ignored unless that user is the current one and their identify
succeeded. It waits for an identify of that user still in flight and for an open survey.

```kotlin
Encatch.setUserProperties(
    "user-123",
    UserTraits(set = mapOf("plan" to JsonPrimitive("team")), increment = mapOf("logins" to 1.0)),
)
```

It counts against the identify rate limit (about 5 per minute per user), and an update with
`$increment` or `$decrement` is never retried.

### Expired secure-identify signatures

With secure identify, a signature is valid for the API key's session time. When the current user's
signature has expired the SDK calls `onSignatureExpired`, so the app can get a fresh one from its
server and identify again:

```kotlin
Encatch.init(
    "your-api-key",
    EncatchConfig(
        onSignatureExpired = { info ->
            val secure = myBackend.getEncatchSignature(info.userName) // signature + generatedDateTimeInUtc
            if (currentUser?.id == info.userName) {
                Encatch.identifyUser(info.userName, options = IdentifyOptions(secure = secure))
            }
        },
    ),
)
```

`generatedDateTimeInUtc` is the signed time in epoch milliseconds (13 digits), from a server clock
within 5 minutes of real time. The SDK only learns of an expiry when an identify or a
`setUserProperties` goes out; it can't warn at launch, so an app that wants to stay ahead can refresh
the signature at launch.

### The session and automatic screens

The session (the background ping) starts at `init`, for visitors too, and keeps running as a
visitor after `resetUser()`. To hold it for visitors until they sign in or the app calls
`startSession()`, pass `EncatchConfig(autoStartVisitorSession = false)`.

Screens can be tracked automatically:

```kotlin
Encatch.init(
    "your-api-key",
    EncatchConfig(
        autoTrackScreens = true,             // each activity in focus is a screen (CheckoutActivity)
        skippedScreens = listOf("SplashActivity"),
    ),
)
```

Single-activity apps (most Compose apps) should leave `autoTrackScreens` off and send screens from
their navigation instead: `Encatch.trackScreenAutomatically(route)`, or `EncatchScreenTracker` from
the Compose SDK. Automatic screens aren't sent while a visitor's session isn't running or after
`stopSession()`; the current screen goes out when the session starts. `trackScreen` is always sent.

### Inline forms

Renders the form inline within your layout instead of as a modal overlay — place it anywhere in
an Activity/Fragment's view hierarchy, XML or programmatic:

```xml
<com.encatch.android.EncatchInlineFormView
    android:id="@+id/inlineForm"
    android:layout_width="match_parent"
    android:layout_height="wrap_content" />
```

```kotlin
findViewById<EncatchInlineFormView>(R.id.inlineForm).formId = "your-form-id"
```

or programmatically:

```kotlin
val inlineForm = EncatchInlineFormView(context).apply {
    formId = "your-form-id"
}
container.addView(inlineForm)
```

Leave `formId` unset to make the view a wildcard slot that catches any `showForm(...)` call not
claimed by another exact-match inline slot — otherwise, calls fall through to the modal overlay.

The view grows to the form's full content height and delegates all scrolling to your layout, so
the host must also handle keyboard (IME) insets — otherwise the keyboard covers the form's text
inputs with no way to scroll them into view. In Compose, add `Modifier.imePadding()` to the
scroll container; in a classic View layout use `windowSoftInputMode="adjustResize"`, and on
Android 15+ (enforced edge-to-edge) additionally apply `WindowInsetsCompat.Type.ime()` insets
yourself. The modal overlay handles all of this internally; only inline delegates it to the host.

## Default hosts

| Option | Default |
|--------|---------|
| `apiBaseUrl` | `https://api.encatch.com` |
| `webHost` | `https://form.encatch.com` |

These are exported as `DEFAULT_API_BASE_URL` and `DEFAULT_WEB_HOST` from `com.encatch:core`.

## License

MIT
