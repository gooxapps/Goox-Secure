package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.config.AppConfig
import com.example.ui.screens.ConsentPermissionsScreen
import com.example.ui.screens.DeviceStatusScreen
import com.example.ui.screens.EnterpriseManagementScreen
import com.example.ui.screens.OnboardingDisclosureScreen
import com.example.ui.screens.PairingScreen
import com.example.ui.screens.PrivacyControlsScreen
import com.example.ui.screens.SplashScreen
import kotlinx.coroutines.delay

@Composable
fun GooxCompanionRoot(
    viewModel: CompanionViewModel,
    modifier: Modifier = Modifier,
    enableLaunchSplash: Boolean = false,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var activePermissionPurpose by remember { mutableStateOf("RUNTIME_PERMISSION") }
    var showSplash by remember(enableLaunchSplash) { mutableStateOf(enableLaunchSplash) }

    LaunchedEffect(enableLaunchSplash) {
        if (enableLaunchSplash) {
            delay(1300L)
            showSplash = false
        }
    }

    val openExternalUrl: (String) -> Unit = remember(context) {
        { url ->
            if (AppConfig.isSafeExternalUrl(url)) {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    context.startActivity(intent)
                }
            }
        }
    }

    val launchWorkProfileEnrollment: () -> Unit = remember(context, viewModel) {
        {
            val intent = viewModel.buildWorkProfileIntent()
            if (intent != null) {
                runCatching { context.startActivity(intent) }
            }
            viewModel.refreshRuntimeStatus()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        viewModel.onSystemPermissionsResult(activePermissionPurpose, results)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onCameraPermissionResult(granted)
    }

    LaunchedEffect(state.snackbarMessage) {
        val message = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearSnackbar()
    }

    if (showSplash) {
        SplashScreen(
            onContinue = { showSplash = false },
            modifier = modifier,
        )
        return
    }

    if (!state.isInitialized) {
        SplashScreen(
            onContinue = {},
            modifier = modifier,
        )
        return
    }

    if (!state.disclosureAccepted) {
        BackHandler(enabled = state.onboardingStep > 0) {
            viewModel.previousOnboardingStep()
        }
        OnboardingDisclosureScreen(
            state = state,
            onSelectMode = viewModel::selectManagementMode,
            onStartSteps = { viewModel.advanceOnboardingStep("Mode & Transparency Review", true) },
            onBackStep = viewModel::previousOnboardingStep,
            onDecisionHealth = viewModel::completeOnboardingHealthStep,
            onRequestLocationPermission = {
                activePermissionPurpose = CompanionViewModel.PURPOSE_ONBOARDING_LOCATION
                permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION))
            },
            onDeclineLocation = viewModel::completeOnboardingLocationStepDeclined,
            onDecisionAppInventory = viewModel::completeOnboardingModeSpecificStep,
            onStartWorkProfileEnrollment = {
                launchWorkProfileEnrollment()
                viewModel.completeOnboardingModeSpecificStep(true)
            },
            onContinueEnterpriseReduced = { viewModel.completeOnboardingModeSpecificStep(false) },
            onRequestNotificationPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    activePermissionPurpose = CompanionViewModel.PURPOSE_ONBOARDING_NOTIFICATIONS
                    permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                } else {
                    viewModel.finishOnboardingNotificationsStep(true)
                }
            },
            onDeclineNotifications = { viewModel.finishOnboardingNotificationsStep(false) },
            onOpenPrivacyPolicy = openExternalUrl,
            modifier = modifier,
        )
        return
    }

    if (state.session == null) {
        BackHandler(enabled = state.pendingLink != null) {
            viewModel.cancelPendingLink()
        }
        PairingScreen(
            state = state,
            onServerUrlChanged = viewModel::updateServerUrlInput,
            onTestConnection = viewModel::testServerConnection,
            onSelectMode = viewModel::setPairingMode,
            onPairingCodeChanged = viewModel::updatePairingCode,
            onEmailChanged = viewModel::updateSignInEmail,
            onPasswordChanged = viewModel::updateSignInPassword,
            onDeviceNameChanged = viewModel::updateDeviceName,
            onRequestScanQr = viewModel::requestOpenQrScanner,
            onContinueCameraPermission = {
                viewModel.dismissCameraRationale(declinedByUser = false)
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            },
            onDeclineCameraPermission = {
                viewModel.dismissCameraRationale(declinedByUser = true)
            },
            onQrCodeScanned = viewModel::onQrCodeScanned,
            onDismissQrScanner = viewModel::closeQrScanner,
            onSubmitClaim = viewModel::submitPairingClaim,
            onConfirmLink = viewModel::confirmPendingLink,
            onCancelConfirm = viewModel::cancelPendingLink,
            modifier = modifier,
        )
        return
    }

    BackHandler(enabled = state.activeTab != CompanionTab.STATUS) {
        viewModel.selectTab(CompanionTab.STATUS)
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        CompanionTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { TabIcon(tab = tab, selected = selected) },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        CompanionTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { TabIcon(tab = tab, selected = selected) },
                                label = { Text(tabLabel(tab)) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val contentModifier = Modifier.widthIn(max = 760.dp)
                    when (state.activeTab) {
                        CompanionTab.STATUS -> DeviceStatusScreen(
                            state = state,
                            onTogglePause = viewModel::toggleCollectionPaused,
                            onSyncNow = viewModel::triggerManualSync,
                            onCheckCommands = viewModel::triggerCheckCommands,
                            modifier = contentModifier,
                        )

                        CompanionTab.ENTERPRISE -> EnterpriseManagementScreen(
                            state = state,
                            onSwitchMode = viewModel::selectManagementMode,
                            onLaunchWorkProfileEnrollment = launchWorkProfileEnrollment,
                            onSyncPolicies = viewModel::syncOrganizationPolicies,
                            onRequestAction = viewModel::requestEnterpriseConfirmation,
                            onConfirmAction = viewModel::confirmEnterpriseAction,
                            onDismissAction = viewModel::dismissEnterpriseConfirmation,
                            onOpenWifiDialog = viewModel::openWifiConfigDialog,
                            onDismissWifiDialog = viewModel::dismissWifiConfigDialog,
                            onSubmitWifi = viewModel::submitManagedWifi,
                            onOpenAppRestrictionDialog = viewModel::openAppRestrictionDialog,
                            onDismissAppRestrictionDialog = viewModel::dismissAppRestrictionDialog,
                            onSubmitAppRestriction = viewModel::submitAppRestriction,
                            modifier = contentModifier,
                        )

                        CompanionTab.CONSENTS -> ConsentPermissionsScreen(
                            state = state,
                            onToggleHealth = viewModel::setDeviceHealthEnabled,
                            onToggleLocation = viewModel::setLocationEnabled,
                            onSelectPrecision = viewModel::setLocationPrecision,
                            onToggleContinuousLocation = viewModel::setContinuousLocationEnabled,
                            onToggleAppInventory = viewModel::requestAppInventoryToggle,
                            onConfirmAppInventory = viewModel::confirmEnableAppInventory,
                            onDismissAppInventory = viewModel::dismissAppInventoryConfirmDialog,
                            onToggleSecurityEvents = viewModel::setSecurityEventsEnabled,
                            onAcceptPermissionRationale = {
                                val rationale = state.pendingPermissionRationale
                                val perms = rationale?.permissions.orEmpty()
                                if (perms.isNotEmpty() && rationale != null) {
                                    activePermissionPurpose = rationale.purposeTag
                                    permissionLauncher.launch(perms.toTypedArray())
                                }
                            },
                            onDeclinePermissionRationale = viewModel::dismissPermissionRationale,
                            modifier = contentModifier,
                        )

                        CompanionTab.PRIVACY -> PrivacyControlsScreen(
                            state = state,
                            onTogglePause = viewModel::toggleCollectionPaused,
                            onRevokeSession = viewModel::revokeSession,
                            onRequestUnlink = viewModel::openUnlinkDialog,
                            onConfirmUnlink = viewModel::confirmUnlinkDevice,
                            onDismissUnlink = viewModel::dismissUnlinkDialog,
                            onOpenExportInstructions = viewModel::openExportInstructions,
                            onDismissExportDialog = viewModel::dismissExportDialog,
                            onRequestDeleteData = viewModel::openDeleteDataDialog,
                            onConfirmDeleteData = viewModel::confirmDeleteCollectedData,
                            onDismissDeleteData = viewModel::dismissDeleteDataDialog,
                            onOpenExternalUrl = openExternalUrl,
                            modifier = contentModifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: CompanionTab, selected: Boolean) {
    val icon = when (tab) {
        CompanionTab.STATUS -> if (selected) Icons.Filled.Shield else Icons.Outlined.Shield
        CompanionTab.ENTERPRISE -> if (selected) Icons.Filled.Business else Icons.Outlined.Business
        CompanionTab.CONSENTS -> if (selected) Icons.Filled.Tune else Icons.Outlined.Tune
        CompanionTab.PRIVACY -> if (selected) Icons.Filled.AdminPanelSettings else Icons.Outlined.AdminPanelSettings
    }
    Icon(imageVector = icon, contentDescription = tabLabel(tab))
}

@Composable
private fun tabLabel(tab: CompanionTab): String = when (tab) {
    CompanionTab.STATUS -> stringResource(R.string.nav_status)
    CompanionTab.ENTERPRISE -> stringResource(R.string.nav_enterprise)
    CompanionTab.CONSENTS -> stringResource(R.string.nav_consents)
    CompanionTab.PRIVACY -> stringResource(R.string.nav_privacy)
}
