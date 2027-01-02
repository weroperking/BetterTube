package com.bettertube.app.ui.page.tools

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bettertube.app.R
import com.bettertube.app.database.objects.DownloadedVideoInfo
import com.bettertube.app.util.DatabaseUtil
import com.bettertube.app.util.LocalMediaMetadata
import com.bettertube.app.util.MediaItemCategory
import com.bettertube.app.util.MediaLibraryActions
import com.bettertube.app.util.MediaLibraryActions.mediaCategory
import com.bettertube.app.util.VaultCryptoEngine
import com.bettertube.app.util.VaultEccMirror
import com.bettertube.app.util.VaultEccMirrorStatus
import com.bettertube.app.util.VaultSecurityState
import com.bettertube.app.util.VaultSecurityUtil
import com.bettertube.app.util.WrongVaultPinException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class VaultStage {
    OnboardingIntro,
    CreatePin,
    ConfirmCreatePin,
    EnterPin,
    Unlocked,
    SecuritySettings,
    ChangePin,
    ConfirmChangePin,
}

data class VaultMediaItem(
    val info: DownloadedVideoInfo,
    val category: MediaItemCategory,
    val durationSeconds: Int,
    val fileSizeBytes: Long,
    val qualityTag: String,
)

class VaultViewModel(
    private val appContext: Context,
) : ViewModel() {

    private val metadataCache = MutableStateFlow<Map<Int, LocalMediaMetadata>>(emptyMap())
    private val enrichedIds = HashSet<Int>()

    private val _stage = MutableStateFlow(initialStage())
    val stage: StateFlow<VaultStage> = _stage.asStateFlow()

    private val _enteredPin = MutableStateFlow("")
    val enteredPin: StateFlow<String> = _enteredPin.asStateFlow()

    private var pendingFirstPin: String = ""
    private var returnToSecurityAfterPin: Boolean = false
    private var inOnboardingFlow: Boolean = false

    private val _pinError = MutableStateFlow<String?>(null)
    val pinError: StateFlow<String?> = _pinError.asStateFlow()

    private val _isPinProcessing = MutableStateFlow(false)
    val isPinProcessing: StateFlow<Boolean> = _isPinProcessing.asStateFlow()

    private val _activeCategory = MutableStateFlow(MediaItemCategory.Video)
    val activeCategory: StateFlow<MediaItemCategory> = _activeCategory.asStateFlow()

    private val _isSearchExpanded = MutableStateFlow(false)
    val isSearchExpanded: StateFlow<Boolean> = _isSearchExpanded.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isMultiSelectMode = MutableStateFlow(false)
    val isMultiSelectMode: StateFlow<Boolean> = _isMultiSelectMode.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<Int>>(emptySet())
    val selectedIds: StateFlow<Set<Int>> = _selectedIds.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _biometricAutoPromptConsumed = MutableStateFlow(false)
    val biometricAutoPromptConsumed: StateFlow<Boolean> = _biometricAutoPromptConsumed.asStateFlow()

    val securityState: StateFlow<VaultSecurityState> = VaultSecurityUtil.state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    private val _pendingDeleteRequests = MutableSharedFlow<IntentSender>(extraBufferCapacity = 4)
    val pendingDeleteRequests = _pendingDeleteRequests.asSharedFlow()

    private val _backupBusy = MutableStateFlow(false)
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()

    private val _pendingRestoreUri = MutableStateFlow<Uri?>(null)
    val pendingRestoreUri: StateFlow<Uri?> = _pendingRestoreUri.asStateFlow()

    private val _pendingEccMirrorRestore = MutableStateFlow(false)
    val pendingEccMirrorRestore: StateFlow<Boolean> = _pendingEccMirrorRestore.asStateFlow()

    private val _restorePinError = MutableStateFlow<String?>(null)
    val restorePinError: StateFlow<String?> = _restorePinError.asStateFlow()

    val eccMirrorStatus: StateFlow<VaultEccMirrorStatus?> = VaultEccMirror.mirrorStatus

    val allVaultItems: StateFlow<List<VaultMediaItem>> =
        combine(DatabaseUtil.getVaultItemsFlow(), metadataCache) { items, metaMap ->
                enqueueMissingMetadata(items)
                items.map { info ->
                    val cached = metaMap[info.id]
                    VaultMediaItem(
                        info = info,
                        category = info.mediaCategory(),
                        durationSeconds =
                            cached?.durationSeconds?.takeIf { it > 0 } ?: info.durationSeconds,
                        fileSizeBytes =
                            cached?.fileSizeBytes?.takeIf { it > 0L } ?: info.fileSizeBytes,
                        qualityTag =
                            cached?.qualityTag?.takeIf { it.isNotBlank() } ?: info.qualityTag,
                    )
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categoryCounts: StateFlow<Map<MediaItemCategory, Int>> =
        combine(allVaultItems, MutableStateFlow(Unit)) { items, _ ->
                MediaItemCategory.entries.associateWith { cat ->
                    items.count { it.category == cat }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val visibleVaultItems: StateFlow<List<VaultMediaItem>> =
        combine(allVaultItems, _activeCategory, _isSearchExpanded, _searchQuery) {
                items,
                category,
                searchExpanded,
                query ->
                val byCategory = items.filter { it.category == category }
                val trimmed = if (searchExpanded) query.trim() else ""
                if (trimmed.isEmpty()) {
                    byCategory
                } else {
                    byCategory.filter {
                        it.info.videoTitle.contains(trimmed, ignoreCase = true) ||
                            it.qualityTag.contains(trimmed, ignoreCase = true)
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun resetSessionOnEntry(initialCategory: MediaItemCategory? = null) {
        VaultSecurityUtil.refresh()
        _enteredPin.value = ""
        _pinError.value = null
        pendingFirstPin = ""
        returnToSecurityAfterPin = false
        inOnboardingFlow = false
        _isMultiSelectMode.value = false
        _selectedIds.value = emptySet()
        _isSearchExpanded.value = false
        _searchQuery.value = ""
        _biometricAutoPromptConsumed.value = false
        _pendingEccMirrorRestore.value = false
        _pendingRestoreUri.value = null
        _restorePinError.value = null
        if (initialCategory != null) {
            _activeCategory.value = initialCategory
        }
        _isPinProcessing.value = false
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { VaultEccMirror.detectAndHealOnStartup(appContext) }
            if (!VaultSecurityUtil.isLockRequired() && !VaultSecurityUtil.isFirstOpen()) {
                VaultCryptoEngine.unlockIfNoLockRequired(appContext)
                MediaLibraryActions.migratePlaintextVaultIfNeeded(appContext)
                VaultCryptoEngine.recoverMissingDatabaseEntriesFromIndex(appContext)
            }
        }
        _stage.value = initialStage()
    }

    private fun initialStage(): VaultStage =
        when {
            VaultSecurityUtil.isFirstOpen() -> {
                inOnboardingFlow = true
                VaultStage.OnboardingIntro
            }
            VaultSecurityUtil.isLockRequired() -> VaultStage.EnterPin
            else -> {
                if (VaultSecurityUtil.isOnboardingPending()) {
                    VaultSecurityUtil.setOnboardingCompleted(true)
                }
                VaultStage.Unlocked
            }
        }

    fun startOnboardingPinSetup() {
        _enteredPin.value = ""
        _pinError.value = null
        pendingFirstPin = ""
        returnToSecurityAfterPin = false
        inOnboardingFlow = true
        _stage.value = VaultStage.CreatePin
    }

    fun markBiometricAutoPromptConsumed() {
        _biometricAutoPromptConsumed.value = true
    }

    fun onDigitPressed(digit: Int) {
        if (_isPinProcessing.value || digit !in 0..9) return
        val current = _enteredPin.value
        if (current.length >= 4) return
        _pinError.value = null
        val updated = current + digit.toString()
        _enteredPin.value = updated
        if (updated.length == 4) {
            handleCompletedPin(updated)
        }
    }

    fun onBackspacePressed() {
        if (_isPinProcessing.value) return
        _pinError.value = null
        _enteredPin.update { if (it.isNotEmpty()) it.dropLast(1) else it }
    }

    private fun handleCompletedPin(pin: String) {
        when (_stage.value) {
            VaultStage.CreatePin -> {
                pendingFirstPin = pin
                _enteredPin.value = ""
                _stage.value = VaultStage.ConfirmCreatePin
            }

            VaultStage.ConfirmCreatePin -> {
                if (pin == pendingFirstPin) {
                    _isPinProcessing.value = true
                    viewModelScope.launch {
                        try {
                            withContext(Dispatchers.Default) {
                                VaultSecurityUtil.savePin(pin)
                                VaultCryptoEngine.recoverMissingDatabaseEntriesFromIndex(appContext)
                                VaultCryptoEngine.syncVaultIndexAndScheduleMirror(appContext)
                            }
                            pendingFirstPin = ""
                            _enteredPin.value = ""
                            _messages.tryEmit(appContext.getString(R.string.vault_pin_saved))
                            _stage.value =
                                if (returnToSecurityAfterPin) {
                                    returnToSecurityAfterPin = false
                                    inOnboardingFlow = false
                                    VaultSecurityUtil.setOnboardingCompleted(true)
                                    VaultStage.SecuritySettings
                                } else {
                                    inOnboardingFlow = false
                                    VaultSecurityUtil.setOnboardingCompleted(true)
                                    VaultStage.Unlocked
                                }
                        } finally {
                            _isPinProcessing.value = false
                        }
                    }
                } else {
                    pendingFirstPin = ""
                    _enteredPin.value = ""
                    _pinError.value = appContext.getString(R.string.vault_pin_mismatch)
                    _stage.value = VaultStage.CreatePin
                }
            }

            VaultStage.EnterPin -> {
                _isPinProcessing.value = true
                viewModelScope.launch {
                    try {
                        val verified =
                            withContext(Dispatchers.Default) {
                                VaultSecurityUtil.verifyPin(pin)
                            }
                        if (verified) {
                            _enteredPin.value = ""
                            _pinError.value = null
                            if (VaultSecurityUtil.isOnboardingPending()) {
                                VaultSecurityUtil.setOnboardingCompleted(true)
                            }
                            launch(Dispatchers.IO) {
                                MediaLibraryActions.migratePlaintextVaultIfNeeded(appContext)
                                VaultCryptoEngine.recoverMissingDatabaseEntriesFromIndex(appContext)
                            }
                            _stage.value = VaultStage.Unlocked
                        } else {
                            _enteredPin.value = ""
                            _pinError.value = appContext.getString(R.string.vault_pin_incorrect)
                        }
                    } finally {
                        _isPinProcessing.value = false
                    }
                }
            }

            VaultStage.ChangePin -> {
                pendingFirstPin = pin
                _enteredPin.value = ""
                _stage.value = VaultStage.ConfirmChangePin
            }

            VaultStage.ConfirmChangePin -> {
                if (pin == pendingFirstPin) {
                    _isPinProcessing.value = true
                    viewModelScope.launch {
                        try {
                            withContext(Dispatchers.Default) {
                                VaultSecurityUtil.savePin(pin)
                                VaultCryptoEngine.syncVaultIndexAndScheduleMirror(appContext)
                            }
                            pendingFirstPin = ""
                            _enteredPin.value = ""
                            _stage.value = VaultStage.SecuritySettings
                            _messages.tryEmit(appContext.getString(R.string.vault_pin_updated))
                        } finally {
                            _isPinProcessing.value = false
                        }
                    }
                } else {
                    pendingFirstPin = ""
                    _enteredPin.value = ""
                    _pinError.value = appContext.getString(R.string.vault_pin_mismatch)
                    _stage.value = VaultStage.ChangePin
                }
            }

            VaultStage.OnboardingIntro,
            VaultStage.Unlocked,
            VaultStage.SecuritySettings -> Unit
        }
    }

    fun onBiometricSucceeded() {
        if (_isPinProcessing.value) return
        _isPinProcessing.value = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.Default) {
                    VaultSecurityUtil.onBiometricUnlocked()
                }
                _enteredPin.value = ""
                _pinError.value = null
                if (VaultSecurityUtil.isOnboardingPending()) {
                    VaultSecurityUtil.setOnboardingCompleted(true)
                }
                launch(Dispatchers.IO) {
                    MediaLibraryActions.migratePlaintextVaultIfNeeded(appContext)
                    VaultCryptoEngine.recoverMissingDatabaseEntriesFromIndex(appContext)
                }
                _stage.value = VaultStage.Unlocked
            } finally {
                _isPinProcessing.value = false
            }
        }
    }

    fun onBiometricError(error: String) {
        if (error.isNotBlank()) {
            _messages.tryEmit(error)
        }
    }

    fun lockNow() {
        _isMultiSelectMode.value = false
        _selectedIds.value = emptySet()
        _isSearchExpanded.value = false
        _searchQuery.value = ""
        _enteredPin.value = ""
        _pinError.value = null
        _biometricAutoPromptConsumed.value = true
        VaultCryptoEngine.lockVaultInMemory()
        if (VaultSecurityUtil.isFirstOpen()) {
            returnToSecurityAfterPin = false
            inOnboardingFlow = true
            _stage.value = VaultStage.OnboardingIntro
        } else {
            VaultSecurityUtil.setPasswordEnabled(true)
            _stage.value = VaultStage.EnterPin
        }
    }

    fun openSecuritySettings() {
        _isMultiSelectMode.value = false
        _selectedIds.value = emptySet()
        _stage.value = VaultStage.SecuritySettings
    }

    fun closeSecuritySettings() {
        _stage.value = VaultStage.Unlocked
    }

    fun togglePasswordEnabled(enabled: Boolean) {
        if (enabled && VaultSecurityUtil.isFirstOpen()) {
            _enteredPin.value = ""
            _pinError.value = null
            pendingFirstPin = ""
            returnToSecurityAfterPin = true
            _stage.value = VaultStage.CreatePin
        } else {
            VaultSecurityUtil.setPasswordEnabled(enabled)
        }
    }

    fun startChangePassword() {
        _enteredPin.value = ""
        _pinError.value = null
        pendingFirstPin = ""
        _stage.value = VaultStage.ChangePin
    }

    fun cancelPinChangeOrCreation(): Boolean {
        if (_isPinProcessing.value) return true
        _enteredPin.value = ""
        _pinError.value = null
        pendingFirstPin = ""
        return when (_stage.value) {
            VaultStage.ChangePin,
            VaultStage.ConfirmChangePin -> {
                _stage.value = VaultStage.SecuritySettings
                true
            }
            VaultStage.CreatePin,
            VaultStage.ConfirmCreatePin -> {
                when {
                    returnToSecurityAfterPin -> {
                        returnToSecurityAfterPin = false
                        _stage.value = VaultStage.SecuritySettings
                        true
                    }
                    inOnboardingFlow -> {
                        _stage.value = VaultStage.OnboardingIntro
                        true
                    }
                    else -> false
                }
            }
            else -> false
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        VaultSecurityUtil.setBiometricEnabled(enabled)
    }

    fun selectCategory(category: MediaItemCategory) {
        _activeCategory.value = category
    }

    fun toggleSearchExpanded() {
        val next = !_isSearchExpanded.value
        _isSearchExpanded.value = next
        if (!next) _searchQuery.value = ""
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun enterMultiSelectMode() {
        _isMultiSelectMode.value = true
        _selectedIds.value = emptySet()
    }

    fun exitMultiSelectMode() {
        _isMultiSelectMode.value = false
        _selectedIds.value = emptySet()
    }

    fun toggleSelection(id: Int) {
        _selectedIds.update { current -> if (id in current) current - id else current + id }
    }

    fun toggleSelectAllVisible() {
        val visible = visibleVaultItems.value.map { it.info.id }.toSet()
        if (visible.isEmpty()) return
        _selectedIds.update { current ->
            if (visible.all { it in current }) current - visible else current + visible
        }
    }

    fun importFiles(uris: List<Uri>, category: MediaItemCategory) {
        if (uris.isEmpty()) return
        _activeCategory.value = category
        viewModelScope.launch {
            _isImporting.value = true
            val outcome = MediaLibraryActions.importMediaIntoVault(appContext, uris, category)
            _isImporting.value = false
            if (outcome.importedCount > 0) {
                _messages.tryEmit(
                    appContext.resources.getQuantityString(
                        R.plurals.vault_locked_items_count,
                        outcome.importedCount,
                        outcome.importedCount,
                    )
                )
                MediaLibraryActions.createMediaStoreDeleteIntentSender(
                    appContext,
                    outcome.pendingDeleteUris,
                )?.let { sender -> _pendingDeleteRequests.tryEmit(sender) }
            } else {
                _messages.tryEmit(appContext.getString(R.string.vault_import_failed))
            }
        }
    }

    fun exportEncryptedBackup(destUri: Uri) {
        if (_backupBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _backupBusy.value = true
            VaultCryptoEngine.exportEncryptedBackup(appContext, destUri)
                .onSuccess { count ->
                    _messages.tryEmit(appContext.getString(R.string.vault_backup_export_done, count))
                }
                .onFailure {
                    _messages.tryEmit(appContext.getString(R.string.vault_backup_export_failed))
                }
            _backupBusy.value = false
        }
    }

    fun requestRestoreFromUri(uri: Uri) {
        _restorePinError.value = null
        _pendingEccMirrorRestore.value = false
        _pendingRestoreUri.value = uri
    }

    fun requestRestoreFromEccMirror() {
        _restorePinError.value = null
        _pendingRestoreUri.value = null
        _pendingEccMirrorRestore.value = true
    }

    fun scanEccMirrorFromTreeUri(uri: Uri) {
        if (_backupBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _backupBusy.value = true
            val status = VaultEccMirror.scanAndCacheFromTreeUri(appContext, uri)
            _backupBusy.value = false
            if (status.hasMirror && status.itemCount > 0) {
                _restorePinError.value = null
                _pendingRestoreUri.value = null
                _pendingEccMirrorRestore.value = true
            } else {
                _messages.tryEmit(appContext.getString(R.string.vault_ecc_mirror_none_found))
            }
        }
    }

    fun dismissRestoreDialog() {
        _restorePinError.value = null
        _pendingRestoreUri.value = null
        _pendingEccMirrorRestore.value = false
    }

    fun confirmRestoreWithPin(pin: String) {
        val useEccMirror = _pendingEccMirrorRestore.value
        val targetUri = _pendingRestoreUri.value
        if (!useEccMirror && targetUri == null) return
        if (_backupBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _backupBusy.value = true
            _restorePinError.value = null
            if (useEccMirror) {
                VaultEccMirror.restoreFromMirrorWithPin(appContext, pin)
                    .onSuccess { count ->
                        _pendingEccMirrorRestore.value = false
                        inOnboardingFlow = false
                        returnToSecurityAfterPin = false
                        VaultSecurityUtil.refresh()
                        MediaLibraryActions.migratePlaintextVaultIfNeeded(appContext)
                        _stage.value = VaultStage.Unlocked
                        _messages.tryEmit(
                            appContext.getString(R.string.vault_ecc_mirror_restored, count)
                        )
                    }
                    .onFailure { err ->
                        if (err is WrongVaultPinException) {
                            _restorePinError.value = appContext.getString(R.string.vault_pin_incorrect)
                        } else {
                            _pendingEccMirrorRestore.value = false
                            _messages.tryEmit(
                                appContext.getString(R.string.vault_backup_restore_failed)
                            )
                        }
                    }
            } else if (targetUri != null) {
                VaultCryptoEngine.restoreEncryptedBackup(appContext, targetUri, pin)
                    .onSuccess { count ->
                        _pendingRestoreUri.value = null
                        inOnboardingFlow = false
                        returnToSecurityAfterPin = false
                        VaultSecurityUtil.refresh()
                        MediaLibraryActions.migratePlaintextVaultIfNeeded(appContext)
                        _stage.value = VaultStage.Unlocked
                        _messages.tryEmit(
                            appContext.getString(R.string.vault_backup_restore_done, count)
                        )
                    }
                    .onFailure { err ->
                        if (err is WrongVaultPinException) {
                            _restorePinError.value = appContext.getString(R.string.vault_pin_incorrect)
                        } else {
                            _pendingRestoreUri.value = null
                            _messages.tryEmit(
                                appContext.getString(R.string.vault_backup_restore_failed)
                            )
                        }
                    }
            }
            _backupBusy.value = false
        }
    }

    fun unlockItem(item: VaultMediaItem) {
        viewModelScope.launch {
            val count = MediaLibraryActions.unlockVaultItems(appContext, listOf(item.info))
            if (count > 0) {
                _messages.tryEmit(appContext.getString(R.string.vault_unlocked_single))
            }
        }
    }

    fun unlockSelected() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        val targets = allVaultItems.value.filter { it.info.id in ids }.map { it.info }
        exitMultiSelectMode()
        viewModelScope.launch {
            val count = MediaLibraryActions.unlockVaultItems(appContext, targets)
            _messages.tryEmit(
                appContext.resources.getQuantityString(
                    R.plurals.vault_unlocked_items_count,
                    count,
                    count,
                )
            )
        }
    }

    fun moveItemToTrash(item: VaultMediaItem) {
        viewModelScope.launch {
            MediaLibraryActions.moveItemsToTrash(
                appContext,
                listOf(item.info.copy(isVaulted = false)),
            )
            _messages.tryEmit(appContext.getString(R.string.play_moved_to_trash))
        }
    }

    fun moveSelectedToTrash() {
        val ids = _selectedIds.value
        if (ids.isEmpty()) return
        val targets =
            allVaultItems.value
                .filter { it.info.id in ids }
                .map { it.info.copy(isVaulted = false) }
        exitMultiSelectMode()
        viewModelScope.launch {
            val count = MediaLibraryActions.moveItemsToTrash(appContext, targets)
            _messages.tryEmit(
                if (count <= 1) appContext.getString(R.string.play_moved_to_trash)
                else appContext.getString(R.string.play_moved_items_to_trash, count)
            )
        }
    }

    private fun enqueueMissingMetadata(items: List<DownloadedVideoInfo>) {
        val pending =
            items.filter { info ->
                !enrichedIds.contains(info.id) &&
                    (info.fileSizeBytes <= 0L ||
                        (info.mediaCategory() != MediaItemCategory.Picture &&
                            info.durationSeconds <= 0))
            }
        if (pending.isEmpty()) return
        pending.forEach { enrichedIds.add(it.id) }
        viewModelScope.launch(Dispatchers.IO) {
            val semaphore = Semaphore(4)
            val results =
                pending
                    .map { info ->
                        async {
                            semaphore.withPermit {
                                info to MediaLibraryActions.extractLocalMediaMetadata(appContext, info)
                            }
                        }
                    }
                    .awaitAll()
            val map = LinkedHashMap<Int, LocalMediaMetadata>(pending.size)
            val updates = mutableListOf<DownloadedVideoInfo>()
            results.forEach { (info, meta) ->
                map[info.id] = meta
                if (
                    meta.fileSizeBytes != info.fileSizeBytes ||
                        meta.durationSeconds != info.durationSeconds ||
                        meta.qualityTag != info.qualityTag
                ) {
                    updates +=
                        info.copy(
                            fileSizeBytes = meta.fileSizeBytes,
                            durationSeconds = meta.durationSeconds,
                            qualityTag = meta.qualityTag,
                        )
                }
            }
            metadataCache.update { it + map }
            if (updates.isNotEmpty()) {
                runCatching { DatabaseUtil.updateInfoList(updates) }
            }
        }
    }
}
