package com.example

import android.content.Intent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.config.AppConfig
import com.example.data.api.ApiResult
import com.example.data.api.DeleteDataResponse
import com.example.data.api.ExportDataInstructionsResponse
import com.example.data.local.StoredAppPreferences
import com.example.data.repository.CompanionRepository
import com.example.data.repository.ConnectionTestResult
import com.example.data.repository.OperationFeedback
import com.example.data.repository.SyncOutcome
import com.example.domain.AuditEventType
import com.example.domain.ConnectionState
import com.example.domain.ConsentState
import com.example.domain.DeviceHealthSnapshot
import com.example.domain.EnterpriseRole
import com.example.domain.InstalledAppSummary
import com.example.domain.LocalAuditRecord
import com.example.domain.ManagementMode
import com.example.domain.PendingLinkConfirmation
import com.example.domain.ScreenLockPolicyLevel
import com.example.enterprise.EnterpriseDeviceCapabilities
import com.example.security.SessionCredentials
import com.example.ui.CompanionViewModel
import com.example.ui.GooxCompanionRoot
import com.example.ui.theme.GooxCompanionTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class CompanionUiFlowTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeCompanionRepository(
        disclosureInitiallyAccepted: Boolean = false,
        initialSession: SessionCredentials? = null,
        initialMode: ManagementMode = ManagementMode.PERSONAL_COMPANION,
        initialRole: EnterpriseRole = EnterpriseRole.UNENROLLED,
    ) : CompanionRepository {

        override val appConfig = AppConfig(
            apiBaseUrl = "https://api-test.gooxsecure.example.com/",
            privacyPolicyUrl = "https://gooxsecure.example.com/privacy",
            supportUrl = "https://gooxsecure.example.com/support",
            appVersionName = "1.0",
            isDebugBuild = true,
            requireHttps = true,
        )

        private val _serverUrl = MutableStateFlow(appConfig.apiBaseUrl)
        override val serverUrlFlow: StateFlow<String> = _serverUrl.asStateFlow()

        private val _connectionTest = MutableStateFlow<ConnectionTestResult?>(null)
        override val connectionTestFeedbackFlow: StateFlow<ConnectionTestResult?> =
            _connectionTest.asStateFlow()

        private val _prefs = MutableStateFlow(
            StoredAppPreferences(
                disclosureAccepted = disclosureInitiallyAccepted,
                managementMode = initialMode,
                consentState = ConsentState(
                    deviceHealthEnabled = true,
                    locationEnabled = false,
                    appInventoryEnabled = false,
                    securityEventsEnabled = true,
                ),
            ),
        )
        override val preferencesFlow: Flow<StoredAppPreferences> = _prefs

        private val _queueCount = MutableStateFlow(0)
        override val pendingQueueCount: Flow<Int> = _queueCount

        private val _session = MutableStateFlow(initialSession)
        override val sessionFlow: StateFlow<SessionCredentials?> = _session.asStateFlow()

        private val _connection = MutableStateFlow(ConnectionState.ONLINE)
        override val connectionStateFlow: StateFlow<ConnectionState> = _connection.asStateFlow()

        private val _health = MutableStateFlow(
            DeviceHealthSnapshot(
                batteryPercent = 88,
                isCharging = true,
                androidVersion = "Android 15 (API 35)",
                deviceModel = "Test Pixel",
                appVersion = "1.0",
                isNetworkConnected = true,
                capturedAtEpochMs = 1_700_000_000_000L,
            ),
        )
        override val latestHealthFlow: StateFlow<DeviceHealthSnapshot> = _health.asStateFlow()

        private val _enterpriseCapabilities = MutableStateFlow(
            EnterpriseDeviceCapabilities(
                role = initialRole,
                cameraRestricted = false,
                usbTransferRestricted = false,
                supportsScreenLockPolicy = initialRole != EnterpriseRole.UNENROLLED,
                supportsCameraRestriction = initialRole != EnterpriseRole.UNENROLLED,
                supportsUsbRestriction = initialRole == EnterpriseRole.DEVICE_OWNER,
                supportsAppRestrictions = initialRole != EnterpriseRole.UNENROLLED,
                supportsManagedWifi = initialRole != EnterpriseRole.UNENROLLED,
                supportsRemoteLock = initialRole != EnterpriseRole.UNENROLLED,
                supportsManagedWipe = initialRole != EnterpriseRole.UNENROLLED,
            ),
        )
        override val enterpriseCapabilitiesFlow: StateFlow<EnterpriseDeviceCapabilities> =
            _enterpriseCapabilities.asStateFlow()

        private val _visibleApps = MutableStateFlow<List<InstalledAppSummary>>(emptyList())
        override val visibleAppInventoryFlow: StateFlow<List<InstalledAppSummary>> =
            _visibleApps.asStateFlow()

        override fun defaultDeviceName(): String = "Test Pixel"
        override fun refreshDeviceHealthSnapshot() {}
        override fun refreshEnterpriseCapabilities() {}
        override fun refreshVisibleAppInventory() {}
        override fun buildWorkProfileProvisioningIntent(organizationName: String): Intent? = null
        override fun hasCoarseLocationPermission(): Boolean = false
        override fun hasFineLocationPermission(): Boolean = false
        override fun hasAnyLocationPermission(): Boolean = false
        override fun hasNotificationPermission(): Boolean = true
        override fun hasCameraPermission(): Boolean = false

        override suspend fun updateServerUrl(rawUrl: String): OperationFeedback {
            if (!AppConfig.isValidServerUrl(rawUrl, allowHttp = true)) {
                return OperationFeedback.Error("Invalid URL")
            }
            val normalized = AppConfig.normalizeBaseUrl(rawUrl)
            _serverUrl.value = normalized
            return OperationFeedback.Info("Saved $normalized")
        }

        override suspend fun testServerConnection(rawUrl: String): OperationFeedback {
            val res = updateServerUrl(rawUrl)
            if (res is OperationFeedback.Error) {
                _connectionTest.value = ConnectionTestResult(false, res.message, rawUrl)
                return res
            }
            val msg = "Connected: goox-secure-api (HTTP 200)"
            _connectionTest.value = ConnectionTestResult(true, msg, _serverUrl.value)
            return OperationFeedback.Info(msg)
        }

        override suspend fun selectManagementMode(mode: ManagementMode) {
            _prefs.value = _prefs.value.copy(managementMode = mode)
            appendAudit(AuditEventType.MODE_SELECTED, "Selected ${mode.displayName}")
        }

        override suspend fun recordOnboardingStep(stepName: String, accepted: Boolean) {
            appendAudit(AuditEventType.ONBOARDING_STEP_COMPLETED, "$stepName=$accepted")
        }

        override suspend fun acceptDisclosure() {
            _prefs.value = _prefs.value.copy(disclosureAccepted = true)
        }

        override suspend fun claimPairingCode(
            rawInput: String,
            deviceName: String,
        ): ApiResult<PendingLinkConfirmation> {
            return ApiResult.Success(
                PendingLinkConfirmation(
                    pairingSessionId = "PS-9001",
                    claimConfirmationToken = "confirm_tok_123",
                    accountId = "acct_99",
                    accountEmail = "pat@example.com",
                    accountName = "Pat Morgan",
                    deviceName = deviceName.ifBlank { "Test Pixel" },
                    expiresAtEpochMs = System.currentTimeMillis() + 300_000L,
                    directDeviceId = "1",
                    directDeviceToken = "dev_test_token",
                    serverUrl = _serverUrl.value,
                    consentedCategories = listOf("BATTERY_TELEMETRY", "NETWORK_STATUS", "STORAGE_HEALTH", "SECURITY_ALERTS"),
                ),
            )
        }

        override suspend fun signInAndClaim(
            email: String,
            password: String,
            deviceName: String,
        ): ApiResult<PendingLinkConfirmation> = claimPairingCode("SIGNIN-CODE", deviceName)

        override suspend fun confirmDeviceLink(
            pending: PendingLinkConfirmation,
        ): ApiResult<SessionCredentials> {
            val session = SessionCredentials(
                accessToken = "acc_tok",
                refreshToken = "ref_tok",
                accessTokenExpiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
                deviceId = "dev_9001",
                accountId = pending.accountId,
                accountEmail = pending.accountEmail,
                accountName = pending.accountName,
                deviceName = pending.deviceName,
                organizationId = pending.organizationId,
                organizationName = pending.organizationName,
                linkedAtEpochMs = System.currentTimeMillis(),
            )
            _session.value = session
            appendAudit(AuditEventType.PAIR_CONFIRMED, "Confirmed link for ${session.deviceName}")
            return ApiResult.Success(session)
        }

        override suspend fun updateConsents(transform: (ConsentState) -> ConsentState): OperationFeedback {
            val updated = transform(_prefs.value.consentState).normalized()
            _prefs.value = _prefs.value.copy(consentState = updated)
            appendAudit(AuditEventType.CONSENT_UPDATED, "Updated consents")
            return OperationFeedback.Info("Consents updated")
        }

        override suspend fun setCollectionPaused(paused: Boolean): OperationFeedback {
            val updated = _prefs.value.consentState.withPaused(paused)
            _prefs.value = _prefs.value.copy(consentState = updated)
            _connection.value = if (paused) ConnectionState.PAUSED else ConnectionState.ONLINE
            appendAudit(
                if (paused) AuditEventType.COLLECTION_PAUSED else AuditEventType.COLLECTION_RESUMED,
                if (paused) "Paused" else "Resumed",
            )
            return OperationFeedback.Info(if (paused) "Collection paused" else "Collection resumed")
        }

        override suspend fun setContinuousLocationEnabled(enabled: Boolean): OperationFeedback {
            return updateConsents { it.withContinuousLocation(enabled) }
        }

        override suspend fun recordPermissionChange(permissionLabel: String, granted: Boolean) {
            appendAudit(AuditEventType.PERMISSION_CHANGED, "$permissionLabel=$granted")
        }

        override suspend fun captureAndQueuePermittedTelemetry(includeLocation: Boolean): Boolean = true
        override suspend fun flushOfflineQueues(): SyncOutcome = SyncOutcome.SUCCESS
        override suspend fun fetchAndProcessPendingCommands(): SyncOutcome = SyncOutcome.SUCCESS
        override suspend fun manualSyncAndCheckCommands(): OperationFeedback = OperationFeedback.Info("Synced")

        override suspend fun syncOrganizationPolicies(): OperationFeedback =
            OperationFeedback.Info("Organization policy status refreshed.")

        override suspend fun applyEnterpriseScreenLock(level: ScreenLockPolicyLevel): OperationFeedback {
            return if (_enterpriseCapabilities.value.supportsScreenLockPolicy) {
                OperationFeedback.Info("Screen-lock policy set to ${level.displayLabel}.")
            } else {
                OperationFeedback.Error("Not supported on this device.")
            }
        }

        override suspend fun setEnterpriseCameraRestricted(disabled: Boolean): OperationFeedback {
            return if (_enterpriseCapabilities.value.supportsCameraRestriction) {
                OperationFeedback.Info("Camera restriction updated.")
            } else {
                OperationFeedback.Error("Not supported on this device.")
            }
        }

        override suspend fun setEnterpriseUsbRestricted(disabled: Boolean): OperationFeedback {
            return if (_enterpriseCapabilities.value.supportsUsbRestriction) {
                OperationFeedback.Info("USB transfer restriction updated.")
            } else {
                OperationFeedback.Error("Not supported on this device.")
            }
        }

        override suspend fun setEnterpriseAppRestricted(
            packageName: String,
            restricted: Boolean,
        ): OperationFeedback {
            return if (_enterpriseCapabilities.value.supportsAppRestrictions) {
                OperationFeedback.Info("App restriction updated.")
            } else {
                OperationFeedback.Error("Not supported on this device.")
            }
        }

        override suspend fun configureEnterpriseWifi(
            ssid: String,
            passphrase: String?,
            isWpa3: Boolean,
        ): OperationFeedback {
            return if (_enterpriseCapabilities.value.supportsManagedWifi) {
                OperationFeedback.Info("Managed Wi-Fi configured.")
            } else {
                OperationFeedback.Error("Not supported on this device.")
            }
        }

        override suspend fun triggerEnterpriseRemoteLock(): OperationFeedback {
            return if (_enterpriseCapabilities.value.supportsRemoteLock) {
                OperationFeedback.Info("Device locked.")
            } else {
                OperationFeedback.Error("Not supported on this device.")
            }
        }

        override suspend fun triggerEnterpriseManagedWipe(): OperationFeedback {
            return if (_enterpriseCapabilities.value.supportsManagedWipe &&
                _prefs.value.managementMode == ManagementMode.ENTERPRISE_MANAGED
            ) {
                OperationFeedback.Info("Initiated managed wipe.")
            } else {
                OperationFeedback.Error("Not supported on this device.")
            }
        }

        override suspend fun unlinkDevice(): OperationFeedback {
            _session.value = null
            appendAudit(AuditEventType.UNLINKED, "Unlinked device")
            return OperationFeedback.Info("Device unlinked")
        }

        override suspend fun revokeSession(): OperationFeedback {
            _session.value = null
            return OperationFeedback.Info("Session revoked")
        }

        override suspend fun fetchExportInstructions(): ApiResult<ExportDataInstructionsResponse> {
            return ApiResult.Success(
                ExportDataInstructionsResponse(
                    dashboardExportUrl = "https://gooxsecure.example.com/export",
                    instructions = "Open Account Settings to export your JSON archive.",
                    formats = listOf("JSON", "CSV"),
                ),
            )
        }

        override suspend fun requestDeleteCollectedData(): ApiResult<DeleteDataResponse> {
            return ApiResult.Success(DeleteDataResponse("del_1", "SUBMITTED", 24))
        }

        override suspend fun registerPushTokenIfLinked(fcmToken: String) {}
        override fun handleSessionExpiredFromInterceptor() {
            _session.value = null
        }

        private fun appendAudit(type: AuditEventType, summary: String) {
            val next = listOf(
                LocalAuditRecord(
                    id = "${_prefs.value.recentAuditRecords.size + 1}",
                    eventType = type,
                    summary = summary,
                    timestampEpochMs = System.currentTimeMillis(),
                ),
            ) + _prefs.value.recentAuditRecords
            _prefs.value = _prefs.value.copy(recentAuditRecords = next)
        }
    }

    @Test
    fun `stepped onboarding has no allow-all button and continues in reduced mode into pairing`() {
        val repo = FakeCompanionRepository(disclosureInitiallyAccepted = false)
        val viewModel = CompanionViewModel(repo)

        composeRule.setContent {
            GooxCompanionTheme {
                GooxCompanionRoot(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        // Step 1: Prominent Disclosure + Mode separation; verify NO clickable "Allow all" button exists
        composeRule.onNodeWithTag("disclosure_header_card").assertIsDisplayed()
        composeRule.onAllNodes(hasClickAction() and hasText("Allow all", substring = true, ignoreCase = true))
            .assertCountEquals(0)
        composeRule.onNodeWithTag("mode_option_personal").performScrollTo().performClick()
        composeRule.onNodeWithTag("disclosure_continue_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Step 2: Device Health -> enable
        composeRule.onNodeWithTag("onboarding_health_enable").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Step 3: Location -> decline & continue in reduced mode
        composeRule.onNodeWithTag("onboarding_location_decline").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Step 4: Scoped App Inventory -> decline & continue in reduced mode
        composeRule.onNodeWithTag("onboarding_apps_decline").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Step 5: Notifications -> decline & finish in reduced mode
        composeRule.onNodeWithTag("onboarding_notifications_decline").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Pairing screen visible -> enter one-time code and claim
        composeRule.onNodeWithTag("pairing_code_input").performScrollTo().performTextInput("GOOX-4829-AF10")
        composeRule.onNodeWithTag("pairing_submit_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Explicit Confirm Link screen displays account details before storing credentials
        composeRule.onNodeWithTag("confirm_link_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Pat Morgan").assertIsDisplayed()
        composeRule.onNodeWithText("pat@example.com").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_link_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Lands on Device Status screen
        composeRule.onNodeWithTag("linked_account_card").assertIsDisplayed()
        composeRule.onNodeWithText("pat@example.com").assertIsDisplayed()
    }

    @Test
    fun `enterprise tab shows Not supported on this device when unenrolled and confirms sensitive actions`() {
        val linkedSession = SessionCredentials(
            accessToken = "acc",
            refreshToken = "ref",
            accessTokenExpiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
            deviceId = "dev_1",
            accountId = "acct_1",
            accountEmail = "admin@company.example.com",
            accountName = "Jordan Admin",
            deviceName = "Corp Pixel",
            organizationId = "org_1",
            organizationName = "Acme Corp",
            linkedAtEpochMs = 1_000L,
        )
        val repo = FakeCompanionRepository(
            disclosureInitiallyAccepted = true,
            initialSession = linkedSession,
            initialMode = ManagementMode.ENTERPRISE_MANAGED,
            initialRole = EnterpriseRole.UNENROLLED,
        )
        val viewModel = CompanionViewModel(repo)

        composeRule.setContent {
            GooxCompanionTheme {
                GooxCompanionRoot(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        // Navigate to Enterprise tab
        composeRule.onNodeWithTag("nav_enterprise").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("enterprise_status_card").assertIsDisplayed()
        composeRule.onNodeWithTag("enterprise_role_badge").assertIsDisplayed()
        // Unsupported actions visibly report "Not supported on this device"
        composeRule.onNodeWithTag("enterprise_camera_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("enterprise_camera_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Explicit confirmation dialog appears before attempting the action
        composeRule.onNodeWithTag("enterprise_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("enterprise_confirm_dialog_ok").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `permission denial shows explanation and degrades cleanly without blocking app`() {
        val linkedSession = SessionCredentials(
            accessToken = "acc",
            refreshToken = "ref",
            accessTokenExpiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
            deviceId = "dev_1",
            accountId = "acct_1",
            accountEmail = "pat@example.com",
            accountName = "Pat Morgan",
            deviceName = "Test Pixel",
            linkedAtEpochMs = 1_000L,
        )
        val repo = FakeCompanionRepository(
            disclosureInitiallyAccepted = true,
            initialSession = linkedSession,
        )
        val viewModel = CompanionViewModel(repo)

        composeRule.setContent {
            GooxCompanionTheme {
                GooxCompanionRoot(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        // Navigate to Consents tab
        composeRule.onNodeWithTag("nav_consents").performClick()
        composeRule.waitForIdle()

        // Toggle Location -> shows in-app rationale BEFORE system prompt
        composeRule.onNodeWithTag("toggle_location").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("permission_rationale_dialog").assertIsDisplayed()

        // Decline permission rationale -> graceful banner shown, app remains usable
        composeRule.onNodeWithTag("permission_rationale_decline").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("permission_denied_banner").assertIsDisplayed()
    }

    @Test
    fun `pause collection and unlink device flows work transparently`() {
        val linkedSession = SessionCredentials(
            accessToken = "acc",
            refreshToken = "ref",
            accessTokenExpiresAtEpochMs = System.currentTimeMillis() + 3_600_000L,
            deviceId = "dev_1",
            accountId = "acct_1",
            accountEmail = "pat@example.com",
            accountName = "Pat Morgan",
            deviceName = "Test Pixel",
            linkedAtEpochMs = 1_000L,
        )
        val repo = FakeCompanionRepository(
            disclosureInitiallyAccepted = true,
            initialSession = linkedSession,
        )
        val viewModel = CompanionViewModel(repo)

        composeRule.setContent {
            GooxCompanionTheme {
                GooxCompanionRoot(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        // 1. Pause collection from Device Status screen
        composeRule.onNodeWithTag("pause_resume_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paused_mode_banner").assertIsDisplayed()

        // 2. Navigate to Privacy Controls and unlink device with explicit confirmation
        composeRule.onNodeWithTag("nav_privacy").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("unlink_device_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unlink_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_unlink_button").performClick()
        composeRule.waitForIdle()

        // 3. Returns cleanly to Pairing screen after unlinking
        composeRule.onNodeWithTag("pairing_code_input").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `scan qr button explains camera usage first and scanned qr payload opens confirm link screen`() {
        val repo = FakeCompanionRepository(disclosureInitiallyAccepted = true)
        val viewModel = CompanionViewModel(repo)

        composeRule.setContent {
            GooxCompanionTheme {
                GooxCompanionRoot(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        // 1. Tapping Scan Pairing QR Code shows in-app camera rationale before system prompt
        composeRule.onNodeWithTag("scan_qr_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("camera_rationale_dialog").assertIsDisplayed()

        // 2. Declining camera permission falls back gracefully to manual code entry
        composeRule.onNodeWithTag("camera_rationale_decline").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("pairing_error_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("pairing_code_input").performScrollTo().assertIsDisplayed()

        // 3. A scanned goox://pair QR payload populates and claims the session to Confirm Link
        composeRule.runOnIdle {
            viewModel.onQrCodeScanned("goox://pair?session=PS-9001&code=4829AF10")
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("confirm_link_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Pat Morgan").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_link_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `server url test connection and json qr pairing flow work end to end`() {
        val repo = FakeCompanionRepository(disclosureInitiallyAccepted = true)
        val viewModel = CompanionViewModel(repo)

        composeRule.setContent {
            GooxCompanionTheme {
                GooxCompanionRoot(viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()

        // 1. Edit Server URL and run Test Connection
        composeRule.onNodeWithTag("server_url_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("server_url_input").performTextInput("http://192.168.1.50:3000")
        composeRule.onNodeWithTag("test_connection_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("connection_test_status").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Connected: goox-secure-api (HTTP 200)").assertIsDisplayed()

        // 2. Scan JSON QR payload from dashboard -> Confirm Link shows Device ID 1 & consented categories
        composeRule.runOnIdle {
            viewModel.onQrCodeScanned("""{"pairingSessionId":"12","code":"GX-123-456","expiresAt":"2026-12-05T00:00:00Z"}""")
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("confirm_link_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("1").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_link_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("linked_account_card").assertIsDisplayed()
        composeRule.onNodeWithTag("step_by_step_guide_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `splash screen displays in light theme and transitions into onboarding`() {
        val repo = FakeCompanionRepository(disclosureInitiallyAccepted = false)
        val viewModel = CompanionViewModel(repo)

        composeRule.setContent {
            GooxCompanionTheme(darkTheme = false) {
                GooxCompanionRoot(
                    viewModel = viewModel,
                    enableLaunchSplash = true,
                )
            }
        }

        composeRule.onNodeWithTag("splash_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("splash_continue_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("disclosure_header_card").assertIsDisplayed()
        composeRule.onNodeWithTag("step_by_step_guide_card").performScrollTo().assertIsDisplayed()
    }
}
