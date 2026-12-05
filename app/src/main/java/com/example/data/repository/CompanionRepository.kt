package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.config.AppConfig
import com.example.data.api.ApiResult
import com.example.data.api.AuditEventBatchRequest
import com.example.data.api.AuditEventDto
import com.example.data.api.CommandAckRequest
import com.example.data.api.ConsentSettingsDto
import com.example.data.api.DeleteDataRequest
import com.example.data.api.DeleteDataResponse
import com.example.data.api.EnterprisePolicyDto
import com.example.data.api.ExportDataInstructionsResponse
import com.example.data.api.GooxApiService
import com.example.data.api.NetworkModule
import com.example.data.api.PairingClaimRequest
import com.example.data.api.PairingConfirmRequest
import com.example.data.api.PushTokenRequest
import com.example.data.api.RemoteCommandDto
import com.example.data.api.RevokeSessionRequest
import com.example.data.api.SignInRequest
import com.example.data.api.TelemetryEventRequest
import com.example.data.api.UnlinkDeviceRequest
import com.example.data.local.EncryptedOfflineQueue
import com.example.data.local.StoredAppPreferences
import com.example.data.local.UserPreferencesStore
import com.example.domain.ActionOutcome
import com.example.domain.AuditEventType
import com.example.domain.CommandExecutionStatus
import com.example.domain.CommandHandlingResult
import com.example.domain.CommandProcessor
import com.example.domain.ConnectionState
import com.example.domain.ConsentState
import com.example.domain.DeviceHealthSnapshot
import com.example.domain.EnterprisePolicyState
import com.example.domain.EnterpriseRole
import com.example.domain.InstalledAppSummary
import com.example.domain.LocalAuditRecord
import com.example.domain.LocationPrecision
import com.example.domain.ManagementMode
import com.example.domain.PairingInputResult
import com.example.domain.PairingValidation
import com.example.domain.PendingLinkConfirmation
import com.example.domain.ScreenLockPolicyLevel
import com.example.domain.TelemetryAllowlistFilter
import com.example.enterprise.EnterpriseActionResult
import com.example.enterprise.EnterpriseDeviceCapabilities
import com.example.enterprise.EnterprisePolicyController
import com.example.security.RedactingLogger
import com.example.security.SessionCredentials
import com.example.security.TokenStore
import com.example.system.AndroidDeviceActionPerformer
import com.example.system.ContinuousLocationService
import com.example.system.DeviceTelemetryCollector
import com.example.system.NotificationHelper
import com.example.system.SyncWorkScheduler
import com.squareup.moshi.Moshi
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

enum class SyncOutcome {
    SUCCESS,
    RETRYABLE_FAILURE,
    AUTH_EXPIRED,
    NOT_LINKED,
}

sealed interface OperationFeedback {
    data class Info(val message: String) : OperationFeedback
    data class Error(val message: String) : OperationFeedback
}

data class ConnectionTestResult(
    val isSuccess: Boolean,
    val message: String,
    val checkedUrl: String,
)

interface CompanionRepository {
    val appConfig: AppConfig
    val serverUrlFlow: StateFlow<String>
    val connectionTestFeedbackFlow: StateFlow<ConnectionTestResult?>
    val preferencesFlow: Flow<StoredAppPreferences>
    val pendingQueueCount: Flow<Int>
    val sessionFlow: StateFlow<SessionCredentials?>
    val connectionStateFlow: StateFlow<ConnectionState>
    val latestHealthFlow: StateFlow<DeviceHealthSnapshot>
    val enterpriseCapabilitiesFlow: StateFlow<EnterpriseDeviceCapabilities>
    val visibleAppInventoryFlow: StateFlow<List<InstalledAppSummary>>

    fun defaultDeviceName(): String
    fun refreshDeviceHealthSnapshot()
    fun refreshEnterpriseCapabilities()
    fun refreshVisibleAppInventory()
    fun buildWorkProfileProvisioningIntent(organizationName: String): Intent?
    fun hasCoarseLocationPermission(): Boolean
    fun hasFineLocationPermission(): Boolean
    fun hasAnyLocationPermission(): Boolean
    fun hasNotificationPermission(): Boolean
    fun hasCameraPermission(): Boolean

    suspend fun updateServerUrl(rawUrl: String): OperationFeedback
    suspend fun testServerConnection(rawUrl: String): OperationFeedback
    suspend fun selectManagementMode(mode: ManagementMode)
    suspend fun recordOnboardingStep(stepName: String, accepted: Boolean)
    suspend fun acceptDisclosure()
    suspend fun claimPairingCode(rawInput: String, deviceName: String): ApiResult<PendingLinkConfirmation>
    suspend fun signInAndClaim(email: String, password: String, deviceName: String): ApiResult<PendingLinkConfirmation>
    suspend fun confirmDeviceLink(pending: PendingLinkConfirmation): ApiResult<SessionCredentials>
    suspend fun updateConsents(transform: (ConsentState) -> ConsentState): OperationFeedback
    suspend fun setCollectionPaused(paused: Boolean): OperationFeedback
    suspend fun setContinuousLocationEnabled(enabled: Boolean): OperationFeedback
    suspend fun recordPermissionChange(permissionLabel: String, granted: Boolean)
    suspend fun captureAndQueuePermittedTelemetry(includeLocation: Boolean = false): Boolean
    suspend fun flushOfflineQueues(): SyncOutcome
    suspend fun fetchAndProcessPendingCommands(): SyncOutcome
    suspend fun manualSyncAndCheckCommands(): OperationFeedback

    // Enterprise Managed-Device operations (transparently report Not supported on this device if unenrolled/unsupported)
    suspend fun syncOrganizationPolicies(): OperationFeedback
    suspend fun applyEnterpriseScreenLock(level: ScreenLockPolicyLevel): OperationFeedback
    suspend fun setEnterpriseCameraRestricted(disabled: Boolean): OperationFeedback
    suspend fun setEnterpriseUsbRestricted(disabled: Boolean): OperationFeedback
    suspend fun setEnterpriseAppRestricted(packageName: String, restricted: Boolean): OperationFeedback
    suspend fun configureEnterpriseWifi(ssid: String, passphrase: String?, isWpa3: Boolean): OperationFeedback
    suspend fun triggerEnterpriseRemoteLock(): OperationFeedback
    suspend fun triggerEnterpriseManagedWipe(): OperationFeedback

    suspend fun unlinkDevice(): OperationFeedback
    suspend fun revokeSession(): OperationFeedback
    suspend fun fetchExportInstructions(): ApiResult<ExportDataInstructionsResponse>
    suspend fun requestDeleteCollectedData(): ApiResult<DeleteDataResponse>
    suspend fun registerPushTokenIfLinked(fcmToken: String)
    fun handleSessionExpiredFromInterceptor()
}

