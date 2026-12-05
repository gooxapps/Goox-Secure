package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NoPhotography
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.UsbOff
import androidx.compose.material.icons.outlined.WifiLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.EnterpriseRole
import com.example.domain.ManagementMode
import com.example.security.SecureScreenEffect
import com.example.ui.CompanionUiState
import com.example.ui.EnterpriseConfirmationAction

@Composable
fun EnterpriseManagementScreen(
    state: CompanionUiState,
    onSwitchMode: (ManagementMode) -> Unit,
    onLaunchWorkProfileEnrollment: () -> Unit,
    onSyncPolicies: () -> Unit,
    onRequestAction: (EnterpriseConfirmationAction) -> Unit,
    onConfirmAction: () -> Unit,
    onDismissAction: () -> Unit,
    onOpenWifiDialog: () -> Unit,
    onDismissWifiDialog: () -> Unit,
    onSubmitWifi: (ssid: String, passphrase: String, isWpa3: Boolean) -> Unit,
    onOpenAppRestrictionDialog: () -> Unit,
    onDismissAppRestrictionDialog: () -> Unit,
    onSubmitAppRestriction: (packageName: String, restricted: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    SecureScreenEffect(enabled = true)

    val caps = state.enterpriseCapabilities
    val policy = state.enterprisePolicyState
    val isEnterpriseMode = state.managementMode == ManagementMode.ENTERPRISE_MANAGED

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.enterprise_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.enterprise_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Visible Management Status Banner
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (caps.role == EnterpriseRole.UNENROLLED) {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                },
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("enterprise_status_card"),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Business,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = state.managementMode.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (caps.role == EnterpriseRole.UNENROLLED) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.testTag("enterprise_role_badge"),
                    ) {
                        Text(
                            text = caps.role.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (caps.role == EnterpriseRole.UNENROLLED) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                if (policy.organizationName.isNotBlank()) {
                    Text(
                        text = "Organization: ${policy.organizationName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (!isEnterpriseMode) {
                    Text(
                        text = "This device is currently in Personal Companion Mode. Enterprise policy controls and managed wipe are strictly disabled until you explicitly switch to Enterprise Managed-Device Mode and enroll through Android Enterprise.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { onSwitchMode(ManagementMode.ENTERPRISE_MANAGED) },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("switch_to_enterprise_mode_button"),
                    ) {
                        Text(stringResource(R.string.enterprise_switch_mode_enterprise))
                    }
                } else {
                    Text(
                        text = if (caps.role == EnterpriseRole.UNENROLLED) {
                            "Device is not enrolled via Android Enterprise yet. Unsupported controls below honestly show \"Not supported on this device\" and never simulate success."
                        } else {
                            "Enrolled via documented Android Enterprise provisioning. All policy changes require confirmation and are logged."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (caps.role == EnterpriseRole.UNENROLLED) {
                            Button(
                                onClick = onLaunchWorkProfileEnrollment,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("enterprise_enroll_button"),
                            ) {
                                Text(stringResource(R.string.enterprise_enroll_work_profile))
                            }
                        } else {
                            Button(
                                onClick = onSyncPolicies,
                                enabled = !state.isSyncBusy,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("enterprise_sync_policies_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(stringResource(R.string.enterprise_sync_policies))
                            }
                        }
                        OutlinedButton(
                            onClick = { onSwitchMode(ManagementMode.PERSONAL_COMPANION) },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("switch_to_personal_mode_button"),
                        ) {
                            Text("Personal")
                        }
                    }
                }
            }
        }

        // Enterprise Capability Cards — every single card explains purpose, Android requirement,
        // visible status indicator ("Not supported on this device" when unsupported), and confirmation!
        EnterpriseCapabilityCard(
            icon = Icons.Outlined.WifiLock,
            title = "Managed Wi-Fi Configuration",
            explanation = "Adds organization Wi-Fi network suggestions without storing plaintext passphrases in preferences.",
            requirement = "Android 10+ WifiNetworkSuggestion + Device Owner or Profile Owner",
            supported = isEnterpriseMode && caps.supportsManagedWifi,
            statusLabel = policy.managedWifiSsid?.let { "Configured: $it" } ?: "No managed SSID",
            actionLabel = "Configure Wi-Fi",
            testTag = "enterprise_wifi_card",
            buttonTestTag = "enterprise_wifi_button",
            onAction = onOpenWifiDialog,
        )

        EnterpriseCapabilityCard(
            icon = Icons.Outlined.Apps,
            title = "Selected App Restrictions",
            explanation = "Suspends or restores specific work-scope packages using DevicePolicyManager.setPackagesSuspended().",
            requirement = "Android Enterprise Device Owner or Profile Owner",
            supported = isEnterpriseMode && caps.supportsAppRestrictions,
            statusLabel = if (policy.restrictedPackages.isEmpty()) {
                "0 restricted apps"
            } else {
                "${policy.restrictedPackages.size} restricted: ${policy.restrictedPackages.joinToString(", ")}"
            },
            actionLabel = "Manage App Restriction",
            testTag = "enterprise_apps_card",
            buttonTestTag = "enterprise_apps_button",
            onAction = onOpenAppRestrictionDialog,
        )

        EnterpriseCapabilityCard(
            icon = Icons.Outlined.PhonelinkLock,
            title = "Screen-Lock Policy",
            explanation = "Enforces minimum PIN/password complexity using DevicePolicyManager.setRequiredPasswordComplexity().",
            requirement = "Android 12+ Device Owner or Profile Owner",
            supported = isEnterpriseMode && caps.supportsScreenLockPolicy,
            statusLabel = "Current: ${policy.screenLockLevel.displayLabel}",
            actionLabel = "Require Medium Lock",
            secondaryActionLabel = "Require High Lock",
            testTag = "enterprise_screen_lock_card",
            buttonTestTag = "enterprise_screen_lock_button",
            onAction = { onRequestAction(EnterpriseConfirmationAction.SCREEN_LOCK_MEDIUM) },
            onSecondaryAction = { onRequestAction(EnterpriseConfirmationAction.SCREEN_LOCK_HIGH) },
        )

        EnterpriseCapabilityCard(
            icon = Icons.Outlined.NoPhotography,
            title = "Camera Restriction",
            explanation = "Disables or restores camera hardware in the managed scope using DevicePolicyManager.setCameraDisabled().",
            requirement = "Android Enterprise Device Owner or Profile Owner",
            supported = isEnterpriseMode && caps.supportsCameraRestriction,
            statusLabel = if (caps.cameraRestricted || policy.cameraRestricted) "Camera Restricted" else "Camera Allowed",
            actionLabel = if (caps.cameraRestricted || policy.cameraRestricted) "Re-enable Camera" else "Restrict Camera",
            testTag = "enterprise_camera_card",
            buttonTestTag = "enterprise_camera_button",
            onAction = {
                val action = if (caps.cameraRestricted || policy.cameraRestricted) {
                    EnterpriseConfirmationAction.CAMERA_ENABLE
                } else {
                    EnterpriseConfirmationAction.CAMERA_DISABLE
                }
                onRequestAction(action)
            },
        )

        EnterpriseCapabilityCard(
            icon = Icons.Outlined.UsbOff,
            title = "USB File-Transfer Restriction",
            explanation = "Blocks or allows USB file transfer via DISALLOW_USB_FILE_TRANSFER user restriction.",
            requirement = "Company-Owned Device Owner enrollment only (unsupported in Work Profile)",
            supported = isEnterpriseMode && caps.supportsUsbRestriction,
            statusLabel = if (caps.usbTransferRestricted || policy.usbTransferRestricted) "USB Restricted" else "USB Allowed",
            actionLabel = if (caps.usbTransferRestricted || policy.usbTransferRestricted) "Allow USB" else "Restrict USB",
            testTag = "enterprise_usb_card",
            buttonTestTag = "enterprise_usb_button",
            onAction = {
                val action = if (caps.usbTransferRestricted || policy.usbTransferRestricted) {
                    EnterpriseConfirmationAction.USB_ENABLE
                } else {
                    EnterpriseConfirmationAction.USB_DISABLE
                }
                onRequestAction(action)
            },
        )

        EnterpriseCapabilityCard(
            icon = Icons.Outlined.Lock,
            title = "Remote Lock",
            explanation = "Locks the device immediately using DevicePolicyManager.lockNow() with visible audit logging.",
            requirement = "Android Enterprise Device Owner or Profile Owner",
            supported = isEnterpriseMode && caps.supportsRemoteLock,
            statusLabel = if (caps.supportsRemoteLock) "Available" else stringResource(R.string.enterprise_not_supported_badge),
            actionLabel = "Lock Screen Now",
            testTag = "enterprise_lock_card",
            buttonTestTag = "enterprise_lock_button",
            onAction = { onRequestAction(EnterpriseConfirmationAction.REMOTE_LOCK) },
        )

        EnterpriseCapabilityCard(
            icon = Icons.Outlined.DeleteSweep,
            title = "Managed-Device Wipe",
            explanation = "Wipes the managed work profile (Profile Owner) or company device (Device Owner) via DevicePolicyManager.wipeData(). Strictly blocked in Personal Mode.",
            requirement = "Enterprise Mode + Device Owner or Profile Owner",
            supported = isEnterpriseMode && caps.supportsManagedWipe,
            statusLabel = if (isEnterpriseMode && caps.supportsManagedWipe) "Available (Confirmation Required)" else stringResource(R.string.enterprise_not_supported_badge),
            actionLabel = "Wipe Managed Scope",
            isDestructive = true,
            testTag = "enterprise_wipe_card",
            buttonTestTag = "enterprise_wipe_button",
            onAction = { onRequestAction(EnterpriseConfirmationAction.MANAGED_WIPE) },
        )

        Spacer(modifier = Modifier.height(12.dp))
    }

    // Explicit User / Admin Confirmation Dialog for every sensitive enterprise action
    val confirmation = state.pendingEnterpriseConfirmation
    if (confirmation != null) {
        AlertDialog(
            onDismissRequest = onDismissAction,
            title = { Text(confirmation.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(confirmation.body)
                    Text(
                        text = confirmation.requirement,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmAction,
                    modifier = Modifier.testTag("enterprise_confirm_dialog_ok"),
                ) {
                    Text(
                        text = stringResource(R.string.action_confirm),
                        color = if (confirmation.isDestructive) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAction) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            modifier = Modifier.testTag("enterprise_confirm_dialog"),
        )
    }

    if (state.showWifiConfigDialog) {
        ManagedWifiConfigDialog(
            onDismiss = onDismissWifiDialog,
            onSubmit = onSubmitWifi,
        )
    }

    if (state.showAppRestrictionDialog) {
        AppRestrictionConfigDialog(
            onDismiss = onDismissAppRestrictionDialog,
            onSubmit = onSubmitAppRestriction,
        )
    }
}

@Composable
private fun EnterpriseCapabilityCard(
    icon: ImageVector,
    title: String,
    explanation: String,
    requirement: String,
    supported: Boolean,
    statusLabel: String,
    actionLabel: String,
    testTag: String,
    buttonTestTag: String,
    secondaryActionLabel: String? = null,
    isDestructive: Boolean = false,
    onAction: () -> Unit,
    onSecondaryAction: (() -> Unit)? = null,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (supported) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
                    },
                ) {
                    Text(
                        text = if (supported) "Supported" else stringResource(R.string.enterprise_not_supported_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (supported) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                text = explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Requirement: $requirement",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Status: $statusLabel",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onAction,
                    colors = if (isDestructive) {
                        ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.outlinedButtonColors()
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag(buttonTestTag),
                ) {
                    Text(actionLabel)
                }
                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    OutlinedButton(
                        onClick = onSecondaryAction,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
                    ) {
                        Text(secondaryActionLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun ManagedWifiConfigDialog(
    onDismiss: () -> Unit,
    onSubmit: (ssid: String, passphrase: String, isWpa3: Boolean) -> Unit,
) {
    var ssid by remember { mutableStateOf("") }
    var passphrase by remember { mutableStateOf("") }
    var isWpa3 by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Managed Wi-Fi") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Adds a documented Android WifiNetworkSuggestion. Passphrases are never stored in preferences or logs.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text("Network SSID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Passphrase (optional for open Wi-Fi)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isWpa3,
                        onClick = { isWpa3 = true },
                        label = { Text("WPA3") },
                    )
                    FilterChip(
                        selected = !isWpa3,
                        onClick = { isWpa3 = false },
                        label = { Text("WPA2") },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(ssid, passphrase, isWpa3) }) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun AppRestrictionConfigDialog(
    onDismiss: () -> Unit,
    onSubmit: (packageName: String, restricted: Boolean) -> Unit,
) {
    var packageName by remember { mutableStateOf("") }
    var restrict by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage App Restriction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter an explicit package name to suspend or restore in the managed scope. Requires Device Owner or Profile Owner enrollment.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = { Text("Package Name (e.g. com.vendor.app)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (restrict) "Action: Suspend App" else "Action: Restore App")
                    Switch(checked = restrict, onCheckedChange = { restrict = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(packageName, restrict) }) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
