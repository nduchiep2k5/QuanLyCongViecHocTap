package com.example.quanlycongviechoctap.ui.account

import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.StudyApplication
import com.example.quanlycongviechoctap.auth.AccountSessionState
import com.example.quanlycongviechoctap.auth.awaitResult
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class AccountFragment : Fragment() {
    private var isCreatingAccount = false
    private var isBusy = false
    private var lastUid: String? = null

    private val app: StudyApplication
        get() = requireActivity().application as StudyApplication

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_account, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<MaterialButton>(R.id.account_back).setOnClickListener {
            activity?.onBackPressedDispatcher?.onBackPressed()
        }
        view.findViewById<MaterialButton>(R.id.account_mode_toggle).setOnClickListener {
            isCreatingAccount = !isCreatingAccount
            clearPasswords()
            showError(null)
            renderMode()
        }
        view.findViewById<MaterialButton>(R.id.account_primary).setOnClickListener {
            submitCredentials()
        }
        view.findViewById<MaterialButton>(R.id.account_reset).setOnClickListener {
            sendPasswordReset()
        }
        view.findViewById<MaterialButton>(R.id.account_logout).setOnClickListener {
            if (!isBusy) {
                clearPasswords()
                app.firebaseAuth.signOut()
                Toast.makeText(requireContext(), R.string.account_signed_out, Toast.LENGTH_LONG).show()
            }
        }
        lastUid = (app.accountSessionState.value as? AccountSessionState.Ready)?.uid
        renderMode()
        renderSession(app.accountSessionState.value)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.accountSessionState.collect { state ->
                    val uid = (state as? AccountSessionState.Ready)?.uid
                    if (uid != lastUid) clearPasswords()
                    lastUid = uid
                    renderSession(state)
                }
            }
        }
    }

    override fun onDestroyView() {
        clearPasswords()
        super.onDestroyView()
    }

    private fun submitCredentials() {
        if (isBusy) return
        val email = text(R.id.account_email).trim()
        val password = text(R.id.account_password)
        val confirmation = text(R.id.account_confirm_password)
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError(getString(R.string.account_email_required))
            return
        }
        if (password.length < 6) {
            showError(getString(R.string.account_password_short))
            return
        }
        if (isCreatingAccount && password != confirmation) {
            showError(getString(R.string.account_password_mismatch))
            return
        }

        runAccountOperation {
            if (isCreatingAccount) {
                app.firebaseAuth.createUserWithEmailAndPassword(email, password).awaitResult()
                getString(R.string.account_created)
            } else {
                app.firebaseAuth.signInWithEmailAndPassword(email, password).awaitResult()
                getString(R.string.account_signed_in)
            }
        }
    }

    private fun sendPasswordReset() {
        if (isBusy) return
        val email = text(R.id.account_email).trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            showError(getString(R.string.account_email_required))
            return
        }
        runAccountOperation {
            app.firebaseAuth.sendPasswordResetEmail(email).awaitResult()
            getString(R.string.account_reset_sent)
        }
    }

    private fun runAccountOperation(operation: suspend () -> String) {
        if (isBusy) return
        setBusy(true)
        showError(null)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val message = operation()
                clearPasswords()
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (isAdded && view != null) showError(localizedError(error))
            } finally {
                setBusy(false)
            }
        }
    }

    private fun renderMode() {
        val signedIn = (app.accountSessionState.value as? AccountSessionState.Ready)?.isSignedIn == true
        val enabled = !signedIn
        view?.findViewById<View>(R.id.account_email_container)?.visibility =
            if (enabled) View.VISIBLE else View.GONE
        view?.findViewById<View>(R.id.account_password_container)?.visibility =
            if (enabled) View.VISIBLE else View.GONE
        view?.findViewById<TextInputLayout>(R.id.account_confirm_container)?.visibility =
            if (enabled && isCreatingAccount) View.VISIBLE else View.GONE
        view?.findViewById<MaterialButton>(R.id.account_primary)?.apply {
            visibility = if (enabled) View.VISIBLE else View.GONE
            setText(if (isCreatingAccount) R.string.account_create else R.string.account_sign_in)
        }
        view?.findViewById<MaterialButton>(R.id.account_mode_toggle)?.apply {
            visibility = if (enabled) View.VISIBLE else View.GONE
            setText(if (isCreatingAccount) R.string.account_show_signin else R.string.account_show_signup)
        }
        view?.findViewById<MaterialButton>(R.id.account_reset)?.visibility =
            if (enabled && !isCreatingAccount) View.VISIBLE else View.GONE
        view?.findViewById<MaterialButton>(R.id.account_logout)?.visibility =
            if (signedIn) View.VISIBLE else View.GONE
    }

    private fun renderSession(state: AccountSessionState) {
        val status = view?.findViewById<TextView>(R.id.account_status) ?: return
        when (state) {
            AccountSessionState.Resolving -> {
                status.setText(R.string.auth_resolving)
                setBusy(true)
            }
            is AccountSessionState.Ready -> {
                setBusy(false)
                renderMode()
                if (state.issue != null) {
                    status.text = state.issue
                    showError(getString(R.string.account_error_configuration))
                } else if (state.isSignedIn) {
                    status.text = getString(
                        R.string.account_signed_in_status,
                        state.email ?: getString(R.string.account_email_label)
                    )
                    view?.findViewById<EditText>(R.id.account_email)?.setText(state.email.orEmpty())
                    showError(null)
                } else {
                    status.setText(R.string.account_guest_status)
                }
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        isBusy = busy
        view?.findViewById<View>(R.id.account_progress)?.visibility =
            if (busy) View.VISIBLE else View.GONE
        listOf(R.id.account_primary, R.id.account_mode_toggle, R.id.account_reset, R.id.account_logout)
            .forEach { view?.findViewById<View>(it)?.isEnabled = !busy }
    }

    private fun clearPasswords() {
        view?.findViewById<EditText>(R.id.account_password)?.text?.clear()
        view?.findViewById<EditText>(R.id.account_confirm_password)?.text?.clear()
    }

    private fun text(id: Int) = view?.findViewById<EditText>(id)?.text?.toString().orEmpty()

    private fun showError(message: String?) {
        view?.findViewById<TextView>(R.id.account_error)?.apply {
            text = message.orEmpty()
            visibility = if (message.isNullOrBlank()) View.GONE else View.VISIBLE
        }
    }

    private fun localizedError(error: Exception): String {
        val resource = when ((error as? FirebaseAuthException)?.errorCode) {
            "ERROR_INVALID_EMAIL" -> R.string.account_error_invalid_email
            "ERROR_EMAIL_ALREADY_IN_USE" -> R.string.account_error_email_in_use
            "ERROR_WEAK_PASSWORD" -> R.string.account_error_weak_password
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" -> R.string.account_error_wrong_password
            "ERROR_USER_NOT_FOUND" -> R.string.account_error_user_missing
            "ERROR_TOO_MANY_REQUESTS" -> R.string.account_error_rate_limited
            "ERROR_NETWORK_REQUEST_FAILED" -> R.string.account_error_network
            "ERROR_OPERATION_NOT_ALLOWED" -> R.string.account_error_provider_disabled
            else -> R.string.account_error_generic
        }
        return getString(resource)
    }
}
