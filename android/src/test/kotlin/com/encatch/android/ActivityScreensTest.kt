package com.encatch.android

import android.app.Activity
import androidx.activity.ComponentActivity
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/** The activity screen tracker (`EncatchConfig.autoTrackScreens`): names, and when a resume is a new screen. */
@RunWith(RobolectricTestRunner::class)
class ActivityScreensTest {
    private val seen = mutableListOf<String>()

    class CheckoutActivity : ComponentActivity()
    class ProfileActivity : ComponentActivity()

    @Before
    fun setUp() {
        ActivityScreens.reset()
        ActivityScreens.sink = { seen += it }
    }

    @After
    fun tearDown() {
        ActivityScreens.reset()
        ActivityScreens.sink = { com.encatch.core.Encatch.trackActivityScreen(it) }
    }

    private inline fun <reified A : Activity> created(): A = Robolectric.buildActivity(A::class.java).setup().get()

    @Test
    fun an_activity_is_named_by_its_class_even_with_a_title() {
        val a = created<CheckoutActivity>()
        a.title = "Paiement"
        assertEquals("CheckoutActivity", ActivityScreens.screenName(a))
    }

    @Test
    fun each_new_activity_in_focus_is_a_screen_and_going_back_is_one_too() {
        val checkout = created<CheckoutActivity>()
        ActivityScreens.onResumed(checkout)
        val profile = created<ProfileActivity>()
        ActivityScreens.onResumed(profile)
        ActivityScreens.onResumed(checkout)
        assertEquals(listOf("CheckoutActivity", "ProfileActivity", "CheckoutActivity"), seen)
    }

    @Test
    fun the_same_activity_back_in_focus_is_not_a_new_screen() {
        // back from the background, a system picker, a permission prompt or a dialog
        val checkout = created<CheckoutActivity>()
        ActivityScreens.onResumed(checkout)
        ActivityScreens.onResumed(checkout)
        assertEquals(listOf("CheckoutActivity"), seen)
    }

    @Test
    fun a_translucent_activity_over_another_back_from_the_background_sends_nothing() {
        // only the activity in focus resumes; the one behind it is started but not resumed
        val behind = created<CheckoutActivity>()
        ActivityScreens.onResumed(behind)
        val over = created<ProfileActivity>()
        ActivityScreens.onResumed(over)
        ActivityScreens.onResumed(over)
        // closing it gives the focus back: a screen
        ActivityScreens.onResumed(behind)
        assertEquals(listOf("CheckoutActivity", "ProfileActivity", "CheckoutActivity"), seen)
    }

    @Test
    fun a_rotation_of_the_screen_in_focus_is_not_a_new_screen() {
        val old = created<CheckoutActivity>()
        ActivityScreens.onResumed(old)
        ActivityScreens.onDestroyed(old, changingConfigurations = true)
        ActivityScreens.onResumed(created<CheckoutActivity>())
        assertEquals(listOf("CheckoutActivity"), seen)
    }

    @Test
    fun a_rotation_then_another_activity_is_a_screen() {
        val old = created<CheckoutActivity>()
        ActivityScreens.onResumed(old)
        ActivityScreens.onDestroyed(old, changingConfigurations = true)
        ActivityScreens.onResumed(created<CheckoutActivity>())
        ActivityScreens.onResumed(created<ProfileActivity>())
        assertEquals(listOf("CheckoutActivity", "ProfileActivity"), seen)
    }

    @Test
    fun an_activity_recreated_behind_the_one_in_focus_does_not_hold_back_its_later_screen() {
        val behind = created<CheckoutActivity>()
        ActivityScreens.onResumed(behind)
        val over = created<ProfileActivity>()
        ActivityScreens.onResumed(over)
        // rotation: both recreated, only the one in focus resumes
        ActivityScreens.onDestroyed(behind, changingConfigurations = true)
        ActivityScreens.onDestroyed(over, changingConfigurations = true)
        val over2 = created<ProfileActivity>()
        ActivityScreens.onResumed(over2)
        // closing it: the recreated one behind gets the focus, a screen
        ActivityScreens.onResumed(created<CheckoutActivity>())
        assertEquals(listOf("CheckoutActivity", "ProfileActivity", "CheckoutActivity"), seen)
    }

    @Test
    fun a_real_rotation_through_the_host_callbacks_is_not_a_new_screen() {
        val controller = Robolectric.buildActivity(CheckoutActivity::class.java).setup()
        ActivityScreens.onResumed(controller.get())
        val old = controller.get()
        controller.recreate()
        ActivityScreens.onDestroyed(old, changingConfigurations = true)
        ActivityScreens.onResumed(controller.get())
        assertEquals(listOf("CheckoutActivity"), seen)
    }

    @Test
    fun encatch_s_own_helper_activities_are_never_screens_and_leave_the_screen_alone() {
        val host = created<CheckoutActivity>()
        ActivityScreens.onResumed(host)
        ActivityScreens.onResumed(Robolectric.buildActivity(EncatchPermissionActivity::class.java).get())
        ActivityScreens.onResumed(host)
        assertEquals(listOf("CheckoutActivity"), seen)
    }

    @Test
    fun a_throwing_sink_does_not_crash_the_callback() {
        ActivityScreens.sink = { error("logger failed") }
        ActivityScreens.onResumed(created<CheckoutActivity>())
    }
}
