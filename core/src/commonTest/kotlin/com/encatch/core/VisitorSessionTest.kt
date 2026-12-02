package com.encatch.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The session start at launch and automatic screens (RN 1.5.0 items 1, 3 and 5, react-native-sdk
 * docs/SDK-1.5.0-CHANGES-FOR-OTHER-SDKS.md): `EncatchConfig.autoStartVisitorSession` (default true),
 * resetUser() keeping the ping as a visitor, clearAll() keeping automatic tracking off, and
 * [Encatch.trackScreenAutomatically]'s rules. A "restart" is a new app run on the same device storage.
 */
class VisitorSessionTest {

    private lateinit var api: MockApi
    private val quiet = EncatchConfig(autoStartVisitorSession = false)

    @BeforeTest
    fun setUp() {
        api = MockApi()
        api.install()
        Encatch.startSessionAtInit = true
    }

    @AfterTest
    fun tearDown() = runTest {
        api.uninstall()
        Encatch.forgetAppRunForTest()
        Encatch.pingIntervalMs = SessionManager.PING_INTERVAL_MS
    }

    private fun MockApi.Call.screen(): String? =
        body["\$deviceInfo"]?.jsonObject?.get("\$urlOrScreenName")?.jsonPrimitive?.content

    private fun MockApi.Call.user(): String? = header("X-User-Name")

    private fun pings() = api.called("ping")
    private fun screens() = api.called("track-screen")
    private fun screenNames() = screens().map { it.screen() }

    private suspend fun restart(config: EncatchConfig? = null) {
        Encatch.forgetAppRunForTest()
        Encatch.init("test-key", config)
    }

    private suspend fun identified(name: String, userId: String = "user-1") {
        api.reply = { endpoint, _ ->
            if (endpoint == "identify-user") MockApi.Reply(body = """{"userId":"$userId"}""") else MockApi.Reply()
        }
        val before = api.called("identify-user").size
        Encatch.identifyUser(name)
        eventually { api.called("identify-user").size > before && Encatch.isIdentified() && Encatch.userName == name }
        settle(150)
    }

    /** A user identified in an earlier app run, restored now (from device storage). */
    private suspend fun restoredUser(config: EncatchConfig? = null) {
        Encatch.startSessionAtInit = false
        Encatch.init("test-key")
        identified("alice")
        Encatch.startSessionAtInit = true
        api.calls.value = emptyList()
        restart(config)
    }

    // ---- default (true) ----------------------------------------------------------------------------

    @Test
    fun default_a_visitor_at_launch_sends_the_ping_and_the_first_screen() = runTest {
        // the tracker saw the first screen before init (an activity starts before the app's init ends)
        Encatch.trackScreenAutomatically("/login")
        Encatch.init("test-key")
        eventually { pings().isNotEmpty() && screens().isNotEmpty() }
        assertNull(pings().first().user())
        assertEquals(listOf("/login"), screenNames())
    }

    @Test
    fun default_automatic_screens_go_out_in_order() = runTest {
        Encatch.init("test-key")
        listOf("/a", "/b", "/c", "/d").forEach { Encatch.trackScreenAutomatically(it) }
        eventually { screens().size == 4 }
        assertEquals(listOf("/a", "/b", "/c", "/d"), screenNames())
    }

    @Test
    fun default_a_visitor_who_signs_in_sends_no_extra_screen() = runTest {
        Encatch.init("test-key")
        Encatch.trackScreenAutomatically("/login")
        eventually { screens().size == 1 }
        identified("alice")
        settle(300)
        assertEquals(1, screens().size)
    }

    @Test
    fun default_after_reset_the_ping_keeps_running_as_a_visitor_with_none_at_the_reset() = runTest {
        Encatch.pingIntervalMs = 900
        Encatch.init("test-key")
        identified("alice")
        settle(100)
        // Alice's timer may still fire while the reset runs (a slow machine): that ping is hers. The
        // first visitor ping must come on the regular interval, not at the reset.
        val resetAt = currentTimeMillis()
        Encatch.resetUser()
        fun visitorPings() = pings().filter { it.atMs >= resetAt && it.user() == null }
        eventually { visitorPings().isNotEmpty() }
        val first = visitorPings().first().atMs
        assertTrue(first - resetAt >= 700, "no ping at the moment of the reset (first after ${first - resetAt} ms)")
        assertTrue(pings().filter { it.atMs >= first }.all { it.user() == null }, "after the first visitor ping, none goes out as alice")
        // automatic screens keep going out, as a visitor
        Encatch.trackScreenAutomatically("/login")
        eventually { screens().any { it.screen() == "/login" } }
        assertNull(screens().last { it.screen() == "/login" }.user())
    }

