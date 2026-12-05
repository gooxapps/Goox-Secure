package com.example.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.config.AppConfig
import com.example.data.api.ApiResult
import com.example.data.local.StoredAppPreferences
import com.example.data.repository.CompanionRepository
import com.example.data.repository.ConnectionTestResult
import com.example.data.repository.OperationFeedback
import com.example.domain.ConnectionState
import com.example.domain.ConsentState
import com.example.domain.DeviceHealthSnapshot
import com.example.domain.EnterprisePolicyState
import com.example.domain.EnterpriseRole
import com.example.domain.InstalledAppSummary
import com.example.domain.LocalAuditRecord
import com.example.domain.LocationPrecision
import com.example.domain.ManagementMode
import com.example.domain.PendingLinkConfirmation
import com.example.domain.ScreenLockPolicyLevel
import com.example.enterprise.EnterpriseDeviceCapabilities
import com.example.security.SessionCredentials
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PairingAuthMode {
    CODE_OR_QR,
    ACCOUNT_SIGN_IN,
}

enum class CompanionTab {
    STATUS,
    ENTERPRISE,
    CONSENTS,
    PRIVACY,
}

data class PermissionRationaleRequest(
    val title: String,
    val body: String,
    val permissions: List<String>,
    val purposeTag: String,
)

enum class EnterpriseConfirmationAction {
    SCREEN_LOCK_HIGH,
    SCREEN_LOCK_MEDIUM,
    SCREEN_LOCK_NONE,
    CAMERA_DISABLE,
    CAMERA_ENABLE,
    USB_DISABLE,
    USB_ENABLE,
    REMOTE_LOCK,
    MANAGED_WIPE,
}

data class EnterpriseConfirmationDialogState(
    val action: EnterpriseConfirmationAction,
    val title: String,
    val body: String,
    val requirement: String,
    val isDestructive: Boolean = false,
)

data class CompanionUiState(
    val isInitialized: Boolean = false,
    val disclosureAccepted: Boolean = false,
    val onboardingStep: Int = 0, // 0..4 stepped one-by-one flow (never "Allow all")
    val managementMode: ManagementMode = ManagementMode.PERSONAL_COMPANION,
    val session: SessionCredentials? = null,
    val pendingLink: PendingLinkConfirmation? = null,
    val activeTab: CompanionTab = CompanionTab.STATUS,
    val serverUrlInput: String = "",
    val isTestingConnection: Boolean = false,
    val connectionTestResult: ConnectionTestResult? = null,
    val pairingMode: PairingAuthMode = PairingAuthMode.CODE_OR_QR,
    val pairingCodeInput: String = "",
    val signInEmail: String = "",
    val signInPassword: String = "",
    val deviceNameInput: String = "",
    val showQrScanner: Boolean = false,
    val showCameraRationaleDialog: Boolean = false,
    val isPairingBusy: Boolean = false,
    val pairingError: String? = null,
    val consentState: ConsentState = ConsentState(),
    val enterprisePolicyState: EnterprisePolicyState = EnterprisePolicyState(),
    val enterpriseCapabilities: EnterpriseDeviceCapabilities = EnterpriseDeviceCapabilities(
        role = EnterpriseRole.UNENROLLED,
        cameraRestricted = false,
        usbTransferRestricted = false,
        supportsScreenLockPolicy = false,
        supportsCameraRestriction = false,
        supportsUsbRestriction = false,
        supportsAppRestrictions = false,
        supportsManagedWifi = false,
        supportsRemoteLock = false,
        supportsManagedWipe = false,
    ),
    val visibleApps: List<InstalledAppSummary> = emptyList(),
    val connectionState: ConnectionState = ConnectionState.OFFLINE,
    val latestHealth: DeviceHealthSnapshot? = null,
    val lastSuccessfulSyncEpochMs: Long? = null,
    val pendingQueueCount: Int = 0,
    val recentAudits: List<LocalAuditRecord> = emptyList(),
    val hasCoarseLocation: Boolean = false,
    val hasFineLocation: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val locationDeniedNoticeVisible: Boolean = false,
    val isSyncBusy: Boolean = false,
    val snackbarMessage: String? = null,
    val pendingPermissionRationale: PermissionRationaleRequest? = null,
    val pendingEnterpriseConfirmation: EnterpriseConfirmationDialogState? = null,
    val showAppInventoryConfirmDialog: Boolean = false,
    val showWifiConfigDialog: Boolean = false,
    val showAppRestrictionDialog: Boolean = false,
    val showUnlinkDialog: Boolean = false,
    val showDeleteDataDialog: Boolean = false,
    val showExportDialog: Boolean = false,
    val exportInstructionsText: String? = null,
    val apiBaseUrl: String = "",
    val privacyPolicyUrl: String = "",
    val supportUrl: String = "",
)