class DefaultCompanionRepository(
    private val context: Context,
    override val appConfig: AppConfig,
    private val apiService: GooxApiService,
    private val moshi: Moshi,
    private val tokenStore: TokenStore,
    private val preferencesStore: UserPreferencesStore,
    private val offlineQueue: EncryptedOfflineQueue,
    private val telemetryCollector: DeviceTelemetryCollector,
    private val enterpriseController: EnterprisePolicyController,
    private val notificationHelper: NotificationHelper,
    private val workScheduler: SyncWorkScheduler,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : CompanionRepository {

    private val _serverUrlFlow = MutableStateFlow(preferencesStore.getServerUrlSync(appConfig.apiBaseUrl))
    override val serverUrlFlow: StateFlow<String> = _serverUrlFlow.asStateFlow()

    private val _connectionTestFeedbackFlow = MutableStateFlow<ConnectionTestResult?>(null)
    override val connectionTestFeedbackFlow: StateFlow<ConnectionTestResult?> =
        _connectionTestFeedbackFlow.asStateFlow()

    private val _sessionFlow = MutableStateFlow(tokenStore.getSession())
    override val sessionFlow: StateFlow<SessionCredentials?> = _sessionFlow.asStateFlow()

    private val _connectionStateFlow = MutableStateFlow(
        if (telemetryCollector.isNetworkConnected()) ConnectionState.ONLINE else ConnectionState.OFFLINE,
    )
    override val connectionStateFlow: StateFlow<ConnectionState> = _connectionStateFlow.asStateFlow()

    private val _latestHealthFlow = MutableStateFlow(telemetryCollector.captureDeviceHealth())
    override val latestHealthFlow: StateFlow<DeviceHealthSnapshot> = _latestHealthFlow.asStateFlow()

    private val _enterpriseCapabilitiesFlow = MutableStateFlow(enterpriseController.inspectCapabilities())
    override val enterpriseCapabilitiesFlow: StateFlow<EnterpriseDeviceCapabilities> =
        _enterpriseCapabilitiesFlow.asStateFlow()

    private val _visibleAppInventoryFlow = MutableStateFlow<List<InstalledAppSummary>>(emptyList())
    override val visibleAppInventoryFlow: StateFlow<List<InstalledAppSummary>> =
        _visibleAppInventoryFlow.asStateFlow()

    override val preferencesFlow: Flow<StoredAppPreferences> = preferencesStore.preferencesFlow
    override val pendingQueueCount: Flow<Int> = offlineQueue.pendingTotalCount

    private val commandProcessor: CommandProcessor by lazy {
        CommandProcessor(
            performer = AndroidDeviceActionPerformer(
                enterpriseController = enterpriseController,
                notificationHelper = notificationHelper,
                onRefreshStatus = {
                    captureAndQueuePermittedTelemetry(includeLocation = false)
                    flushOfflineQueues() == SyncOutcome.SUCCESS
                },
                onCaptureLocation = { precision ->
                    captureLocationTelemetryNow(precision)
                },
                onSyncPolicies = {
                    val feedback = syncOrganizationPolicies()
                    when (feedback) {
                        is OperationFeedback.Info -> ActionOutcome(CommandExecutionStatus.EXECUTED, feedback.message)
                        is OperationFeedback.Error -> ActionOutcome(CommandExecutionStatus.UNSUPPORTED, feedback.message)
                    }
                },
            ),
            sendAcknowledgement = { deviceId, commandId, ack ->
                sendCommandAck(deviceId, commandId, ack)
            },
            recordAudit = { type, summary ->
                recordAuditEvent(type, summary)
            },
            clock = clock,
        )
    }

    override fun defaultDeviceName(): String = telemetryCollector.defaultDeviceName()

    override fun refreshDeviceHealthSnapshot() {
        val snapshot = telemetryCollector.captureDeviceHealth()
        _latestHealthFlow.value = snapshot
        if (_connectionStateFlow.value != ConnectionState.PAUSED &&
            _connectionStateFlow.value != ConnectionState.AUTH_REQUIRED
        ) {
            _connectionStateFlow.value = if (snapshot.isNetworkConnected) {
                ConnectionState.ONLINE
            } else {
                ConnectionState.OFFLINE
            }
        }
    }

    override fun refreshEnterpriseCapabilities() {
        _enterpriseCapabilitiesFlow.value = enterpriseController.inspectCapabilities()
    }

    override fun refreshVisibleAppInventory() {
        _visibleAppInventoryFlow.value = telemetryCollector.capturePermittedAppInventory()
    }

    override fun buildWorkProfileProvisioningIntent(organizationName: String): Intent? {
        return enterpriseController.buildWorkProfileProvisioningIntent(organizationName)
    }

    override fun hasCoarseLocationPermission(): Boolean = telemetryCollector.hasCoarseLocationPermission()
    override fun hasFineLocationPermission(): Boolean = telemetryCollector.hasFineLocationPermission()
    override fun hasAnyLocationPermission(): Boolean = telemetryCollector.hasAnyLocationPermission()
    override fun hasNotificationPermission(): Boolean = telemetryCollector.hasNotificationPermission()
    override fun hasCameraPermission(): Boolean = telemetryCollector.hasCameraPermission()

    override suspend fun selectManagementMode(mode: ManagementMode) {
        preferencesStore.setManagementMode(mode)
        refreshEnterpriseCapabilities()
        recordAuditEvent(
            AuditEventType.MODE_SELECTED,
            "Selected ${mode.displayName} (Android role: ${_enterpriseCapabilitiesFlow.value.role.displayName}).",
        )
    }

    override suspend fun recordOnboardingStep(stepName: String, accepted: Boolean) {
        val decision = if (accepted) "enabled" else "declined (reduced functionality)"
        recordAuditEvent(
            AuditEventType.ONBOARDING_STEP_COMPLETED,
            "Onboarding step '$stepName' $decision.",
        )
    }

    override suspend fun updateServerUrl(rawUrl: String): OperationFeedback {
        if (!AppConfig.isValidServerUrl(rawUrl, allowHttp = true)) {
            return OperationFeedback.Error(
                "Enter a valid Server URL starting with https:// or http:// (for example https://your-api.run.app or http://192.168.1.25:3000).",
            )
        }
        val normalized = AppConfig.normalizeBaseUrl(rawUrl)
        preferencesStore.setCustomServerUrl(normalized)
        _serverUrlFlow.value = normalized
        _connectionTestFeedbackFlow.value = null
        return OperationFeedback.Info("Server URL saved: $normalized")
    }

    override suspend fun testServerConnection(rawUrl: String): OperationFeedback {
        val urlToTest = rawUrl.ifBlank { _serverUrlFlow.value }
        val saveResult = updateServerUrl(urlToTest)
        if (saveResult is OperationFeedback.Error) {
            _connectionTestFeedbackFlow.value = ConnectionTestResult(
                isSuccess = false,
                message = saveResult.message,
                checkedUrl = urlToTest.trim(),
            )
            return saveResult
        }

        val currentUrl = _serverUrlFlow.value
        val result = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 1) {
            apiService.checkHealth()
        }
        return when (result) {
            is ApiResult.Success -> {
                val dto = result.data
                if (dto.ok) {
                    val serviceLabel = dto.service?.takeIf { it.isNotBlank() } ?: "goox-secure-api"
                    val msg = "Connected: $serviceLabel (HTTP 200)"
                    _connectionTestFeedbackFlow.value = ConnectionTestResult(true, msg, currentUrl)
                    OperationFeedback.Info(msg)
                } else {
                    val msg = "Reached /v1/health on $currentUrl, but server reported ok=false."
                    _connectionTestFeedbackFlow.value = ConnectionTestResult(false, msg, currentUrl)
                    OperationFeedback.Error(msg)
                }
            }
            is ApiResult.HttpError -> {
                val msg = "Health check failed (HTTP ${result.statusCode}): ${result.message}"
                _connectionTestFeedbackFlow.value = ConnectionTestResult(false, msg, currentUrl)
                OperationFeedback.Error(msg)
            }
            is ApiResult.NetworkError -> {
                val msg = result.message
                _connectionTestFeedbackFlow.value = ConnectionTestResult(false, msg, currentUrl)
                OperationFeedback.Error(msg)
            }
            is ApiResult.Unauthorized -> {
                val msg = result.message
                _connectionTestFeedbackFlow.value = ConnectionTestResult(false, msg, currentUrl)
                OperationFeedback.Error(msg)
            }
            is ApiResult.ValidationError -> {
                val msg = "Unexpected response from /v1/health: ${result.message}"
                _connectionTestFeedbackFlow.value = ConnectionTestResult(false, msg, currentUrl)
                OperationFeedback.Error(msg)
            }
        }
    }

    override suspend fun acceptDisclosure() {
        preferencesStore.setDisclosureAccepted(clock())
    }

    override suspend fun claimPairingCode(
        rawInput: String,
        deviceName: String,
    ): ApiResult<PendingLinkConfirmation> {
        val nameError = PairingValidation.validateDeviceName(deviceName)
        if (nameError != null) return ApiResult.ValidationError(nameError)

        val parsed = when (val result = PairingValidation.parsePairingInput(rawInput)) {
            is PairingInputResult.Invalid -> return ApiResult.ValidationError(result.reason)
            is PairingInputResult.Valid -> result
        }

        val prefs = preferencesStore.preferencesFlow.first()
        val role = enterpriseController.detectEnterpriseRole()
        val metadata = telemetryCollector.buildDeviceMetadata(deviceName, prefs.managementMode, role)
        val combinedModel = if (metadata.model.startsWith(metadata.manufacturer, ignoreCase = true)) {
            metadata.model
        } else {
            "${metadata.manufacturer} ${metadata.model}".trim()
        }
        val consentedCategories = prefs.consentState.normalized().backendConsentedCategories()
        val claimRequest = PairingClaimRequest(
            code = parsed.oneTimeCode,
            deviceModel = combinedModel,
            androidVersion = Build.VERSION.RELEASE ?: metadata.androidVersion,
            appVersion = appConfig.appVersionName,
            deviceName = metadata.deviceName,
            consentedCategories = consentedCategories,
            managementMode = prefs.managementMode.name,
            enterpriseRole = role.name,
        )

        val result = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
            if (parsed.hasExplicitSessionId) {
                apiService.claimPairingSession(
                    pairingSessionId = parsed.sessionId,
                    request = claimRequest,
                )
            } else {
                apiService.claimManualPairingCode(claimRequest)
            }
        }

        return when (result) {
            is ApiResult.Success -> {
                val dto = result.data
                if (dto.success == false) {
                    return ApiResult.ValidationError(dto.message ?: dto.error ?: "Pairing code was rejected by server.")
                }
                val directDeviceId = dto.deviceId?.takeIf { it.isNotBlank() }
                val directDeviceToken = dto.deviceToken?.takeIf { it.isNotBlank() }
                if (directDeviceId != null && directDeviceToken != null) {
                    val resolvedSessionId = dto.pairingSessionId?.takeIf { it.isNotBlank() } ?: parsed.sessionId
                    recordAuditEvent(
                        AuditEventType.PAIR_CLAIMED,
                        "Claimed pairing session $resolvedSessionId for deviceId=$directDeviceId awaiting explicit confirmation.",
                    )
                    return ApiResult.Success(
                        PendingLinkConfirmation(
                            pairingSessionId = resolvedSessionId,
                            claimConfirmationToken = dto.claimConfirmationToken.orEmpty(),
                            accountId = dto.accountId?.takeIf { it.isNotBlank() } ?: "goox-account",
                            accountEmail = dto.accountEmail?.takeIf { it.isNotBlank() } ?: _serverUrlFlow.value,
                            accountName = dto.accountName?.takeIf { it.isNotBlank() } ?: "GOOX Secure Dashboard",
                            deviceName = dto.deviceName?.takeIf { it.isNotBlank() } ?: metadata.deviceName,
                            organizationId = dto.organizationId,
                            organizationName = dto.organizationName,
                            expiresAtEpochMs = dto.expiresAtEpochMs ?: (clock() + 300_000L),
                            directDeviceId = directDeviceId,
                            directDeviceToken = directDeviceToken,
                            serverUrl = _serverUrlFlow.value,
                            consentedCategories = consentedCategories,
                        ),
                    )
                }

                val sessionId = dto.pairingSessionId.orEmpty()
                val confirmToken = dto.claimConfirmationToken.orEmpty()
                val accountEmail = dto.accountEmail.orEmpty()
                if (accountEmail.isBlank() || confirmToken.isBlank() || sessionId.isBlank()) {
                    return ApiResult.ValidationError("Server returned an incomplete pairing response.")
                }
                recordAuditEvent(
                    AuditEventType.PAIR_CLAIMED,
                    "Claimed pairing session $sessionId awaiting explicit confirmation.",
                )
                ApiResult.Success(
                    PendingLinkConfirmation(
                        pairingSessionId = sessionId,
                        claimConfirmationToken = confirmToken,
                        accountId = dto.accountId.orEmpty(),
                        accountEmail = accountEmail,
                        accountName = dto.accountName?.ifBlank { accountEmail } ?: accountEmail,
                        deviceName = dto.deviceName?.ifBlank { metadata.deviceName } ?: metadata.deviceName,
                        organizationId = dto.organizationId,
                        organizationName = dto.organizationName,
                        expiresAtEpochMs = dto.expiresAtEpochMs ?: (clock() + 300_000L),
                        serverUrl = _serverUrlFlow.value,
                        consentedCategories = consentedCategories,
                    ),
                )
            }
            is ApiResult.HttpError -> result
            is ApiResult.NetworkError -> result
            is ApiResult.Unauthorized -> result
            is ApiResult.ValidationError -> result
        }
    }

    override suspend fun signInAndClaim(
        email: String,
        password: String,
        deviceName: String,
    ): ApiResult<PendingLinkConfirmation> {
        val credError = PairingValidation.validateSignInCredentials(email, password)
        if (credError != null) return ApiResult.ValidationError(credError)
        val nameError = PairingValidation.validateDeviceName(deviceName)
        if (nameError != null) return ApiResult.ValidationError(nameError)

        val prefs = preferencesStore.preferencesFlow.first()
        val role = enterpriseController.detectEnterpriseRole()
        val metadata = telemetryCollector.buildDeviceMetadata(deviceName, prefs.managementMode, role)
        val consentedCategories = prefs.consentState.normalized().backendConsentedCategories()
        val result = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 1) {
            apiService.signIn(
                SignInRequest(
                    email = email.trim(),
                    password = password,
                    deviceMetadata = metadata,
                ),
            )
        }

        return when (result) {
            is ApiResult.Success -> {
                val dto = result.data
                val directDeviceId = dto.deviceId?.takeIf { it.isNotBlank() }
                val directDeviceToken = dto.deviceToken?.takeIf { it.isNotBlank() }
                val accountEmail = dto.accountEmail?.ifBlank { email.trim() } ?: email.trim()
                val sessionId = dto.pairingSessionId?.takeIf { it.isNotBlank() } ?: "signin-${clock()}"
                recordAuditEvent(
                    AuditEventType.PAIR_CLAIMED,
                    "Authenticated sign-in session awaiting explicit device link confirmation.",
                )
                ApiResult.Success(
                    PendingLinkConfirmation(
                        pairingSessionId = sessionId,
                        claimConfirmationToken = dto.claimConfirmationToken.orEmpty(),
                        accountId = dto.accountId.orEmpty(),
                        accountEmail = accountEmail,
                        accountName = dto.accountName?.ifBlank { accountEmail } ?: accountEmail,
                        deviceName = dto.deviceName?.ifBlank { metadata.deviceName } ?: metadata.deviceName,
                        organizationId = dto.organizationId,
                        organizationName = dto.organizationName,
                        expiresAtEpochMs = dto.expiresAtEpochMs ?: (clock() + 300_000L),
                        directDeviceId = directDeviceId,
                        directDeviceToken = directDeviceToken,
                        serverUrl = _serverUrlFlow.value,
                        consentedCategories = consentedCategories,
                    ),
                )
            }
            is ApiResult.HttpError -> result
            is ApiResult.NetworkError -> result
            is ApiResult.Unauthorized -> result
            is ApiResult.ValidationError -> result
        }
    }

    override suspend fun confirmDeviceLink(
        pending: PendingLinkConfirmation,
    ): ApiResult<SessionCredentials> {
        if (pending.expiresAtEpochMs > 0L && pending.expiresAtEpochMs <= clock()) {
            return ApiResult.ValidationError("This pairing session expired. Generate a fresh code from your dashboard.")
        }

        val prefs = preferencesStore.preferencesFlow.first()

        // Direct token response from POST /v1/pairing-sessions/claim or /v1/pairing-sessions/{id}/claim
        if (!pending.directDeviceId.isNullOrBlank() && !pending.directDeviceToken.isNullOrBlank()) {
            val now = clock()
            val credentials = SessionCredentials(
                accessToken = pending.directDeviceToken,
                refreshToken = "",
                accessTokenExpiresAtEpochMs = Long.MAX_VALUE,
                deviceId = pending.directDeviceId,
                accountId = pending.accountId,
                accountEmail = pending.accountEmail,
                accountName = pending.accountName,
                deviceName = pending.deviceName,
                organizationId = pending.organizationId,
                organizationName = pending.organizationName,
                linkedAtEpochMs = now,
            )
            return finalizeConfirmedSession(credentials, prefs)
        }

        val result = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
            apiService.confirmPairingSession(
                pairingSessionId = pending.pairingSessionId,
                request = PairingConfirmRequest(
                    claimConfirmationToken = pending.claimConfirmationToken,
                    deviceName = pending.deviceName,
                    managementMode = prefs.managementMode.name,
                ),
            )
        }

        return when (result) {
            is ApiResult.Success -> {
                val dto = result.data
                if (dto.accessToken.isBlank() || dto.refreshToken.isBlank() || dto.deviceId.isBlank()) {
                    return ApiResult.ValidationError("Server returned invalid device credentials.")
                }
                val now = clock()
                val credentials = SessionCredentials(
                    accessToken = dto.accessToken,
                    refreshToken = dto.refreshToken,
                    accessTokenExpiresAtEpochMs = now + (dto.expiresInSeconds * 1000L),
                    deviceId = dto.deviceId,
                    accountId = dto.accountId,
                    accountEmail = dto.accountEmail,
                    accountName = dto.accountName.ifBlank { dto.accountEmail },
                    deviceName = dto.deviceName.ifBlank { pending.deviceName },
                    organizationId = dto.organizationId ?: pending.organizationId,
                    organizationName = dto.organizationName ?: pending.organizationName,
                    linkedAtEpochMs = now,
                )
                finalizeConfirmedSession(credentials, prefs)
            }
            is ApiResult.HttpError -> result
            is ApiResult.NetworkError -> result
            is ApiResult.Unauthorized -> result
            is ApiResult.ValidationError -> result
        }
    }

    private suspend fun finalizeConfirmedSession(
        credentials: SessionCredentials,
        prefs: StoredAppPreferences,
    ): ApiResult<SessionCredentials> {
        tokenStore.saveSession(credentials)
        _sessionFlow.value = credentials
        _connectionStateFlow.value = ConnectionState.ONLINE
        if (!credentials.organizationName.isNullOrBlank() || !credentials.organizationId.isNullOrBlank()) {
            preferencesStore.saveEnterprisePolicyState(
                prefs.enterprisePolicyState.copy(
                    organizationId = credentials.organizationId,
                    organizationName = credentials.organizationName.orEmpty(),
                ),
            )
        }
        recordAuditEvent(
            AuditEventType.PAIR_CONFIRMED,
            "Explicitly confirmed link for device ${credentials.deviceName} (ID: ${credentials.deviceId}) in ${prefs.managementMode.displayName}.",
        )
        workScheduler.schedulePeriodicSync()
        captureAndQueuePermittedTelemetry(includeLocation = prefs.consentState.locationEnabled)
        workScheduler.enqueueImmediateSync()
        return ApiResult.Success(credentials)
    }

    override suspend fun updateConsents(transform: (ConsentState) -> ConsentState): OperationFeedback {
        val currentPrefs = preferencesStore.preferencesFlow.first()
        val updated = transform(currentPrefs.consentState).normalized()
        preferencesStore.saveConsentState(updated)
        applyContinuousLocationServiceState(updated)
        if (updated.appInventoryEnabled) {
            refreshVisibleAppInventory()
        } else {
            _visibleAppInventoryFlow.value = emptyList()
        }

        val auditSummary = "Health=${updated.deviceHealthEnabled}, Location=${updated.locationEnabled} (${updated.locationPrecision.name}), Continuous=${updated.continuousLocationEnabled}, AppInventory=${updated.appInventoryEnabled}, Security=${updated.securityEventsEnabled}"
        recordAuditEvent(AuditEventType.CONSENT_UPDATED, "Updated data consents: $auditSummary")

        if (updated.collectionPaused) {
            _connectionStateFlow.value = ConnectionState.PAUSED
        } else {
            refreshDeviceHealthSnapshot()
        }

        val session = _sessionFlow.value ?: return OperationFeedback.Info("Consent preferences saved.")
        val syncResult = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
            apiService.updateConsents(
                deviceId = session.deviceId,
                request = ConsentSettingsDto(
                    managementMode = currentPrefs.managementMode.name,
                    deviceHealthEnabled = updated.deviceHealthEnabled,
                    locationEnabled = updated.locationEnabled,
                    locationPrecision = updated.locationPrecision.name,
                    continuousLocationEnabled = updated.continuousLocationEnabled,
                    appInventoryEnabled = updated.appInventoryEnabled,
                    securityEventsEnabled = updated.securityEventsEnabled,
                    collectionPaused = updated.collectionPaused,
                    updatedAtEpochMs = clock(),
                ),
            )
        }

        return when (syncResult) {
            is ApiResult.Success -> OperationFeedback.Info("Consent settings synced with GOOX Secure.")
            is ApiResult.HttpError -> {
                if (syncResult.statusCode == 403 &&
                    syncResult.errorCode.equals("DEVICE_REVOKED", ignoreCase = true)
                ) {
                    handleDeviceRevoked()
                    OperationFeedback.Error("Device link was revoked from dashboard. Re-pair to continue.")
                } else if (syncResult.statusCode == 404 || syncResult.statusCode == 405) {
                    OperationFeedback.Info("Consent preferences updated locally.")
                } else {
                    _connectionStateFlow.value = if (updated.collectionPaused) ConnectionState.PAUSED else ConnectionState.OFFLINE
                    workScheduler.enqueueImmediateSync()
                    OperationFeedback.Info("Consent saved locally. Will sync when connection is restored.")
                }
            }
            is ApiResult.Unauthorized -> {
                handleSessionExpiredFromInterceptor()
                OperationFeedback.Error("Session expired. Re-link this device to sync consent changes.")
            }
            else -> {
                _connectionStateFlow.value = if (updated.collectionPaused) ConnectionState.PAUSED else ConnectionState.OFFLINE
                workScheduler.enqueueImmediateSync()
                OperationFeedback.Info("Consent saved locally. Will sync when connection is restored.")
            }
        }
    }

    override suspend fun setCollectionPaused(paused: Boolean): OperationFeedback {
        val currentPrefs = preferencesStore.preferencesFlow.first()
        val updated = currentPrefs.consentState.withPaused(paused)
        preferencesStore.saveConsentState(updated)
        applyContinuousLocationServiceState(updated)

        if (paused) {
            _connectionStateFlow.value = ConnectionState.PAUSED
            recordAuditEvent(AuditEventType.COLLECTION_PAUSED, "User paused all telemetry collection.")
        } else {
            refreshDeviceHealthSnapshot()
            recordAuditEvent(AuditEventType.COLLECTION_RESUMED, "User resumed permitted telemetry collection.")
        }

        val session = _sessionFlow.value
        if (session != null) {
            NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 1) {
                apiService.updateConsents(
                    deviceId = session.deviceId,
                    request = ConsentSettingsDto(
                        managementMode = currentPrefs.managementMode.name,
                        deviceHealthEnabled = updated.deviceHealthEnabled,
                        locationEnabled = updated.locationEnabled,
                        locationPrecision = updated.locationPrecision.name,
                        continuousLocationEnabled = updated.continuousLocationEnabled,
                        appInventoryEnabled = updated.appInventoryEnabled,
                        securityEventsEnabled = updated.securityEventsEnabled,
                        collectionPaused = updated.collectionPaused,
                        updatedAtEpochMs = clock(),
                    ),
                )
            }
        }

        return if (paused) {
            OperationFeedback.Info("Collection paused. No telemetry will be collected or uploaded.")
        } else {
            workScheduler.enqueueImmediateSync()
            OperationFeedback.Info("Collection resumed for your enabled categories.")
        }
    }

    override suspend fun setContinuousLocationEnabled(enabled: Boolean): OperationFeedback {
        if (enabled && !hasAnyLocationPermission()) {
            return OperationFeedback.Error("Grant approximate or precise location permission before enabling continuous mode.")
        }
        return updateConsents { current ->
            val withLocation = if (enabled) current.withLocation(true) else current
            withLocation.withContinuousLocation(enabled)
        }
    }

    override suspend fun recordPermissionChange(permissionLabel: String, granted: Boolean) {
        val status = if (granted) "granted" else "declined"
        recordAuditEvent(
            AuditEventType.PERMISSION_CHANGED,
            "Runtime permission $permissionLabel was $status.",
        )
        if (!granted && permissionLabel.contains("LOCATION", ignoreCase = true) && !hasAnyLocationPermission()) {
            val current = preferencesStore.preferencesFlow.first().consentState
            if (current.continuousLocationEnabled) {
                preferencesStore.saveConsentState(current.withContinuousLocation(false))
                ContinuousLocationService.stop(context)
            }
        }
    }

    override suspend fun captureAndQueuePermittedTelemetry(includeLocation: Boolean): Boolean {
        val prefs = preferencesStore.preferencesFlow.first()
        val consent = prefs.consentState.normalized()
        val health = telemetryCollector.captureDeviceHealth()
        _latestHealthFlow.value = health

        if (consent.collectionPaused) {
            _connectionStateFlow.value = ConnectionState.PAUSED
            return false
        }

        val locationReading = if (includeLocation && consent.locationEnabled && hasAnyLocationPermission()) {
            telemetryCollector.captureLastKnownLocation(consent.locationPrecision)
        } else {
            null
        }

        val apps = if (consent.appInventoryEnabled) {
            telemetryCollector.capturePermittedAppInventory().also { _visibleAppInventoryFlow.value = it }
        } else {
            null
        }

        val filtered = TelemetryAllowlistFilter.filter(
            consent = consent,
            deviceHealth = health,
            location = locationReading,
            installedApps = apps,
            capturedAtEpochMs = clock(),
        ) ?: return false

        offlineQueue.enqueueTelemetry(filtered)
        return true
    }

    private suspend fun captureLocationTelemetryNow(precision: LocationPrecision): Boolean {
        val prefs = preferencesStore.preferencesFlow.first()
        val consent = prefs.consentState.normalized()
        if (consent.collectionPaused || !consent.locationEnabled || !hasAnyLocationPermission()) {
            return false
        }
        val reading = telemetryCollector.captureLastKnownLocation(precision) ?: return false
        val sample = TelemetryAllowlistFilter.filter(
            consent = consent,
            location = reading,
            capturedAtEpochMs = clock(),
        ) ?: return false
        offlineQueue.enqueueTelemetry(sample)
        flushOfflineQueues()
        return true
    }

    override suspend fun flushOfflineQueues(): SyncOutcome {
        val session = _sessionFlow.value ?: return SyncOutcome.NOT_LINKED
        val prefs = preferencesStore.preferencesFlow.first()
        val paused = prefs.consentState.collectionPaused

        if (!telemetryCollector.isNetworkConnected()) {
            _connectionStateFlow.value = if (paused) ConnectionState.PAUSED else ConnectionState.OFFLINE
            return SyncOutcome.RETRYABLE_FAILURE
        }

        _connectionStateFlow.value = ConnectionState.SYNCING
        var hadAnySuccess = false

        if (!paused) {
            val batch = offlineQueue.peekTelemetryBatch(limit = 25)
            for (queued in batch) {
                val sample = queued.sample
                val events = buildList {
                    sample.deviceHealth?.let { health ->
                        add(
                            TelemetryEventRequest(
                                type = "HEALTH",
                                payload = mapOf(
                                    "batteryLevel" to health.batteryPercent,
                                    "isCharging" to health.isCharging,
                                    "networkType" to health.networkType,
                                    "storageUsage" to health.storageUsage,
                                    "ramUsage" to health.ramUsage,
                                ),
                            ),
                        )
                    }
                    sample.location?.let { loc ->
                        add(
                            TelemetryEventRequest(
                                type = "LOCATION",
                                payload = mapOf(
                                    "latitude" to loc.latitude,
                                    "longitude" to loc.longitude,
                                    "accuracyMeters" to loc.accuracyMeters,
                                ),
                            ),
                        )
                    }
                }

                for (event in events) {
                    val uploadResult = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
                        apiService.uploadTelemetryEvent(
                            deviceId = session.deviceId,
                            request = event,
                        )
                    }
                    when (uploadResult) {
                        is ApiResult.Success -> hadAnySuccess = true
                        is ApiResult.HttpError -> {
                            if (uploadResult.statusCode == 403 &&
                                uploadResult.errorCode.equals("DEVICE_REVOKED", ignoreCase = true)
                            ) {
                                handleDeviceRevoked()
                                return SyncOutcome.AUTH_EXPIRED
                            }
                            offlineQueue.markTelemetryRetry(listOf(queued.rowId))
                            _connectionStateFlow.value = ConnectionState.OFFLINE
                            return SyncOutcome.RETRYABLE_FAILURE
                        }
                        is ApiResult.Unauthorized -> {
                            handleSessionExpiredFromInterceptor()
                            return SyncOutcome.AUTH_EXPIRED
                        }
                        else -> {
                            offlineQueue.markTelemetryRetry(listOf(queued.rowId))
                            _connectionStateFlow.value = ConnectionState.OFFLINE
                            return SyncOutcome.RETRYABLE_FAILURE
                        }
                    }
                }
                offlineQueue.removeTelemetry(listOf(queued.rowId))
            }
        }

        val auditBatch = offlineQueue.peekAuditBatch(limit = 50)
        if (auditBatch.isNotEmpty()) {
            val auditResult = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
                apiService.uploadAuditEvents(
                    deviceId = session.deviceId,
                    request = AuditEventBatchRequest(
                        deviceId = session.deviceId,
                        events = auditBatch.map { it.event },
                    ),
                )
            }
            when (auditResult) {
                is ApiResult.Success -> {
                    offlineQueue.removeAudits(auditBatch.map { it.rowId })
                    hadAnySuccess = true
                }
                is ApiResult.HttpError -> {
                    if (auditResult.statusCode == 403 &&
                        auditResult.errorCode.equals("DEVICE_REVOKED", ignoreCase = true)
                    ) {
                        handleDeviceRevoked()
                        return SyncOutcome.AUTH_EXPIRED
                    }
                    if (auditResult.statusCode == 404 || auditResult.statusCode == 405) {
                        // Optional endpoint not exposed on backend; keep local audit log and drop remote sync item.
                        offlineQueue.removeAudits(auditBatch.map { it.rowId })
                    } else {
                        offlineQueue.markAuditRetry(auditBatch.map { it.rowId })
                        _connectionStateFlow.value = if (paused) ConnectionState.PAUSED else ConnectionState.OFFLINE
                        return SyncOutcome.RETRYABLE_FAILURE
                    }
                }
                is ApiResult.Unauthorized -> {
                    handleSessionExpiredFromInterceptor()
                    return SyncOutcome.AUTH_EXPIRED
                }
                else -> {
                    offlineQueue.markAuditRetry(auditBatch.map { it.rowId })
                    _connectionStateFlow.value = if (paused) ConnectionState.PAUSED else ConnectionState.OFFLINE
                    return SyncOutcome.RETRYABLE_FAILURE
                }
            }
        }

        if (hadAnySuccess) {
            preferencesStore.setLastSuccessfulSync(clock())
        }
        _connectionStateFlow.value = if (paused) ConnectionState.PAUSED else ConnectionState.ONLINE
        return SyncOutcome.SUCCESS
    }

    override suspend fun fetchAndProcessPendingCommands(): SyncOutcome {
        val session = _sessionFlow.value ?: return SyncOutcome.NOT_LINKED
        val prefs = preferencesStore.preferencesFlow.first()

        if (!telemetryCollector.isNetworkConnected()) {
            return SyncOutcome.RETRYABLE_FAILURE
        }

        val result = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
            apiService.getPendingCommands(session.deviceId)
        }

        return when (result) {
            is ApiResult.Success -> {
                val now = clock()
                val commands = result.data.map { item ->
                    RemoteCommandDto(
                        commandId = item.id,
                        deviceId = item.deviceId?.takeIf { it.isNotBlank() } ?: session.deviceId,
                        accountId = item.accountId?.takeIf { it.isNotBlank() } ?: session.accountId,
                        organizationId = item.organizationId,
                        commandType = item.type,
                        parameters = item.parameters,
                        issuedAtEpochMs = item.issuedAtEpochMs ?: now,
                        expiresAtEpochMs = item.expiresAtEpochMs ?: (now + 300_000L),
                    )
                }
                val handled: List<CommandHandlingResult> = commands.map { command ->
                    commandProcessor.processCommand(
                        command = command,
                        session = session,
                        consent = prefs.consentState,
                        mode = prefs.managementMode,
                    )
                }
                RedactingLogger.i(TAG, "Processed ${handled.size} pending command(s)")
                preferencesStore.setLastSuccessfulSync(clock())
                SyncOutcome.SUCCESS
            }
            is ApiResult.HttpError -> {
                if (result.statusCode == 403 &&
                    result.errorCode.equals("DEVICE_REVOKED", ignoreCase = true)
                ) {
                    handleDeviceRevoked()
                    SyncOutcome.AUTH_EXPIRED
                } else {
                    SyncOutcome.RETRYABLE_FAILURE
                }
            }
            is ApiResult.Unauthorized -> {
                handleSessionExpiredFromInterceptor()
                SyncOutcome.AUTH_EXPIRED
            }
            else -> SyncOutcome.RETRYABLE_FAILURE
        }
    }

    override suspend fun manualSyncAndCheckCommands(): OperationFeedback {
        val prefs = preferencesStore.preferencesFlow.first()
        if (!prefs.consentState.collectionPaused) {
            captureAndQueuePermittedTelemetry(includeLocation = prefs.consentState.locationEnabled)
        }
        val flushOutcome = flushOfflineQueues()
        if (flushOutcome == SyncOutcome.AUTH_EXPIRED) {
            return OperationFeedback.Error("Your session expired. Sign in or re-pair this device.")
        }
        if (flushOutcome == SyncOutcome.RETRYABLE_FAILURE) {
            workScheduler.enqueueImmediateSync()
            return OperationFeedback.Info("Offline or server unreachable — encrypted queue scheduled for automatic retry.")
        }
        val cmdOutcome = fetchAndProcessPendingCommands()
        return when (cmdOutcome) {
            SyncOutcome.SUCCESS -> OperationFeedback.Info("Synced with GOOX Secure and checked pending commands.")
            SyncOutcome.AUTH_EXPIRED -> OperationFeedback.Error("Session expired. Re-link this device.")
            SyncOutcome.RETRYABLE_FAILURE -> OperationFeedback.Info("Telemetry synced; command check queued for retry.")
            SyncOutcome.NOT_LINKED -> OperationFeedback.Error("Device is not currently linked.")
        }
    }

    // --- Enterprise Managed-Device Operations ---

    override suspend fun syncOrganizationPolicies(): OperationFeedback {
        refreshEnterpriseCapabilities()
        val session = _sessionFlow.value ?: return OperationFeedback.Error("Link this device before syncing organization policies.")
        val prefs = preferencesStore.preferencesFlow.first()
        if (prefs.managementMode != ManagementMode.ENTERPRISE_MANAGED) {
            return OperationFeedback.Error("Switch to Enterprise Managed-Device mode to sync organization policies.")
        }
        val result = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
            apiService.getEnterprisePolicies(session.deviceId)
        }
        return when (result) {
            is ApiResult.Success -> {
                val dto = result.data
                val lockLevel = runCatching {
                    ScreenLockPolicyLevel.valueOf(dto.screenLockLevel.uppercase())
                }.getOrDefault(ScreenLockPolicyLevel.NONE)
                val nextPolicy = EnterprisePolicyState(
                    organizationId = dto.organizationId,
                    organizationName = dto.organizationName,
                    screenLockLevel = lockLevel,
                    cameraRestricted = dto.cameraRestricted,
                    usbTransferRestricted = dto.usbTransferRestricted,
                    managedWifiSsid = dto.managedWifiSsid,
                    restrictedPackages = dto.restrictedPackages,
                )
                preferencesStore.saveEnterprisePolicyState(nextPolicy)
                recordAuditEvent(
                    AuditEventType.ENTERPRISE_POLICY_APPLIED,
                    "Fetched organization policy bundle for ${dto.organizationName}.",
                )
                OperationFeedback.Info("Organization policy status refreshed.")
            }
            is ApiResult.Unauthorized -> {
                handleSessionExpiredFromInterceptor()
                OperationFeedback.Error("Session expired. Re-authenticate to sync organization policies.")
            }
            else -> OperationFeedback.Error("Unable to reach organization policy server. Showing current device policy state.")
        }
    }

    override suspend fun applyEnterpriseScreenLock(level: ScreenLockPolicyLevel): OperationFeedback {
        val result = enterpriseController.applyScreenLockPolicy(level)
        refreshEnterpriseCapabilities()
        return handleEnterpriseActionResult(
            actionName = "Screen-lock policy (${level.displayLabel})",
            result = result,
            onApplied = {
                val prefs = preferencesStore.preferencesFlow.first()
                val updated = prefs.enterprisePolicyState.copy(screenLockLevel = level)
                preferencesStore.saveEnterprisePolicyState(updated)
                reportEnterprisePolicyBestEffort(updated)
            },
        )
    }

    override suspend fun setEnterpriseCameraRestricted(disabled: Boolean): OperationFeedback {
        val result = enterpriseController.setCameraRestriction(disabled)
        refreshEnterpriseCapabilities()
        return handleEnterpriseActionResult(
            actionName = "Camera restriction ($disabled)",
            result = result,
            onApplied = {
                val prefs = preferencesStore.preferencesFlow.first()
                val updated = prefs.enterprisePolicyState.copy(cameraRestricted = disabled)
                preferencesStore.saveEnterprisePolicyState(updated)
                reportEnterprisePolicyBestEffort(updated)
            },
        )
    }

    override suspend fun setEnterpriseUsbRestricted(disabled: Boolean): OperationFeedback {
        val result = enterpriseController.setUsbTransferRestriction(disabled)
        refreshEnterpriseCapabilities()
        return handleEnterpriseActionResult(
            actionName = "USB transfer restriction ($disabled)",
            result = result,
            onApplied = {
                val prefs = preferencesStore.preferencesFlow.first()
                val updated = prefs.enterprisePolicyState.copy(usbTransferRestricted = disabled)
                preferencesStore.saveEnterprisePolicyState(updated)
                reportEnterprisePolicyBestEffort(updated)
            },
        )
    }

    override suspend fun setEnterpriseAppRestricted(
        packageName: String,
        restricted: Boolean,
    ): OperationFeedback {
        val result = enterpriseController.setAppRestricted(packageName, restricted)
        refreshEnterpriseCapabilities()
        return handleEnterpriseActionResult(
            actionName = "App restriction ($packageName, restricted=$restricted)",
            result = result,
            onApplied = {
                val prefs = preferencesStore.preferencesFlow.first()
                val currentList = prefs.enterprisePolicyState.restrictedPackages.toMutableSet()
                if (restricted) currentList.add(packageName.trim()) else currentList.remove(packageName.trim())
                val updated = prefs.enterprisePolicyState.copy(restrictedPackages = currentList.sorted())
                preferencesStore.saveEnterprisePolicyState(updated)
                reportEnterprisePolicyBestEffort(updated)
            },
        )
    }

    override suspend fun configureEnterpriseWifi(
        ssid: String,
        passphrase: String?,
        isWpa3: Boolean,
    ): OperationFeedback {
        val result = enterpriseController.configureManagedWifi(ssid, passphrase, isWpa3)
        refreshEnterpriseCapabilities()
        return handleEnterpriseActionResult(
            actionName = "Managed Wi-Fi configuration",
            result = result,
            onApplied = {
                val prefs = preferencesStore.preferencesFlow.first()
                val updated = prefs.enterprisePolicyState.copy(managedWifiSsid = ssid.trim())
                preferencesStore.saveEnterprisePolicyState(updated)
                reportEnterprisePolicyBestEffort(updated)
            },
        )
    }

    override suspend fun triggerEnterpriseRemoteLock(): OperationFeedback {
        val result = enterpriseController.lockManagedDevice()
        return handleEnterpriseActionResult("Enterprise remote lock", result) {}
    }

    override suspend fun triggerEnterpriseManagedWipe(): OperationFeedback {
        val prefs = preferencesStore.preferencesFlow.first()
        if (prefs.managementMode != ManagementMode.ENTERPRISE_MANAGED) {
            return OperationFeedback.Error("Not supported on this device: managed wipe is disabled in Personal Companion mode.")
        }
        val result = enterpriseController.wipeManagedDevice()
        return handleEnterpriseActionResult("Enterprise managed-device wipe", result) {}
    }

    private suspend fun handleEnterpriseActionResult(
        actionName: String,
        result: EnterpriseActionResult,
        onApplied: suspend () -> Unit,
    ): OperationFeedback {
        return when (result) {
            is EnterpriseActionResult.Applied -> {
                onApplied()
                recordAuditEvent(AuditEventType.ENTERPRISE_POLICY_APPLIED, "$actionName: ${result.message}")
                OperationFeedback.Info(result.message)
            }
            is EnterpriseActionResult.NotSupported -> {
                recordAuditEvent(AuditEventType.ENTERPRISE_POLICY_UNSUPPORTED, "$actionName: ${result.message}")
                OperationFeedback.Error(result.message)
            }
            is EnterpriseActionResult.ValidationRejected -> {
                OperationFeedback.Error(result.message)
            }
        }
    }

    private suspend fun reportEnterprisePolicyBestEffort(policy: EnterprisePolicyState) {
        val session = _sessionFlow.value ?: return
        NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 1) {
            apiService.reportEnterprisePolicyState(
                deviceId = session.deviceId,
                request = EnterprisePolicyDto(
                    organizationId = policy.organizationId ?: session.organizationId.orEmpty(),
                    organizationName = policy.organizationName.ifBlank { session.organizationName.orEmpty() },
                    screenLockLevel = policy.screenLockLevel.name,
                    cameraRestricted = policy.cameraRestricted,
                    usbTransferRestricted = policy.usbTransferRestricted,
                    managedWifiSsid = policy.managedWifiSsid,
                    restrictedPackages = policy.restrictedPackages,
                    updatedAtEpochMs = clock(),
                ),
            )
        }
    }

    override suspend fun unlinkDevice(): OperationFeedback {
        val session = _sessionFlow.value
        ContinuousLocationService.stop(context)
        workScheduler.cancelAllWork()

        var serverNotified = false
        if (session != null) {
            val result = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 1) {
                apiService.unlinkDevice(
                    deviceId = session.deviceId,
                    request = UnlinkDeviceRequest(),
                )
            }
            serverNotified = result is ApiResult.Success
        }

        recordAuditEventLocalOnly(
            AuditEventType.UNLINKED,
            if (serverNotified) {
                "Device unlinked from server and local credentials wiped."
            } else {
                "Local credentials and offline queue wiped (server unreachable during unlink)."
            },
        )
        tokenStore.clearSession()
        offlineQueue.clearAll()
        preferencesStore.resetDeviceStatePreservingDisclosure()
        _sessionFlow.value = null
        _visibleAppInventoryFlow.value = emptyList()
        _connectionStateFlow.value = ConnectionState.OFFLINE

        return if (serverNotified) {
            OperationFeedback.Info("Device unlinked and all local tokens cleared.")
        } else {
            OperationFeedback.Info("Local tokens and queue cleared. Also remove this device on your dashboard if offline.")
        }
    }

    override suspend fun revokeSession(): OperationFeedback {
        val session = _sessionFlow.value ?: return OperationFeedback.Error("No active session to revoke.")
        ContinuousLocationService.stop(context)
        workScheduler.cancelAllWork()

        NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 1) {
            apiService.revokeSession(
                RevokeSessionRequest(
                    deviceId = session.deviceId,
                    refreshToken = session.refreshToken,
                ),
            )
        }

        recordAuditEventLocalOnly(
            AuditEventType.SESSION_REVOKED,
            "Session token revoked by user; re-authentication required.",
        )
        tokenStore.clearSession()
        offlineQueue.clearTelemetry()
        _sessionFlow.value = null
        _connectionStateFlow.value = ConnectionState.AUTH_REQUIRED
        return OperationFeedback.Info("Session revoked and local tokens deleted.")
    }

    override suspend fun fetchExportInstructions(): ApiResult<ExportDataInstructionsResponse> {
        val session = _sessionFlow.value ?: return ApiResult.Unauthorized("Link this device first.")
        recordAuditEvent(
            AuditEventType.EXPORT_INSTRUCTIONS_VIEWED,
            "User viewed data export instructions.",
        )
        return NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 1) {
            apiService.getExportInstructions(session.deviceId)
        }
    }

    override suspend fun requestDeleteCollectedData(): ApiResult<DeleteDataResponse> {
        val session = _sessionFlow.value ?: return ApiResult.Unauthorized("Link this device first.")
        offlineQueue.clearTelemetry()
        recordAuditEvent(
            AuditEventType.DELETE_DATA_REQUESTED,
            "User requested deletion of collected telemetry data.",
        )
        return NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
            apiService.requestDeleteData(
                deviceId = session.deviceId,
                request = DeleteDataRequest(requestedAtEpochMs = clock()),
            )
        }
    }

    override suspend fun registerPushTokenIfLinked(fcmToken: String) {
        val session = _sessionFlow.value ?: return
        if (fcmToken.isBlank()) return
        NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
            apiService.registerPushToken(
                deviceId = session.deviceId,
                request = PushTokenRequest(fcmToken = fcmToken),
            )
        }
    }

    override fun handleSessionExpiredFromInterceptor() {
        ContinuousLocationService.stop(context)
        workScheduler.cancelAllWork()
        tokenStore.clearSession()
        _sessionFlow.value = null
        _connectionStateFlow.value = ConnectionState.AUTH_REQUIRED
    }

    private suspend fun handleDeviceRevoked() {
        ContinuousLocationService.stop(context)
        workScheduler.cancelAllWork()
        tokenStore.clearSession()
        offlineQueue.clearAll()
        preferencesStore.resetDeviceStatePreservingDisclosure()
        _sessionFlow.value = null
        _visibleAppInventoryFlow.value = emptyList()
        _connectionStateFlow.value = ConnectionState.AUTH_REQUIRED
        recordAuditEventLocalOnly(
            AuditEventType.SESSION_REVOKED,
            "Device link was revoked by server (HTTP 403 DEVICE_REVOKED). Local pairing state cleared.",
        )
    }

    private suspend fun sendCommandAck(
        deviceId: String,
        commandId: String,
        ack: CommandAckRequest,
    ): Boolean {
        val result = NetworkModule.executeApiCall(moshi = moshi, maxAttempts = 2) {
            apiService.acknowledgeCommand(deviceId, commandId, ack)
        }
        if (result is ApiResult.HttpError &&
            result.statusCode == 403 &&
            result.errorCode.equals("DEVICE_REVOKED", ignoreCase = true)
        ) {
            handleDeviceRevoked()
            return false
        }
        return result is ApiResult.Success
    }

    private suspend fun recordAuditEvent(type: AuditEventType, summary: String) {
        val now = clock()
        val id = UUID.randomUUID().toString()
        val safeSummary = RedactingLogger.redact(summary)
        preferencesStore.appendAuditRecord(
            LocalAuditRecord(
                id = id,
                eventType = type,
                summary = safeSummary,
                timestampEpochMs = now,
            ),
        )
        if (_sessionFlow.value != null) {
            offlineQueue.enqueueAudit(
                AuditEventDto(
                    eventId = id,
                    eventType = type.name,
                    summary = safeSummary,
                    occurredAtEpochMs = now,
                ),
            )
        }
    }

    private suspend fun recordAuditEventLocalOnly(type: AuditEventType, summary: String) {
        preferencesStore.appendAuditRecord(
            LocalAuditRecord(
                id = UUID.randomUUID().toString(),
                eventType = type,
                summary = RedactingLogger.redact(summary),
                timestampEpochMs = clock(),
            ),
        )
    }

    private fun applyContinuousLocationServiceState(consent: ConsentState) {
        if (consent.continuousLocationEnabled && !consent.collectionPaused && hasAnyLocationPermission()) {
            ContinuousLocationService.start(context)
        } else {
            ContinuousLocationService.stop(context)
        }
    }

    companion object {
        private const val TAG = "CompanionRepository"
    }
}
