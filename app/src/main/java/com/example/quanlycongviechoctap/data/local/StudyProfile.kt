package com.example.quanlycongviechoctap.data.local

import android.content.Context
import android.content.SharedPreferences
import android.annotation.SuppressLint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

private const val SESSION_PREFERENCES = "study_profile_session"
private const val ACTIVE_PROFILE_KEY = "active_profile_key"

/** A local database scope. Account IDs are never used directly in paths or WorkManager names. */
class StudyProfile private constructor(val storageKey: String) {
    val isGuest: Boolean get() = storageKey == GUEST_KEY
    val databaseName: String
        get() = if (isGuest) GUEST_DATABASE_NAME else "study_planner_$storageKey.db"

    override fun equals(other: Any?): Boolean =
        other is StudyProfile && storageKey == other.storageKey

    override fun hashCode(): Int = storageKey.hashCode()

    override fun toString(): String = "StudyProfile(storageKey=$storageKey)"

    companion object {
        const val GUEST_KEY = "guest"
        const val GUEST_DATABASE_NAME = "study_planner.db"
        val GUEST = StudyProfile(GUEST_KEY)

        private const val ACCOUNT_PREFIX = "account_"
        fun forUid(uid: String): StudyProfile {
            require(uid.isNotBlank()) { "UID must not be blank" }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(uid.toByteArray(StandardCharsets.UTF_8))
                .joinToString(separator = "") { byte -> "%02x".format(byte) }
            return StudyProfile(ACCOUNT_PREFIX + digest)
        }

        fun fromStorageKey(key: String): StudyProfile {
            require(key == GUEST_KEY || key.matches(Regex("account_[a-f0-9]{64}"))) {
                "Invalid study profile key"
            }
            return if (key == GUEST_KEY) GUEST else StudyProfile(key)
        }
    }
}

/** Keeps the active profile observable and persists only its non-reversible local key. */
class StudyProfileSession private constructor(
    initialProfile: StudyProfile,
    private val preferences: SharedPreferences?
) {
    private val lock = Any()
    private val mutableActiveProfile = MutableStateFlow(initialProfile)
    val activeProfile: StateFlow<StudyProfile> = mutableActiveProfile.asStateFlow()
    val current: StudyProfile get() = mutableActiveProfile.value

    @SuppressLint("UseKtx") // Check commit() so the session changes only after durable persistence.
    fun activate(profile: StudyProfile) {
        synchronized(lock) {
            if (mutableActiveProfile.value == profile) return
            val saved = preferences?.edit()
                ?.putString(ACTIVE_PROFILE_KEY, profile.storageKey)
                ?.commit() ?: true
            check(saved) { "Unable to save the active study profile" }
            mutableActiveProfile.value = profile
        }
    }

    /** Runs a short, synchronous side effect only while this profile remains selected. */
    fun <T> ifActive(profile: StudyProfile, action: () -> T): T? = synchronized(lock) {
        if (mutableActiveProfile.value == profile) action() else null
    }

    companion object {
        fun persistent(context: Context): StudyProfileSession {
            val appContext = context.applicationContext
            val preferences = appContext.getSharedPreferences(SESSION_PREFERENCES, Context.MODE_PRIVATE)
            val storedKey = preferences.getString(ACTIVE_PROFILE_KEY, StudyProfile.GUEST_KEY)
            val initial = runCatching {
                StudyProfile.fromStorageKey(storedKey ?: StudyProfile.GUEST_KEY)
            }.getOrDefault(StudyProfile.GUEST)
            return StudyProfileSession(initial, preferences)
        }

        /** In-memory session for profile-isolation tests; it does not create Firebase accounts. */
        fun forTest(initialProfile: StudyProfile = StudyProfile.GUEST) =
            StudyProfileSession(initialProfile, preferences = null)
    }
}