class CompanionViewModel(
    private val repository: CompanionRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CompanionUiState(
            serverUrlInput = repository.serverUrlFlow.value,
            deviceNameInput = repository.defaultDeviceName(),
            apiBaseUrl = repository.serverUrlFlow.value,
            privacyPolicyUrl = repository.appConfig.privacyPolicyUrl,
            supportUrl = repository.appConfig.supportUrl,
            hasCoarseLocation = repository.hasCoarseLocationPermission(),
            hasFineLocation = repository.hasFineLocationPermission(),
            hasNotificationPermission = repository.hasNotificationPermission(),
            enterpriseCapabilities = repository.enterpriseCapabilitiesFlow.value,
        ),
    )
    val uiState: StateFlow<CompanionUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val baseFlow = combine(
                repository.preferencesFlow,
                repository.sessionFlow,
                repository.connectionStateFlow,
                repository.latestHealthFlow,
                repository.pendingQueueCount,
            ) { prefs, session, conn, health, queueCount ->
                CoreSnapshot(prefs, session, conn, health, queueCount)
            }

            combine(
                baseFlow,
                repository.enterpriseCapabilitiesFlow,
                repository.visibleAppInventoryFlow,
                repository.serverUrlFlow,
                repository.connectionTestFeedbackFlow,
            ) { core, caps, apps, serverUrl, testResult ->
                UiSnapshot(core, caps, apps, serverUrl, testResult)
            }.collect { snap ->
                val core = snap.core
                _uiState.update { current ->
                    current.copy(
                        isInitialized = true,
                        disclosureAccepted = core.prefs.disclosureAccepted,
                        managementMode = core.prefs.managementMode,
                        session = core.session,
                        consentState = core.prefs.consentState,
                        enterprisePolicyState = core.prefs.enterprisePolicyState,
                        enterpriseCapabilities = snap.caps,
                        visibleApps = snap.apps,
                        connectionState = if (core.prefs.consentState.collectionPaused) {
                            ConnectionState.PAUSED
                        } else {
                            core.connectionState
                        },
                        latestHealth = core.health,
                        lastSuccessfulSyncEpochMs = core.prefs.lastSuccessfulSyncEpochMs,
                        pendingQueueCount = core.queueCount,
                        recentAudits = core.prefs.recentAuditRecords,
                        apiBaseUrl = snap.serverUrl,
                        connectionTestResult = snap.connectionTestResult,
                    )
                }
            }
        }
    }

    private data class CoreSnapshot(
        val prefs: StoredAppPreferences,
        val session: SessionCredentials?,
        val connectionState: ConnectionState,
        val health: DeviceHealthSnapshot,
        val queueCount: Int,
    )

    private data class UiSnapshot(
        val core: CoreSnapshot,
        val caps: EnterpriseDeviceCapabilities,
        val apps: List<InstalledAppSummary>,
        val serverUrl: String,
        val connectionTestResult: ConnectionTestResult?,
    )

    fun refreshRuntimeStatus() {
        repository.refreshDeviceHealthSnapshot()
        repository.refreshEnterpriseCapabilities()
        if (_uiState.value.consentState.appInventoryEnabled) {
            repository.refreshVisibleAppInventory()
        }
        _uiState.update {
            it.copy(
                hasCoarseLocation = repository.hasCoarseLocationPermission(),
                hasFineLocation = repository.hasFineLocationPermission(),
                hasNotificationPermission = repository.hasNotificationPermission(),
            )
        }
    }

    fun selectTab(tab: CompanionTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    // --- Mode & Stepped One-by-One Onboarding (No "Allow all" button) ---

    fun selectManagementMode(mode: ManagementMode) {
        viewModelScope.launch {
            repository.selectManagementMode(mode)
            _uiState.update {
                it.copy(snackbarMessage = "Active mode set to ${mode.displayName}.")
            }
        }
    }

    fun advanceOnboardingStep(stepName: String, accepted: Boolean) {
        viewModelScope.launch {
            repository.recordOnboardingStep(stepName, accepted)
            val currentStep = _uiState.value.onboardingStep
            if (currentStep >= TOTAL_ONBOARDING_STEPS - 1) {
                repository.acceptDisclosure()
            } else {
                _uiState.update { it.copy(onboardingStep = currentStep + 1) }
            }
        }
    }

    fun previousOnboardingStep() {
        _uiState.update { it.copy(onboardingStep = (it.onboardingStep - 1).coerceAtLeast(0)) }
    }

    fun completeOnboardingHealthStep(enableHealth: Boolean) {
        viewModelScope.launch {
            repository.updateConsents { it.withDeviceHealth(enableHealth) }
            repository.recordOnboardingStep("Device Health Telemetry", enableHealth)
            _uiState.update { it.copy(onboardingStep = 2) }
        }
    }

    fun completeOnboardingLocationStepDeclined() {
        viewModelScope.launch {
            repository.updateConsents { it.withLocation(false) }
            repository.recordOnboardingStep("Optional Location", false)
            _uiState.update {
                it.copy(
                    onboardingStep = 3,
                    locationDeniedNoticeVisible = true,
                )
            }
        }
    }

    fun completeOnboardingModeSpecificStep(enableAppInventory: Boolean) {
        viewModelScope.launch {
            if (_uiState.value.managementMode == ManagementMode.PERSONAL_COMPANION) {
                repository.updateConsents { it.withAppInventory(enableAppInventory) }
                repository.recordOnboardingStep("Scoped App Inventory", enableAppInventory)
            } else {
                repository.refreshEnterpriseCapabilities()
                repository.recordOnboardingStep("Android Enterprise Provisioning", enableAppInventory)
            }
            _uiState.update { it.copy(onboardingStep = 4) }
        }
    }

    fun finishOnboardingNotificationsStep(accepted: Boolean) {
        viewModelScope.launch {
            repository.recordOnboardingStep("Visible Alert Notifications", accepted)
            repository.acceptDisclosure()
        }
    }

    fun buildWorkProfileIntent(): Intent? {
        val orgName = _uiState.value.enterprisePolicyState.organizationName.ifBlank { "GOOX Secure" }
        return repository.buildWorkProfileProvisioningIntent(orgName)
    }

    fun acceptDisclosure() {
        viewModelScope.launch {
            repository.acceptDisclosure()
        }
    }

    // --- Pairing & Explicit Confirmation ---

    fun updateServerUrlInput(value: String) {
        _uiState.update {
            it.copy(
                serverUrlInput = value,
                connectionTestResult = null,
                pairingError = null,
            )
        }
    }

    fun testServerConnection() {
        if (_uiState.value.isTestingConnection) return
        val currentInput = _uiState.value.serverUrlInput
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingConnection = true, pairingError = null) }
            repository.testServerConnection(currentInput)
            _uiState.update {
                it.copy(
                    isTestingConnection = false,
                    serverUrlInput = repository.serverUrlFlow.value,
                )
            }
        }
    }

    fun setPairingMode(mode: PairingAuthMode) {
        _uiState.update { it.copy(pairingMode = mode, pairingError = null) }
    }

    fun updatePairingCode(value: String) {
        _uiState.update { it.copy(pairingCodeInput = value, pairingError = null) }
    }

    fun updateSignInEmail(value: String) {
        _uiState.update { it.copy(signInEmail = value, pairingError = null) }
    }

    fun updateSignInPassword(value: String) {
        _uiState.update { it.copy(signInPassword = value, pairingError = null) }
    }

    fun updateDeviceName(value: String) {
        _uiState.update { it.copy(deviceNameInput = value, pairingError = null) }
    }

    fun requestOpenQrScanner() {
        if (repository.hasCameraPermission()) {
            _uiState.update { it.copy(showQrScanner = true, showCameraRationaleDialog = false, pairingError = null) }
        } else {
            _uiState.update { it.copy(showCameraRationaleDialog = true, pairingError = null) }
        }
    }

    fun dismissCameraRationale(declinedByUser: Boolean) {
        _uiState.update {
            it.copy(
                showCameraRationaleDialog = false,
                pairingError = if (declinedByUser) {
                    "Camera permission declined — you can still type or paste your pairing code below."
                } else {
                    it.pairingError
                },
            )
        }
        if (declinedByUser) {
            viewModelScope.launch {
                repository.recordPermissionChange(PURPOSE_PAIRING_QR_CAMERA, granted = false)
            }
        }
    }

    fun onCameraPermissionResult(granted: Boolean) {
        _uiState.update {
            it.copy(
                showCameraRationaleDialog = false,
                showQrScanner = granted,
                pairingError = if (granted) {
                    null
                } else {
                    "Camera permission declined — you can still type or paste your pairing code below."
                },
            )
        }
        viewModelScope.launch {
            repository.recordPermissionChange(PURPOSE_PAIRING_QR_CAMERA, granted = granted)
        }
    }

    fun closeQrScanner() {
        _uiState.update { it.copy(showQrScanner = false) }
    }

    fun onQrCodeScanned(rawPayload: String) {
        _uiState.update {
            it.copy(
                pairingMode = PairingAuthMode.CODE_OR_QR,
                pairingCodeInput = rawPayload.trim(),
                showQrScanner = false,
                pairingError = null,
            )
        }
        submitPairingClaim()
    }

    fun submitPairingClaim() {
        val state = _uiState.value
        if (state.isPairingBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isPairingBusy = true, pairingError = null) }
            val urlFeedback = repository.updateServerUrl(state.serverUrlInput)
            if (urlFeedback is OperationFeedback.Error) {
                _uiState.update { it.copy(isPairingBusy = false, pairingError = urlFeedback.message) }
                return@launch
            }
            val result = when (state.pairingMode) {
                PairingAuthMode.CODE_OR_QR -> repository.claimPairingCode(
                    rawInput = state.pairingCodeInput,
                    deviceName = state.deviceNameInput,
                )
                PairingAuthMode.ACCOUNT_SIGN_IN -> repository.signInAndClaim(
                    email = state.signInEmail,
                    password = state.signInPassword,
                    deviceName = state.deviceNameInput,
                )
            }
            when (result) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(
                        isPairingBusy = false,
                        pendingLink = result.data,
                        signInPassword = "",
                        pairingError = null,
                    )
                }
                is ApiResult.ValidationError -> _uiState.update {
                    it.copy(isPairingBusy = false, pairingError = result.message)
                }
                is ApiResult.HttpError -> _uiState.update {
                    it.copy(isPairingBusy = false, pairingError = result.message)
                }
                is ApiResult.NetworkError -> _uiState.update {
                    it.copy(isPairingBusy = false, pairingError = result.message)
                }
                is ApiResult.Unauthorized -> _uiState.update {
                    it.copy(isPairingBusy = false, pairingError = result.message)
                }
            }
        }
    }

    fun confirmPendingLink() {
        val pending = _uiState.value.pendingLink ?: return
        if (_uiState.value.isPairingBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isPairingBusy = true, pairingError = null) }
            when (val result = repository.confirmDeviceLink(pending)) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(
                        isPairingBusy = false,
                        pendingLink = null,
                        pairingCodeInput = "",
                        signInPassword = "",
                        activeTab = CompanionTab.STATUS,
                        snackbarMessage = "Device linked to ${result.data.accountEmail}.",
                    )
                }
                is ApiResult.ValidationError -> _uiState.update {
                    it.copy(isPairingBusy = false, pairingError = result.message)
                }
                is ApiResult.HttpError -> _uiState.update {
                    it.copy(isPairingBusy = false, pairingError = result.message)
                }
                is ApiResult.NetworkError -> _uiState.update {
                    it.copy(isPairingBusy = false, pairingError = result.message)
                }
                is ApiResult.Unauthorized -> _uiState.update {
                    it.copy(isPairingBusy = false, pairingError = result.message)
                }
            }
        }
    }

    fun cancelPendingLink() {
        _uiState.update { it.copy(pendingLink = null, pairingError = null) }
    }

    // --- Consents & Permissions ---

    fun toggleCollectionPaused() {
        val nextPaused = !_uiState.value.consentState.collectionPaused
        viewModelScope.launch {
            val feedback = repository.setCollectionPaused(nextPaused)
            showFeedback(feedback)
        }
    }

    fun setDeviceHealthEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val feedback = repository.updateConsents { it.withDeviceHealth(enabled) }
            showFeedback(feedback)
        }
    }

    fun setSecurityEventsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val feedback = repository.updateConsents { it.withSecurityEvents(enabled) }
            showFeedback(feedback)
        }
    }

    fun requestAppInventoryToggle(enabled: Boolean) {
        if (!enabled) {
            viewModelScope.launch {
                val feedback = repository.updateConsents { it.withAppInventory(false) }
                showFeedback(feedback)
            }
        } else {
            _uiState.update { it.copy(showAppInventoryConfirmDialog = true) }
        }
    }

    fun confirmEnableAppInventory() {
        _uiState.update { it.copy(showAppInventoryConfirmDialog = false) }
        viewModelScope.launch {
            val feedback = repository.updateConsents { it.withAppInventory(true) }
            showFeedback(feedback)
        }
    }

    fun dismissAppInventoryConfirmDialog() {
        _uiState.update { it.copy(showAppInventoryConfirmDialog = false) }
    }

    fun setLocationEnabled(enabled: Boolean) {
        if (!enabled) {
            viewModelScope.launch {
                val feedback = repository.updateConsents { it.withLocation(false) }
                _uiState.update { it.copy(locationDeniedNoticeVisible = false) }
                showFeedback(feedback)
            }
            return
        }

        if (repository.hasAnyLocationPermission()) {
            viewModelScope.launch {
                val feedback = repository.updateConsents { it.withLocation(true) }
                showFeedback(feedback)
            }
        } else {
            _uiState.update {
                it.copy(
                    pendingPermissionRationale = PermissionRationaleRequest(
                        title = "Allow Approximate Location?",
                        body = "GOOX Secure requests approximate location first so your dashboard can see general area status. You can decline precise or background location and continue in reduced-functionality mode.",
                        permissions = listOf(android.Manifest.permission.ACCESS_COARSE_LOCATION),
                        purposeTag = PURPOSE_ENABLE_LOCATION_APPROX,
                    ),
                )
            }
        }
    }

    fun setLocationPrecision(precision: LocationPrecision) {
        if (precision == LocationPrecision.APPROXIMATE || repository.hasFineLocationPermission()) {
            viewModelScope.launch {
                val feedback = repository.updateConsents { it.withLocationPrecision(precision) }
                showFeedback(feedback)
            }
        } else {
            _uiState.update {
                it.copy(
                    pendingPermissionRationale = PermissionRationaleRequest(
                        title = "Allow Precise Location?",
                        body = "Precise location is optional. If you decline, GOOX Secure keeps using approximate location (or none if declined).",
                        permissions = listOf(
                            android.Manifest.permission.ACCESS_COARSE_LOCATION,
                            android.Manifest.permission.ACCESS_FINE_LOCATION,
                        ),
                        purposeTag = PURPOSE_ENABLE_LOCATION_PRECISE,
                    ),
                )
            }
        }
    }

    fun setContinuousLocationEnabled(enabled: Boolean) {
        if (!enabled) {
            viewModelScope.launch {
                val feedback = repository.setContinuousLocationEnabled(false)
                showFeedback(feedback)
            }
            return
        }

        val needsNotification = !repository.hasNotificationPermission() &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
        val needsLocation = !repository.hasAnyLocationPermission()

        if (needsLocation || needsNotification) {
            val perms = buildList {
                if (needsLocation) add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                if (needsNotification) add(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            _uiState.update {
                it.copy(
                    pendingPermissionRationale = PermissionRationaleRequest(
                        title = "Continuous Foreground Location",
                        body = "Continuous location runs as a visible Android foreground service with an ongoing notification that cannot be hidden. Grant location and notification permissions to display this status notice.",
                        permissions = perms,
                        purposeTag = PURPOSE_CONTINUOUS_LOCATION,
                    ),
                )
            }
        } else {
            viewModelScope.launch {
                val feedback = repository.setContinuousLocationEnabled(true)
                showFeedback(feedback)
            }
        }
    }

    fun dismissPermissionRationale() {
        val pending = _uiState.value.pendingPermissionRationale
        _uiState.update {
            it.copy(
                pendingPermissionRationale = null,
                locationDeniedNoticeVisible = pending?.purposeTag?.contains("LOCATION") == true,
            )
        }
        if (pending != null) {
            viewModelScope.launch {
                repository.recordPermissionChange(pending.purposeTag, granted = false)
            }
        }
    }

    fun onSystemPermissionsResult(purposeTag: String, results: Map<String, Boolean>) {
        val coarseGranted = results[android.Manifest.permission.ACCESS_COARSE_LOCATION]
            ?: repository.hasCoarseLocationPermission()
        val fineGranted = results[android.Manifest.permission.ACCESS_FINE_LOCATION]
            ?: repository.hasFineLocationPermission()
        val notifGranted = results[android.Manifest.permission.POST_NOTIFICATIONS]
            ?: repository.hasNotificationPermission()

        _uiState.update {
            it.copy(
                pendingPermissionRationale = null,
                hasCoarseLocation = coarseGranted,
                hasFineLocation = fineGranted,
                hasNotificationPermission = notifGranted,
            )
        }

        viewModelScope.launch {
            val anyGranted = results.values.any { it }
            repository.recordPermissionChange(purposeTag, granted = anyGranted)

            when (purposeTag) {
                PURPOSE_ONBOARDING_LOCATION -> {
                    val granted = coarseGranted || fineGranted
                    repository.updateConsents {
                        it.withLocation(granted).withLocationPrecision(LocationPrecision.APPROXIMATE)
                    }
                    repository.recordOnboardingStep("Optional Location", granted)
                    _uiState.update {
                        it.copy(
                            onboardingStep = 3,
                            locationDeniedNoticeVisible = !granted,
                        )
                    }
                }

                PURPOSE_ONBOARDING_NOTIFICATIONS -> {
                    repository.recordOnboardingStep("Visible Alert Notifications", notifGranted)
                    repository.acceptDisclosure()
                }

                PURPOSE_ENABLE_LOCATION_APPROX -> {
                    if (coarseGranted || fineGranted) {
                        val feedback = repository.updateConsents {
                            it.withLocation(true).withLocationPrecision(LocationPrecision.APPROXIMATE)
                        }
                        _uiState.update { it.copy(locationDeniedNoticeVisible = false) }
                        showFeedback(feedback)
                    } else {
                        _uiState.update {
                            it.copy(
                                locationDeniedNoticeVisible = true,
                                snackbarMessage = "Location declined. GOOX Secure continues in reduced mode.",
                            )
                        }
                    }
                }

                PURPOSE_ENABLE_LOCATION_PRECISE -> {
                    if (fineGranted) {
                        val feedback = repository.updateConsents {
                            it.withLocation(true).withLocationPrecision(LocationPrecision.PRECISE)
                        }
                        showFeedback(feedback)
                    } else if (coarseGranted) {
                        val feedback = repository.updateConsents {
                            it.withLocation(true).withLocationPrecision(LocationPrecision.APPROXIMATE)
                        }
                        _uiState.update {
                            it.copy(snackbarMessage = "Precise location declined. Continuing with approximate location.")
                        }
                        showFeedback(feedback)
                    } else {
                        _uiState.update {
                            it.copy(
                                locationDeniedNoticeVisible = true,
                                snackbarMessage = "Location permission declined. Continuing without location.",
                            )
                        }
                    }
                }

                PURPOSE_CONTINUOUS_LOCATION -> {
                    if (coarseGranted || fineGranted) {
                        val feedback = repository.setContinuousLocationEnabled(true)
                        showFeedback(feedback)
                    } else {
                        _uiState.update {
                            it.copy(
                                locationDeniedNoticeVisible = true,
                                snackbarMessage = "Continuous location requires location permission. Remaining disabled.",
                            )
                        }
                    }
                }
            }
        }
    }

    // --- Enterprise Managed-Device Actions (Each requires explicit confirmation!) ---

    fun syncOrganizationPolicies() {
        if (_uiState.value.isSyncBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncBusy = true) }
            val feedback = repository.syncOrganizationPolicies()
            _uiState.update { it.copy(isSyncBusy = false) }
            showFeedback(feedback)
        }
    }

    fun requestEnterpriseConfirmation(action: EnterpriseConfirmationAction) {
        val dialog = when (action) {
            EnterpriseConfirmationAction.SCREEN_LOCK_HIGH -> EnterpriseConfirmationDialogState(
                action = action,
                title = "Apply High Screen-Lock Policy?",
                body = "Enforces Android's documented high-complexity PIN/password screen lock policy. This action is logged to the audit trail.",
                requirement = "Requires Android Enterprise Device Owner or Profile Owner (Android 12+).",
            )
            EnterpriseConfirmationAction.SCREEN_LOCK_MEDIUM -> EnterpriseConfirmationDialogState(
                action = action,
                title = "Apply Medium Screen-Lock Policy?",
                body = "Enforces Android's documented medium-complexity PIN/password screen lock policy. This action is logged to the audit trail.",
                requirement = "Requires Android Enterprise Device Owner or Profile Owner (Android 12+).",
            )
            EnterpriseConfirmationAction.SCREEN_LOCK_NONE -> EnterpriseConfirmationDialogState(
                action = action,
                title = "Clear Extra Screen-Lock Policy?",
                body = "Removes extra organization password complexity requirements imposed by GOOX Secure.",
                requirement = "Requires Android Enterprise Device Owner or Profile Owner (Android 12+).",
            )
            EnterpriseConfirmationAction.CAMERA_DISABLE -> EnterpriseConfirmationDialogState(
                action = action,
                title = "Restrict Device Camera?",
                body = "Disables camera access in the managed scope using DevicePolicyManager.setCameraDisabled. Users will see a visible management indicator.",
                requirement = "Requires Android Enterprise Device Owner or Profile Owner.",
            )
            EnterpriseConfirmationAction.CAMERA_ENABLE -> EnterpriseConfirmationDialogState(
                action = action,
                title = "Re-enable Device Camera?",
                body = "Restores camera access in the managed scope and logs the change.",
                requirement = "Requires Android Enterprise Device Owner or Profile Owner.",
            )
            EnterpriseConfirmationAction.USB_DISABLE -> EnterpriseConfirmationDialogState(
                action = action,
                title = "Restrict USB File Transfer?",
                body = "Applies Android's documented DISALLOW_USB_FILE_TRANSFER user restriction on company-owned devices.",
                requirement = "Requires Company-Owned Device Owner enrollment.",
            )
            EnterpriseConfirmationAction.USB_ENABLE -> EnterpriseConfirmationDialogState(
                action = action,
                title = "Allow USB File Transfer?",
                body = "Clears the DISALLOW_USB_FILE_TRANSFER restriction and records an audit event.",
                requirement = "Requires Company-Owned Device Owner enrollment.",
            )
            EnterpriseConfirmationAction.REMOTE_LOCK -> EnterpriseConfirmationDialogState(
                action = action,
                title = "Lock Managed Device Now?",
                body = "Locks the device screen immediately using DevicePolicyManager.lockNow() where supported.",
                requirement = "Requires Android Enterprise Device Owner or Profile Owner.",
            )
            EnterpriseConfirmationAction.MANAGED_WIPE -> EnterpriseConfirmationDialogState(
                action = action,
                title = "Wipe Managed Profile or Company Device?",
                body = "Permanently erases the managed work profile (Profile Owner) or company-owned device (Device Owner) via DevicePolicyManager.wipeData(). This cannot be undone.",
                requirement = "Requires Enterprise Mode + Device Owner or Profile Owner.",
                isDestructive = true,
            )
        }
        _uiState.update { it.copy(pendingEnterpriseConfirmation = dialog) }
    }

    fun dismissEnterpriseConfirmation() {
        _uiState.update { it.copy(pendingEnterpriseConfirmation = null) }
    }

    fun confirmEnterpriseAction() {
        val action = _uiState.value.pendingEnterpriseConfirmation?.action ?: return
        _uiState.update { it.copy(pendingEnterpriseConfirmation = null) }
        viewModelScope.launch {
            val feedback = when (action) {
                EnterpriseConfirmationAction.SCREEN_LOCK_HIGH -> repository.applyEnterpriseScreenLock(ScreenLockPolicyLevel.HIGH)
                EnterpriseConfirmationAction.SCREEN_LOCK_MEDIUM -> repository.applyEnterpriseScreenLock(ScreenLockPolicyLevel.MEDIUM)
                EnterpriseConfirmationAction.SCREEN_LOCK_NONE -> repository.applyEnterpriseScreenLock(ScreenLockPolicyLevel.NONE)
                EnterpriseConfirmationAction.CAMERA_DISABLE -> repository.setEnterpriseCameraRestricted(true)
                EnterpriseConfirmationAction.CAMERA_ENABLE -> repository.setEnterpriseCameraRestricted(false)
                EnterpriseConfirmationAction.USB_DISABLE -> repository.setEnterpriseUsbRestricted(true)
                EnterpriseConfirmationAction.USB_ENABLE -> repository.setEnterpriseUsbRestricted(false)
                EnterpriseConfirmationAction.REMOTE_LOCK -> repository.triggerEnterpriseRemoteLock()
                EnterpriseConfirmationAction.MANAGED_WIPE -> repository.triggerEnterpriseManagedWipe()
            }
            showFeedback(feedback)
        }
    }

    fun openWifiConfigDialog() = _uiState.update { it.copy(showWifiConfigDialog = true) }
    fun dismissWifiConfigDialog() = _uiState.update { it.copy(showWifiConfigDialog = false) }

    fun submitManagedWifi(ssid: String, passphrase: String, isWpa3: Boolean) {
        _uiState.update { it.copy(showWifiConfigDialog = false) }
        viewModelScope.launch {
            val feedback = repository.configureEnterpriseWifi(
                ssid = ssid,
                passphrase = passphrase.ifBlank { null },
                isWpa3 = isWpa3,
            )
            showFeedback(feedback)
        }
    }

    fun openAppRestrictionDialog() = _uiState.update { it.copy(showAppRestrictionDialog = true) }
    fun dismissAppRestrictionDialog() = _uiState.update { it.copy(showAppRestrictionDialog = false) }

    fun submitAppRestriction(packageName: String, restricted: Boolean) {
        _uiState.update { it.copy(showAppRestrictionDialog = false) }
        viewModelScope.launch {
            val feedback = repository.setEnterpriseAppRestricted(packageName, restricted)
            showFeedback(feedback)
        }
    }

    // --- Sync, Commands & Privacy Controls ---

    fun triggerManualSync() {
        if (_uiState.value.isSyncBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncBusy = true) }
            val feedback = repository.manualSyncAndCheckCommands()
            _uiState.update { it.copy(isSyncBusy = false) }
            showFeedback(feedback)
        }
    }

    fun triggerCheckCommands() {
        if (_uiState.value.isSyncBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncBusy = true) }
            val outcome = repository.fetchAndProcessPendingCommands()
            _uiState.update { it.copy(isSyncBusy = false) }
            val msg = when (outcome) {
                com.example.data.repository.SyncOutcome.SUCCESS -> "Checked pending dashboard commands."
                com.example.data.repository.SyncOutcome.RETRYABLE_FAILURE -> "Offline or server unreachable. Commands will be checked when online."
                com.example.data.repository.SyncOutcome.AUTH_EXPIRED -> "Session expired. Re-link this device."
                com.example.data.repository.SyncOutcome.NOT_LINKED -> "Device is not linked."
            }
            _uiState.update { it.copy(snackbarMessage = msg) }
        }
    }

    fun openUnlinkDialog() {
        _uiState.update { it.copy(showUnlinkDialog = true) }
    }

    fun dismissUnlinkDialog() {
        _uiState.update { it.copy(showUnlinkDialog = false) }
    }

    fun confirmUnlinkDevice() {
        _uiState.update { it.copy(showUnlinkDialog = false) }
        viewModelScope.launch {
            val feedback = repository.unlinkDevice()
            showFeedback(feedback)
        }
    }

    fun revokeSession() {
        viewModelScope.launch {
            val feedback = repository.revokeSession()
            showFeedback(feedback)
        }
    }

    fun openExportInstructions() {
        viewModelScope.launch {
            val text = when (val result = repository.fetchExportInstructions()) {
                is ApiResult.Success -> buildString {
                    appendLine(result.data.instructions)
                    if (result.data.formats.isNotEmpty()) {
                        appendLine()
                        appendLine("Available formats: ${result.data.formats.joinToString(", ")}")
                    }
                    if (AppConfig.isSafeExternalUrl(result.data.dashboardExportUrl)) {
                        appendLine("Dashboard portal: ${result.data.dashboardExportUrl}")
                    }
                }.trim()
                else -> null
            }
            _uiState.update {
                it.copy(
                    showExportDialog = true,
                    exportInstructionsText = text,
                )
            }
        }
    }

    fun dismissExportDialog() {
        _uiState.update { it.copy(showExportDialog = false) }
    }

    fun openDeleteDataDialog() {
        _uiState.update { it.copy(showDeleteDataDialog = true) }
    }

    fun dismissDeleteDataDialog() {
        _uiState.update { it.copy(showDeleteDataDialog = false) }
    }

    fun confirmDeleteCollectedData() {
        _uiState.update { it.copy(showDeleteDataDialog = false) }
        viewModelScope.launch {
            when (val result = repository.requestDeleteCollectedData()) {
                is ApiResult.Success -> _uiState.update {
                    it.copy(snackbarMessage = "Deletion request ${result.data.requestId} submitted and local queue cleared.")
                }
                is ApiResult.NetworkError -> _uiState.update {
                    it.copy(snackbarMessage = "Local queued telemetry cleared. Connect to the server to submit remote deletion.")
                }
                is ApiResult.HttpError -> _uiState.update {
                    it.copy(snackbarMessage = "Local queue cleared. Server notice: ${result.message}")
                }
                is ApiResult.Unauthorized -> _uiState.update {
                    it.copy(snackbarMessage = result.message)
                }
                is ApiResult.ValidationError -> _uiState.update {
                    it.copy(snackbarMessage = result.message)
                }
            }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showFeedback(feedback: OperationFeedback) {
        val message = when (feedback) {
            is OperationFeedback.Info -> feedback.message
            is OperationFeedback.Error -> feedback.message
        }
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    companion object {
        const val TOTAL_ONBOARDING_STEPS = 5
        const val PURPOSE_ONBOARDING_LOCATION = "ONBOARDING_LOCATION"
        const val PURPOSE_ONBOARDING_NOTIFICATIONS = "ONBOARDING_NOTIFICATIONS"
        const val PURPOSE_ENABLE_LOCATION_APPROX = "LOCATION_APPROXIMATE"
        const val PURPOSE_ENABLE_LOCATION_PRECISE = "LOCATION_PRECISE"
        const val PURPOSE_CONTINUOUS_LOCATION = "LOCATION_CONTINUOUS_FOREGROUND"
        const val PURPOSE_PAIRING_QR_CAMERA = "PAIRING_QR_CAMERA"
    }
}

class CompanionViewModelFactory(
    private val repository: CompanionRepository,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return CompanionViewModel(repository) as T
    }
}