    @Test
    fun default_a_reset_after_stop_session_clears_the_stop_and_the_ping_runs() = runTest {
        Encatch.pingIntervalMs = 300
        Encatch.init("test-key")
        Encatch.stopSession()
        settle(100)
        val at = currentTimeMillis()
        Encatch.resetUser()
        eventually { pings().any { it.atMs > at } }
    }

    @Test
    fun default_a_reset_after_pause_session_runs_the_ping() = runTest {
        Encatch.pingIntervalMs = 300
        Encatch.init("test-key")
        Encatch.pauseSession()
        settle(100)
        val at = currentTimeMillis()
        Encatch.resetUser()
        eventually { pings().any { it.atMs > at } }
    }

    @Test
    fun default_launched_with_a_saved_stop_then_reset_runs_the_ping() = runTest {
        Encatch.pingIntervalMs = 300
        Encatch.init("test-key")
        eventually { pings().isNotEmpty() }
        Encatch.stopSession()
        settle(150)
        val restartAt = currentTimeMillis()
        restart()
        settle(500)
        assertTrue(pings().none { it.atMs > restartAt }, "the saved stop holds at launch")
        val at = currentTimeMillis()
        Encatch.resetUser()
        eventually { pings().any { it.atMs > at } }
    }

    @Test
    fun default_full_screen_mode_starts_nothing_at_launch_or_on_reset() = runTest {
        Encatch.pingIntervalMs = 200
        Encatch.init("test-key", EncatchConfig(isFullScreen = true))
        Encatch.trackScreenAutomatically("/home")
        Encatch.resetUser()
        settle(700)
        assertTrue(pings().isEmpty())
        assertTrue(screens().isEmpty())
    }

    @Test
    fun a_saved_stop_session_and_a_restored_user_start_nothing_at_launch_with_either_setting() = runTest {
        savedStopAndRestoredUser(null)
    }

    @Test
    fun quiet_a_saved_stop_session_and_a_restored_user_start_nothing_at_launch() = runTest {
        savedStopAndRestoredUser(quiet)
    }

    private suspend fun savedStopAndRestoredUser(config: EncatchConfig?) {
        restoredUser(config)
        // the restored user's launch ping, before the stop
        eventually { pings().isNotEmpty() }
        Encatch.stopSession()
        settle(150)
        val at = currentTimeMillis()
        restart(config)
        Encatch.trackScreenAutomatically("/home")
        settle(500)
        assertTrue(pings().none { it.atMs > at })
        assertTrue(screens().none { it.atMs > at })
    }

    @Test
    fun a_reset_doesn_t_start_a_session_that_never_ran() = runTest {
        // no launch start (as when the app's own code holds it): nothing ran in this app run
        Encatch.startSessionAtInit = false
        Encatch.pingIntervalMs = 200
        Encatch.init("test-key")
        Encatch.resetUser()
        settle(600)
        assertTrue(pings().isEmpty())
    }

    private suspend fun retriesExhaustedOnAPing(config: EncatchConfig?) {
        Encatch.pingIntervalMs = 300
        Encatch.init("test-key", config)
        identified("alice")
        Encatch.startSession()
        // the server gave up creating this user: the next ping's reply says so once
        var told = false
        api.reply = { endpoint, _ ->
            when {
                endpoint == "ping" && !told -> { told = true; MockApi.Reply(body = """{"userPendingRetryExhausted":true}""") }
                endpoint == "identify-user" -> MockApi.Reply(body = """{"userId":"user-1"}""")
                else -> MockApi.Reply()
            }
        }
        eventually { told && Encatch.userName == null }
    }

    @Test
    fun default_the_retries_exhausted_reset_keeps_pinging_as_a_visitor() = runTest {
        retriesExhaustedOnAPing(null)
        val at = currentTimeMillis()
        eventually { pings().any { it.atMs > at } }
        assertNull(pings().last().user())
    }

    @Test
    fun quiet_the_retries_exhausted_reset_stops_the_ping() = runTest {
        retriesExhaustedOnAPing(quiet)
        settle(100)
        val at = currentTimeMillis()
        settle(800)
        assertTrue(pings().none { it.atMs > at })
    }

    // ---- skipped screens, stopSession ---------------------------------------------------------------

    @Test
    fun skipped_screens_are_ignored_ignoring_case_but_the_app_s_own_call_is_sent() = runTest {
        Encatch.init("test-key", EncatchConfig(skippedScreens = listOf("/Splash")))
        Encatch.trackScreenAutomatically("/splash")
        Encatch.trackScreenAutomatically("/home")
        eventually { screens().size == 1 }
        assertEquals(listOf("/home"), screenNames())
        Encatch.trackScreen("/splash")
        eventually { screens().size == 2 }
    }

