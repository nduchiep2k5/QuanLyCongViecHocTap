package com.example.quanlycongviechoctap.ui.account

import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.quanlycongviechoctap.R
import com.example.quanlycongviechoctap.StudyApplication
import com.example.quanlycongviechoctap.auth.AccountSessionState
import com.example.quanlycongviechoctap.auth.awaitResult
import com.example.quanlycongviechoctap.data.StudyOverview
import com.example.quanlycongviechoctap.data.local.StudyDatabase
import com.example.quanlycongviechoctap.data.local.StudyProfile
import com.example.quanlycongviechoctap.data.local.entity.LegacyImportStateEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncOperationEntity
import com.example.quanlycongviechoctap.data.local.entity.SyncStateEntity
import com.example.quanlycongviechoctap.data.sync.LegacyDataImporter
import com.example.quanlycongviechoctap.data.sync.SyncConflictResolver
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

class AccountFragment : Fragment() {
    private var isCreatingAccount = false
    private var isBusy = false
    private var lastUid: String? = null
    private var observerUid: String? = null
    private var observerJob: Job? = null
    private var syncState: SyncStateEntity? = null
    private var pendingCount = 0
    private var failedCount = 0
    private var conflictRows: List<SyncOperationEntity> = emptyList()
    private var importState: LegacyImportStateEntity? = null
    private var accountOverview = StudyOverview()
    private var guestOverview = StudyOverview()
    private var dismissImportPrompt = false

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
        view.findViewById<MaterialButton>(R.id.account_primary).setOnClickListener { submitCredentials() }
        view.findViewById<MaterialButton>(R.id.account_reset).setOnClickListener { sendPasswordReset() }
        view.findViewById<MaterialButton>(R.id.account_logout).setOnClickListener {
            if (!isBusy) {
                clearPasswords()
                app.firebaseAuth.signOut()
                Toast.makeText(requireContext(), R.string.account_signed_out, Toast.LENGTH_LONG).show()
            }
        }
        view.findViewById<MaterialButton>(R.id.account_sync_now).setOnClickListener {
            app.syncNow(retryFailed = true)
        }
        view.findViewById<MaterialButton>(R.id.account_restore_from_account).setOnClickListener {
            if (syncState?.isSyncing != true) confirmRestoreFromAccount()
        }
        view.findViewById<MaterialButton>(R.id.account_import_now).setOnClickListener { startGuestImport() }
        view.findViewById<MaterialButton>(R.id.account_import_later).setOnClickListener {
            val uid = (app.accountSessionState.value as? AccountSessionState.Ready)?.uid
                ?: return@setOnClickListener
            dismissImportPrompt = true
            viewLifecycleOwner.lifecycleScope.launch {
                runCatching {
                    LegacyDataImporter.defer(
                        StudyDatabase.getDatabase(requireContext(), StudyProfile.forUid(uid))
                    )
                }
                renderImport()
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
                    if (state is AccountSessionState.Ready && state.uid != null) {
                        startSyncObservers(state.uid)
                    } else {
                        observerJob?.cancel()
                        observerJob = null
                        observerUid = null
                        view.findViewById<View>(R.id.account_sync_panel)?.visibility = View.GONE
                        view.findViewById<View>(R.id.account_import_panel)?.visibility = View.GONE
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        observerJob?.cancel()
        observerJob = null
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
        view?.findViewById<View>(R.id.account_email_container)?.visibility = if (enabled) View.VISIBLE else View.GONE
        view?.findViewById<View>(R.id.account_password_container)?.visibility = if (enabled) View.VISIBLE else View.GONE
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
                    view?.findViewById<View>(R.id.account_sync_panel)?.visibility = View.VISIBLE
                    renderSync()
                    renderImport()
                } else {
                    status.setText(R.string.account_guest_status)
                    view?.findViewById<View>(R.id.account_sync_panel)?.visibility = View.GONE
                    view?.findViewById<View>(R.id.account_import_panel)?.visibility = View.GONE
                }
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        isBusy = busy
        view?.findViewById<View>(R.id.account_progress)?.visibility = if (busy) View.VISIBLE else View.GONE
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

    private fun startSyncObservers(uid: String) {
        if (observerUid == uid) return
        observerJob?.cancel()
        observerUid = uid
        syncState = null
        pendingCount = 0
        failedCount = 0
        conflictRows = emptyList()
        importState = null
        accountOverview = StudyOverview()
        guestOverview = StudyOverview()
        dismissImportPrompt = false
        renderSync()
        val profile = StudyProfile.forUid(uid)
        val database = StudyDatabase.getDatabase(requireContext(), profile)
        observerJob = viewLifecycleOwner.lifecycleScope.launch {
            launch {
                database.syncStateDao().observe().collect {
                    syncState = it
                    renderSync()
                    renderImport()
                }
            }
            launch {
                database.syncOperationDao().observePendingCount().collect {
                    pendingCount = it
                    renderSync()
                }
            }
            launch {
                database.syncOperationDao().observeFailedCount().collect {
                    failedCount = it
                    renderSync()
                }
            }
            launch {
                database.syncOperationDao().observeConflicts().collect {
                    conflictRows = it
                    renderSync()
                }
            }
            launch {
                app.repositoryFor(profile).observeOverview().collect {
                    accountOverview = it
                    renderSync()
                }
            }
            launch {
                database.legacyImportStateDao().observe().collect {
                    importState = it
                    renderImport()
                }
            }
            launch {
                app.repositoryFor(StudyProfile.GUEST).observeOverview().collect {
                    guestOverview = LegacyDataImporter.eligibleOverview(
                        StudyDatabase.getDatabase(requireContext(), StudyProfile.GUEST), profile
                    )
                    renderImport()
                }
            }
            launch {
                val guestDatabase = StudyDatabase.getDatabase(requireContext(), StudyProfile.GUEST)
                guestDatabase.legacyTransferClaimDao().observeAll().collect {
                    guestOverview = LegacyDataImporter.eligibleOverview(guestDatabase, profile)
                    renderImport()
                }
            }
        }
    }

    private fun renderSync() {
        val status = view?.findViewById<TextView>(R.id.account_sync_status) ?: return
        val state = syncState
        val conflictCount = conflictRows.size
        val isSyncing = state?.isSyncing == true
        val accountHasNoData = accountOverview.subjectCount == 0 &&
            accountOverview.taskCount == 0 && accountOverview.stepCount == 0 &&
            accountOverview.planEntryCount == 0 && pendingCount == 0 &&
            failedCount == 0 && conflictCount == 0
        status.text = when {
            state == null -> getString(R.string.account_sync_database_initializing)
            isSyncing && !state.initialPullCompleted -> getString(R.string.account_sync_first_pull)
            isSyncing -> getString(R.string.account_sync_running)
            state.lastError == "AUTH_REQUIRED" -> getString(R.string.account_sync_auth_error)
            state.lastError == "ACCESS_DENIED" -> getString(R.string.account_sync_forbidden)
            state.lastError == "NETWORK_RETRY" -> getString(R.string.account_sync_network_error)
            state.lastError?.startsWith("HTTP_") == true -> getString(
                R.string.account_sync_error, state.lastError.orEmpty().removePrefix("HTTP_")
            )
            state.lastError == "SYNC_ERROR" -> getString(R.string.account_sync_generic_error)
            conflictCount > 0 -> resources.getQuantityString(
                R.plurals.account_sync_conflict,
                conflictCount,
                conflictCount
            )
            !state.initialPullCompleted -> getString(R.string.account_sync_first_pull)
            state.lastSuccessMillis == null -> getString(R.string.account_sync_restore_ready)
            accountHasNoData -> getString(R.string.account_sync_empty)
            else -> getString(R.string.account_sync_idle)
        }
        view?.findViewById<TextView>(R.id.account_sync_counts)?.text =
            getString(R.string.account_sync_pending, pendingCount, failedCount, conflictCount)
        val lastSuccess = state?.lastSuccessMillis
        view?.findViewById<TextView>(R.id.account_sync_last_success)?.text =
            if (lastSuccess == null) getString(R.string.account_sync_not_yet) else getString(
                R.string.account_sync_last_success,
                android.text.format.DateFormat.getMediumDateFormat(requireContext()).format(lastSuccess) +
                    " " + android.text.format.DateFormat.getTimeFormat(requireContext()).format(lastSuccess)
            )
        view?.findViewById<View>(R.id.account_sync_progress)?.visibility =
            if (isSyncing) View.VISIBLE else View.GONE
        view?.findViewById<MaterialButton>(R.id.account_restore_from_account)?.isEnabled = !isSyncing
        view?.findViewById<MaterialButton>(R.id.account_sync_now)?.isEnabled = !isSyncing
        renderConflicts()
    }

    private fun confirmRestoreFromAccount() {
        if (!isAdded || syncState?.isSyncing == true) return
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.account_restore_title)
            .setMessage(R.string.account_restore_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.account_restore_action) { _, _ ->
                app.syncNow(retryFailed = true)
            }
            .show()
    }

    private fun renderConflicts() {
        val list = view?.findViewById<LinearLayout>(R.id.account_conflict_list) ?: return
        list.removeAllViews()
        conflictRows.forEach { operation ->
            val card = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(12), 0, dp(4))
            }
            val label = getString(
                if (operation.entityType == SyncOperationEntity.SUBJECT) R.string.account_sync_subject
                else R.string.account_sync_task
            )
            card.addView(TextView(requireContext()).apply {
                text = getString(
                    R.string.account_sync_conflict_item,
                    label,
                    operation.lastError.orEmpty().ifBlank { "sync_conflict" }
                )
                setTextColor(resources.getColor(R.color.ink, null))
                textSize = 14f
            })
            card.addView(actionButton(R.string.account_sync_use_server) {
                resolveConflict {
                    SyncConflictResolver.useServer(databaseForCurrentProfile(), operation)
                }
            })
            val remoteDeleted = operation.serverSnapshotJson?.let {
                runCatching { JSONObject(it).optBoolean("deleted") }.getOrDefault(false)
            } ?: true
            if (remoteDeleted && !operation.operationType.endsWith(".delete")) {
                card.addView(actionButton(R.string.account_sync_save_copy) {
                    AlertDialog.Builder(requireContext())
                        .setTitle(R.string.account_sync_copy_confirm_title)
                        .setMessage(R.string.account_sync_copy_confirm_message)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.account_sync_copy_confirm_action) { _, _ ->
                            resolveConflict {
                                SyncConflictResolver.saveAsCopy(databaseForCurrentProfile(), operation)
                            }
                        }
                        .show()
                })
            } else {
                card.addView(actionButton(R.string.account_sync_keep_local) {
                    resolveConflict {
                        SyncConflictResolver.keepLocal(databaseForCurrentProfile(), operation)
                    }
                })
            }
            list.addView(card)
        }
    }

    private fun actionButton(textId: Int, action: () -> Unit) = MaterialButton(requireContext()).apply {
        setText(textId)
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun resolveConflict(action: suspend () -> Unit) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                action()
                app.syncNow()
                Toast.makeText(requireContext(), R.string.account_sync_resolved, Toast.LENGTH_LONG).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showError(getString(R.string.account_sync_resolution_error))
            }
        }
    }

    private fun databaseForCurrentProfile(): StudyDatabase {
        val uid = (app.accountSessionState.value as? AccountSessionState.Ready)?.uid
            ?: throw IllegalStateException("No account is signed in")
        return StudyDatabase.getDatabase(requireContext(), StudyProfile.forUid(uid))
    }

    private fun startGuestImport() {
        val uid = (app.accountSessionState.value as? AccountSessionState.Ready)?.uid ?: return
        val profile = StudyProfile.forUid(uid)
        val database = StudyDatabase.getDatabase(requireContext(), profile)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val result = LegacyDataImporter.start(app, profile, database)
                app.syncNow()
                Toast.makeText(
                    requireContext(),
                    getString(R.string.account_import_started, result.expectedCount),
                    Toast.LENGTH_LONG
                ).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showError(getString(R.string.account_import_error))
            }
        }
    }

    private fun renderImport() {
        val panel = view?.findViewById<View>(R.id.account_import_panel) ?: return
        val overview = guestOverview
        if (dismissImportPrompt) {
            panel.visibility = View.GONE
            return
        }
        panel.visibility = View.VISIBLE
        if (importState?.status == LegacyImportStateEntity.COMPLETE) {
            view?.findViewById<TextView>(R.id.account_import_status)?.setText(R.string.account_import_complete)
            view?.findViewById<View>(R.id.account_import_now)?.visibility = View.GONE
            view?.findViewById<View>(R.id.account_import_later)?.visibility = View.GONE
            return
        }
        if (overview.subjectCount + overview.taskCount == 0) {
            panel.visibility = View.GONE
            return
        }
        val state = syncState
        val importing = importState?.status == LegacyImportStateEntity.QUEUED ||
            importState?.status == LegacyImportStateEntity.VERIFYING
        val needsReview = importState?.status == LegacyImportStateEntity.NEEDS_REVIEW
        val message = when {
            importing -> getString(R.string.account_import_queued)
            needsReview -> getString(R.string.account_import_review)
            state?.initialPullCompleted != true -> getString(R.string.account_import_waiting_sync)
            importState?.status == LegacyDataImporter.DEFERRED -> getString(R.string.account_import_deferred)
            else -> getString(
                R.string.account_import_counts,
                (app.accountSessionState.value as? AccountSessionState.Ready)?.email.orEmpty(),
                overview.subjectCount,
                overview.taskCount,
                overview.stepCount,
                overview.planEntryCount
            )
        }
        view?.findViewById<TextView>(R.id.account_import_status)?.text = message
        view?.findViewById<View>(R.id.account_import_now)?.apply {
            visibility = if (importing || needsReview) View.GONE else View.VISIBLE
            isEnabled = state?.initialPullCompleted == true
        }
        view?.findViewById<View>(R.id.account_import_later)?.visibility =
            if (importing || needsReview) View.GONE else View.VISIBLE
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
