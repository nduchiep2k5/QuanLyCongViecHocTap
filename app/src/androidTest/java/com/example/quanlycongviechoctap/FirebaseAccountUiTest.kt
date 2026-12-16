package com.example.quanlycongviechoctap

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.auth.FirebaseAuth
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FirebaseAccountUiTest {
    @Test fun guestCanOpenRegistrationAndSeesPasswordConfirmationError() {
        // Do not sign out or alter a developer's real Firebase session during this smoke test.
        assumeTrue("Requires a signed-out Firebase Auth session", FirebaseAuth.getInstance().currentUser == null)

        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.button_account)).perform(click())
            onView(withText(R.string.account_guest_status)).check(matches(isDisplayed()))
            onView(withId(R.id.account_mode_toggle)).perform(click())
            onView(withId(R.id.account_confirm_password)).check(matches(isDisplayed()))
            onView(withId(R.id.account_email)).perform(typeText("p02@example.com"))
            onView(withId(R.id.account_password)).perform(typeText("valid-password"))
            onView(withId(R.id.account_confirm_password)).perform(typeText("different-password"))
            closeSoftKeyboard()
            onView(withId(R.id.account_primary)).perform(click())
            onView(withText(R.string.account_password_mismatch)).check(matches(isDisplayed()))
        }
    }
}
