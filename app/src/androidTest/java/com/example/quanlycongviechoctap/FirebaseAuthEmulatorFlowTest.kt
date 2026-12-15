package com.example.quanlycongviechoctap

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.NoMatchingViewException
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility
import androidx.test.espresso.matcher.ViewMatchers.Visibility
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.quanlycongviechoctap.auth.awaitResult
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.entity.SubjectEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FirebaseAuthEmulatorFlowTest {
    @Test fun emulatorAuthSwitchesLocalProfilesAndKeepsGuestData() = runBlocking {
        assumeTrue("Build with -PfirebaseAuthEmulatorHost=10.0.2.2", BuildConfig.AUTH_EMULATOR_HOST.isNotBlank())

        val app = InstrumentationRegistry.getInstrumentation().targetContext
            .applicationContext as StudyApplication
        val auth = app.firebaseAuth
        auth.signOut()
        awaitProfile(app, StudyProfile.GUEST)

        val guestSubjectsBefore = app.repositoryFor(StudyProfile.GUEST).observeSubjects().first()
        val emailA = "p02-a-${UUID.randomUUID()}@example.test"
        val passwordA = "EmulatorPassA2026"
        var profileA: StudyProfile? = null
        var profileASubjectId: Long? = null
        try {
            signUpThroughUi(emailA, passwordA)
            withTimeout(10_000) {
                while (auth.currentUser == null) delay(25)
            }
            val accountA = auth.currentUser ?: error("Firebase Auth Emulator did not return the new user")
            val profileForA = StudyProfile.forUid(accountA.uid)
            profileA = profileForA
            awaitProfile(app, profileForA)
            app.repositoryFor(profileForA).saveSubject(SubjectEntity(subjectName = "P02 account A fixture"))
            profileASubjectId = app.repositoryFor(profileForA).observeSubjects().first()
                .single { it.subjectName == "P02 account A fixture" }.id

            signOutThroughUi()
            awaitProfile(app, StudyProfile.GUEST)
            signInThroughUi(emailA, "wrong-password", expectFailure = true)
            signInThroughUi(emailA, passwordA)

            awaitProfile(app, profileForA)
            val idToken = auth.currentUser?.getIdToken(false)?.awaitResult()?.token
                ?: error("Firebase Auth Emulator did not return an ID token")
            if (InstrumentationRegistry.getArguments().getString("verifyBackend") == "true") {
                val verifiedUid = withContext(Dispatchers.IO) { requestVerifiedUid(idToken) }
                assertEquals(accountA.uid, verifiedUid)
            }

            signOutThroughUi()
            awaitProfile(app, StudyProfile.GUEST)
            requestPasswordResetThroughUi(emailA)
            val guestSubjectsAfterLogout = app.repositoryFor(StudyProfile.GUEST).observeSubjects().first()
            assertEquals("Guest Room data must be retained", guestSubjectsBefore, guestSubjectsAfterLogout)

            val emailB = "p02-b-${UUID.randomUUID()}@example.test"
            val passwordB = "EmulatorPassB2026"
            signUpThroughUi(emailB, passwordB)
            val accountB = auth.currentUser ?: error("Firebase Auth Emulator did not return account B")
            val profileB = StudyProfile.forUid(accountB.uid)
            awaitProfile(app, profileB)
            assertNotEquals("Each UID must use a separate local profile", profileForA, profileB)
            assertNotEquals(StudyProfile.GUEST, profileB)
            assertEquals(emptyList<SubjectEntity>(), app.repositoryFor(profileB).observeSubjects().first())

            signOutThroughUi()
            awaitProfile(app, StudyProfile.GUEST)
            signInThroughUi(emailB, passwordB)
            awaitProfile(app, profileB)

            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProfile(app, profileB)
                scenario.recreate()
                awaitProfile(app, profileB)
            }
        } finally {
            val cleanupProfile = profileA
            val cleanupSubjectId = profileASubjectId
            if (cleanupProfile != null && cleanupSubjectId != null) {
                app.repositoryFor(cleanupProfile).deleteSubject(cleanupSubjectId)
            }
            auth.signOut()
            awaitProfile(app, StudyProfile.GUEST)
        }
    }

    private fun signUpThroughUi(email: String, password: String) {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.button_account)).perform(click())
            onView(withId(R.id.account_mode_toggle)).perform(click())
            onView(withId(R.id.account_email)).perform(typeText(email))
            onView(withId(R.id.account_password)).perform(typeText(password))
            onView(withId(R.id.account_confirm_password)).perform(typeText(password))
            closeSoftKeyboard()
            onView(withId(R.id.account_primary)).perform(click())
            waitForUi("home screen after account creation") {
                onView(withId(R.id.button_account)).check(matches(isDisplayed()))
            }
        }
    }

    private fun signInThroughUi(email: String, password: String, expectFailure: Boolean = false) {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.button_account)).perform(click())
            onView(withId(R.id.account_email)).perform(typeText(email))
            onView(withId(R.id.account_password)).perform(typeText(password))
            closeSoftKeyboard()
            onView(withId(R.id.account_primary)).perform(click())
            if (expectFailure) {
                waitForUi("wrong-password error") {
                    onView(withId(R.id.account_error))
                        .check(matches(withText(R.string.account_error_wrong_password)))
                }
            } else {
                waitForUi("home screen after sign-in") {
                    onView(withId(R.id.button_account)).check(matches(isDisplayed()))
                }
            }
        }
    }

    private fun signOutThroughUi() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.button_account)).perform(click())
            onView(withId(R.id.account_logout)).perform(click())
            waitForUi("home screen after sign-out") {
                onView(withId(R.id.button_account)).check(matches(isDisplayed()))
            }
        }
    }

    private fun requestPasswordResetThroughUi(email: String) {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.button_account)).perform(click())
            onView(withId(R.id.account_email)).perform(typeText(email))
            closeSoftKeyboard()
            onView(withId(R.id.account_reset)).perform(click())
            waitForUi("password reset request") {
                onView(withId(R.id.account_primary)).check(matches(isEnabled()))
                onView(withId(R.id.account_error))
                    .check(matches(withEffectiveVisibility(Visibility.GONE)))
            }
        }
    }

    private fun waitForUi(description: String, check: () -> Unit) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        var lastError: Throwable? = null
        do {
            try {
                check()
                return
            } catch (error: AssertionError) {
                lastError = error
            } catch (error: NoMatchingViewException) {
                lastError = error
            }
            SystemClock.sleep(100)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError("Timed out waiting for $description", lastError)
    }

    private suspend fun awaitProfile(app: StudyApplication, expected: StudyProfile) {
        withTimeout(10_000) {
            while (app.profileSession.current != expected) delay(25)
        }
    }

    private fun requestVerifiedUid(idToken: String): String {
        val connection = URL("http://10.0.2.2:8011/v1/me").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("Authorization", "Bearer $idToken")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("Backend rejected the Firebase ID token (HTTP ${connection.responseCode})")
            }
            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return org.json.JSONObject(response).getString("uid")
        } finally {
            connection.disconnect()
        }
    }
}