    @Test
    fun a_skipped_screen_seen_before_init_is_not_sent_by_the_launch_start() = runTest {
        Encatch.trackScreenAutomatically("/splash")
        Encatch.init("test-key", EncatchConfig(skippedScreens = listOf("/splash")))
        eventually { pings().isNotEmpty() }
        settle(200)
        assertTrue(screens().isEmpty())
    }

    @Test
    fun while_stopped_automatic_screens_are_remembered_and_start_session_sends_the_current_one() = runTest {
        Encatch.init("test-key")
        Encatch.stopSession()
        Encatch.trackScreenAutomatically("/a")
        Encatch.trackScreenAutomatically("/b")
        settle(300)
        assertTrue(screens().isEmpty())
        // the app's own call still goes out while stopped
        Encatch.trackScreen("/manual")
        eventually { screens().size == 1 }
        Encatch.trackScreenAutomatically("/c")
        Encatch.startSession()
        eventually { screens().size == 2 }
        assertEquals(listOf("/manual", "/c"), screenNames())
    }

    // ---- autoStartVisitorSession false -------------------------------------------------------------

    @Test
    fun quiet_a_visitor_gets_no_ping_and_no_automatic_screens_even_after_navigating() = runTest {
        Encatch.pingIntervalMs = 200
        Encatch.init("test-key", quiet)
        Encatch.trackScreenAutomatically("/login")
        Encatch.trackScreenAutomatically("/signup")
        settle(700)
        assertTrue(pings().isEmpty())
        assertTrue(screens().isEmpty())
    }

    @Test
    fun quiet_a_restored_identified_user_starts_as_usual() = runTest {
        restoredUser(quiet)
        eventually { pings().isNotEmpty() }
        assertEquals("alice", pings().first().user())
        Encatch.trackScreenAutomatically("/home")
        eventually { screens().isNotEmpty() }
        assertEquals("alice", screens().first().user())
    }

    @Test
    fun quiet_a_name_saved_without_its_id_is_a_visitor() = runTest {
        Encatch.pingIntervalMs = 200
        api.settings.putString("@encatch/user_name", "half")
        Encatch.init("test-key", quiet)
        Encatch.trackScreenAutomatically("/home")
        settle(600)
        assertTrue(pings().isEmpty())
        assertTrue(screens().isEmpty())
    }

    @Test
    fun quiet_a_visitor_who_signs_in_sends_the_current_screen_once_as_the_user() = runTest {
        Encatch.init("test-key", quiet)
        Encatch.trackScreenAutomatically("/login")
        Encatch.trackScreenAutomatically("/home")
        identified("alice")
        eventually { screens().isNotEmpty() }
        settle(200)
        assertEquals(listOf("/home"), screenNames())
        assertEquals("alice", screens().single().user())
        // later navigation is tracked
        Encatch.trackScreenAutomatically("/profile")
        eventually { screens().size == 2 }
        assertEquals("/profile", screens().last().screen())
    }

    @Test
    fun quiet_an_identify_while_the_session_runs_sends_no_extra_screen() = runTest {
        Encatch.init("test-key", quiet)
        Encatch.trackScreenAutomatically("/home")
        identified("alice")
        eventually { screens().size == 1 }
        identified("bob", userId = "user-2")
        settle(300)
        assertEquals(1, screens().size)
    }

    @Test
    fun quiet_sign_out_stops_the_ping_and_automatic_screens() = runTest {
        Encatch.pingIntervalMs = 250
        Encatch.init("test-key", quiet)
        identified("alice")
        eventually { pings().isNotEmpty() }
        Encatch.resetUser()
        val at = currentTimeMillis()
        // navigation straight after the reset call
        Encatch.trackScreenAutomatically("/login")
        settle(800)
        assertTrue(pings().none { it.atMs > at + 50 }, "pings after the reset: ${pings().map { it.atMs - at }}")
        assertTrue(screens().none { it.screen() == "/login" })
    }

    @Test
    fun quiet_the_app_s_own_calls_still_go_out_for_a_visitor_with_no_ping() = runTest {
        Encatch.pingIntervalMs = 200
        Encatch.init("test-key", quiet)
        Encatch.trackScreen("/dev-page")
        Encatch.trackEvent("tapped")
        eventually { screens().size == 1 && api.called("track-event").size == 1 }
        settle(500)
        assertTrue(pings().isEmpty())
    }

