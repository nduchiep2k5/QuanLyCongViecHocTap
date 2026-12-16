package com.example.quanlycongviechoctap.auth

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface AccountSessionState {
    data object Resolving : AccountSessionState
    data class Ready(
        val uid: String? = null,
        val email: String? = null,
        val issue: String? = null
    ) : AccountSessionState {
        val isSignedIn: Boolean get() = uid != null
    }
}

/** Observes Firebase's persisted session and changes the local Room profile before UI is shown. */
class FirebaseAccountSession(
    private val auth: FirebaseAuth,
    private val activateUid: (String?) -> Unit
) {
    private val mutableState = kotlinx.coroutines.flow.MutableStateFlow<AccountSessionState>(
        AccountSessionState.Resolving
    )
    val state: kotlinx.coroutines.flow.StateFlow<AccountSessionState> = mutableState

    private val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        try {
            activateUid(user?.uid)
            mutableState.value = user.toReadyState()
        } catch (_: Exception) {
            // Unknown profile state must never expose the previous account's local data.
            runCatching { activateUid(null) }
            mutableState.value = AccountSessionState.Ready(
                issue = "Không thể khôi phục hồ sơ. Ứng dụng đang mở dữ liệu khách trên thiết bị."
            )
        }
    }

    fun start() {
        auth.addAuthStateListener(listener)
    }

    fun stop() {
        auth.removeAuthStateListener(listener)
    }

    private fun FirebaseUser?.toReadyState() = AccountSessionState.Ready(
        uid = this?.uid,
        email = this?.email
    )
}

suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (!continuation.isActive) return@addOnCompleteListener
        if (task.isSuccessful) {
            continuation.resume(task.result)
        } else {
            continuation.resumeWithException(
                task.exception ?: IllegalStateException("Firebase request failed")
            )
        }
    }
}