    @Test
    fun quiet_an_explicit_start_session_sends_the_ping_and_the_current_screen() = runTest {
        Encatch.init("test-key", quiet)
        Encatch.trackScreenAutomatically("/home")
        Encatch.startSession()
        eventually { pings().isNotEmpty() && screens().isNotEmpty() }
        assertEquals(listOf("/home"), screenNames())
        Encatch.trackScreenAutomatically("/next")
        eventually { screens().size == 2 }
    }

    // ---- clearAll ----------------------------------------------------------------------------------

    private suspend fun clearedAndInitAgain(config: EncatchConfig? = null) {
        // the first run's ping interval is long, so nothing of it lands after the calls are cleared
        val interval = Encatch.pingIntervalMs
        Encatch.pingIntervalMs = SessionManager.PING_INTERVAL_MS
        Encatch.init("test-key", config)
        settle(300)
        Encatch.clearAll()
        settle(100)
        api.calls.value = emptyList()
        Encatch.pingIntervalMs = interval
        Encatch.init("test-key", config)
    }

    @Test
    fun after_clear_all_and_init_nothing_automatic_runs_with_either_setting() = runTest {
        for (config in listOf(null, quiet)) {
            Encatch.pingIntervalMs = 200
            clearedAndInitAgain(config)
            Encatch.trackScreenAutomatically("/home")
            settle(600)
            assertTrue(pings().isEmpty(), "config $config")
            assertTrue(screens().isEmpty(), "config $config")
        }
    }

    @Test
    fun after_clear_all_start_session_turns_it_back_on() = runTest {
        clearedAndInitAgain()
        Encatch.trackScreenAutomatically("/home")
        Encatch.startSession()
        eventually { pings().isNotEmpty() && screens().isNotEmpty() }
        Encatch.trackScreenAutomatically("/next")
        eventually { screens().size == 2 }
    }

    @Test
    fun after_clear_all_an_identify_turns_it_back_on_with_the_current_screen_once() = runTest {
        clearedAndInitAgain()
        Encatch.trackScreenAutomatically("/home")
        identified("alice")
        eventually { screens().isNotEmpty() }
        settle(200)
        assertEquals("alice", screens().single().user())
    }

    @Test
    fun after_clear_all_the_app_s_own_track_screen_is_sent() = runTest {
        clearedAndInitAgain()
        Encatch.trackScreen("/manual")
        eventually { screens().size == 1 }
    }

    @Test
    fun after_clear_all_a_reset_doesn_t_start_anything() = runTest {
        Encatch.pingIntervalMs = 200
        clearedAndInitAgain()
        Encatch.resetUser()
        Encatch.trackScreenAutomatically("/home")
        settle(600)
        assertTrue(pings().isEmpty())
        assertTrue(screens().isEmpty())
    }

    @Test
    fun a_restart_after_clear_all_starts_as_usual() = runTest {
        clearedAndInitAgain()
        restart()
        eventually { pings().isNotEmpty() }
    }

    // ---- activity screens (EncatchConfig.autoTrackScreens) ------------------------------------------

    @Test
    fun activity_screens_are_not_tracked_unless_auto_track_screens_is_on() = runTest {
        Encatch.trackActivityScreen("SplashActivity")
        Encatch.init("test-key")
        eventually { pings().isNotEmpty() }
        Encatch.trackActivityScreen("HomeActivity")
        settle(300)
        assertTrue(screens().isEmpty())
    }

    @Test
    fun with_auto_track_screens_activities_are_tracked_including_one_seen_before_init() = runTest {
        Encatch.trackActivityScreen("SplashActivity")
        Encatch.init("test-key", EncatchConfig(autoTrackScreens = true, skippedScreens = listOf("LoadingActivity")))
        eventually { screens().size == 1 }
        Encatch.trackActivityScreen("LoadingActivity")
        Encatch.trackActivityScreen("HomeActivity")
        eventually { screens().size == 2 }
        assertEquals(listOf("SplashActivity", "HomeActivity"), screenNames())
    }

    @Test
    fun after_clear_all_and_init_the_activity_on_display_is_the_current_screen() = runTest {
        val tracking = EncatchConfig(autoTrackScreens = true)
        Encatch.init("test-key", tracking)
        Encatch.trackActivityScreen("HomeActivity")
        eventually { screens().size == 1 }
        Encatch.clearAll()
        api.calls.value = emptyList()
        Encatch.init("test-key", tracking)
        // nothing automatic until a start; the start sends the activity still on display
        Encatch.startSession()
        eventually { screens().size == 1 }
        assertEquals(listOf("HomeActivity"), screenNames())
    }
}
