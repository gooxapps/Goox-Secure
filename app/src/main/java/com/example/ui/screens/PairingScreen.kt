package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Brush
import com.example.R
import com.example.domain.PendingLinkConfirmation
import com.example.security.SecureScreenEffect
import com.example.ui.CompanionUiState
import com.example.ui.PairingAuthMode
import com.example.ui.components.StepByStepGuideCard
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.PaperCanvas
import com.example.ui.theme.PaperHeroStart

@Composable
fun PairingScreen(
    state: CompanionUiState,
    onServerUrlChanged: (String) -> Unit,
    onTestConnection: () -> Unit,
    onSelectMode: (PairingAuthMode) -> Unit,
    onPairingCodeChanged: (String) -> Unit,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onDeviceNameChanged: (String) -> Unit,
    onRequestScanQr: () -> Unit,
    onContinueCameraPermission: () -> Unit,
    onDeclineCameraPermission: () -> Unit,
    onQrCodeScanned: (String) -> Unit,
    onDismissQrScanner: () -> Unit,
    onSubmitClaim: () -> Unit,
    onConfirmLink: () -> Unit,
    onCancelConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Prevent screenshots while entering credentials, pairing codes, or reviewing session confirmation.
    SecureScreenEffect(enabled = true)

    val scrollState = rememberScrollState()
    var passwordVisible by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        PaperHeroStart.copy(alpha = 0.4f),
                        PaperCanvas,
                    ),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Security,
                        contentDescription = stringResource(R.string.cd_security_lock),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.pairing_screen_protected),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = if (state.pendingLink != null) {
                        stringResource(R.string.confirm_link_title)
                    } else {
                        stringResource(R.string.pairing_title)
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = if (state.pendingLink != null) {
                        stringResource(R.string.confirm_link_subtitle)
                    } else {
                        stringResource(R.string.pairing_subtitle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (state.pendingLink != null) {
                ConfirmLinkCard(
                    pending = state.pendingLink,
                    isBusy = state.isPairingBusy,
                    error = state.pairingError,
                    onConfirm = onConfirmLink,
                    onCancel = onCancelConfirm,
                )
            } else {
                StepByStepGuideCard(
                    disclosureCompleted = state.disclosureAccepted,
                    serverConnected = state.connectionTestResult?.isSuccess == true,
                    devicePaired = false,
                    telemetrySynced = false,
                    initiallyExpanded = false,
                )

                // Editable Server URL & Health Probe Card
                ServerUrlConfigurationCard(
                    serverUrlInput = state.serverUrlInput,
                    isTesting = state.isTestingConnection,
                    testResult = state.connectionTestResult,
                    onServerUrlChanged = onServerUrlChanged,
                    onTestConnection = onTestConnection,
                )

                // Mode switch chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilterChip(
                        selected = state.pairingMode == PairingAuthMode.CODE_OR_QR,
                        onClick = { onSelectMode(PairingAuthMode.CODE_OR_QR) },
                        label = { Text(stringResource(R.string.pairing_mode_code)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.QrCode2,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("pairing_mode_code"),
                    )
                    FilterChip(
                        selected = state.pairingMode == PairingAuthMode.ACCOUNT_SIGN_IN,
                        onClick = { onSelectMode(PairingAuthMode.ACCOUNT_SIGN_IN) },
                        label = { Text(stringResource(R.string.pairing_mode_signin)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("pairing_mode_signin"),
                    )
                }

                // Main pairing form card
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (state.pairingMode == PairingAuthMode.CODE_OR_QR) {
                            OutlinedTextField(
                                value = state.pairingCodeInput,
                                onValueChange = onPairingCodeChanged,
                                label = { Text(stringResource(R.string.pairing_code_label)) },
                                placeholder = { Text(stringResource(R.string.pairing_code_hint)) },
                                supportingText = { Text(stringResource(R.string.pairing_code_helper)) },
                                trailingIcon = {
                                    IconButton(
                                        onClick = onRequestScanQr,
                                        modifier = Modifier.testTag("pairing_code_scan_icon"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.QrCodeScanner,
                                            contentDescription = stringResource(R.string.pairing_scan_qr_button),
                                        )
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pairing_code_input"),
                            )

                            OutlinedButton(
                                onClick = onRequestScanQr,
                                enabled = !state.isPairingBusy,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .height(48.dp)
                                    .testTag("scan_qr_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.QrCodeScanner,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(text = stringResource(R.string.pairing_scan_qr_button))
                            }
                        } else {
                            OutlinedTextField(
                                value = state.signInEmail,
                                onValueChange = onEmailChanged,
                                label = { Text(stringResource(R.string.pairing_email_label)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("signin_email_input"),
                            )
                            OutlinedTextField(
                                value = state.signInPassword,
                                onValueChange = onPasswordChanged,
                                label = { Text(stringResource(R.string.pairing_password_label)) },
                                singleLine = true,
                                visualTransformation = if (passwordVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                        Icon(
                                            imageVector = if (passwordVisible) {
                                                Icons.Outlined.VisibilityOff
                                            } else {
                                                Icons.Outlined.Visibility
                                            },
                                            contentDescription = "Toggle password visibility",
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("signin_password_input"),
                            )
                        }

                        OutlinedTextField(
                            value = state.deviceNameInput,
                            onValueChange = onDeviceNameChanged,
                            label = { Text(stringResource(R.string.pairing_device_name_label)) },
                            leadingIcon = {
                                Icon(imageVector = Icons.Outlined.Devices, contentDescription = null)
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pairing_device_name_input"),
                        )

                        if (state.pairingError != null) {
                            ErrorBanner(
                                message = state.pairingError,
                                modifier = Modifier.testTag("pairing_error_banner"),
                            )
                        }

                        Button(
                            onClick = onSubmitClaim,
                            enabled = !state.isPairingBusy,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .height(52.dp)
                                .testTag("pairing_submit_button"),
                        ) {
                            if (state.isPairingBusy) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = if (state.pairingMode == PairingAuthMode.CODE_OR_QR) {
                                        stringResource(R.string.pairing_claim_button)
                                    } else {
                                        stringResource(R.string.pairing_signin_button)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showCameraRationaleDialog) {
        AlertDialog(
            onDismissRequest = onDeclineCameraPermission,
            title = { Text(stringResource(R.string.pairing_camera_rationale_title)) },
            text = { Text(stringResource(R.string.pairing_camera_rationale_body)) },
            confirmButton = {
                TextButton(
                    onClick = onContinueCameraPermission,
                    modifier = Modifier.testTag("camera_rationale_continue"),
                ) {
                    Text(stringResource(R.string.permission_rationale_continue))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDeclineCameraPermission,
                    modifier = Modifier.testTag("camera_rationale_decline"),
                ) {
                    Text(stringResource(R.string.permission_rationale_decline))
                }
            },
            modifier = Modifier.testTag("camera_rationale_dialog"),
        )
    }

    if (state.showQrScanner) {
        QrScannerDialog(
            onQrCodeScanned = onQrCodeScanned,
            onDismiss = onDismissQrScanner,
        )
    }
}

@Composable
private fun ConfirmLinkCard(
    pending: PendingLinkConfirmation,
    isBusy: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("confirm_link_card"),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ConfirmDetailRow(
                label = stringResource(R.string.confirm_link_account_label),
                value = pending.accountName,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ConfirmDetailRow(
                label = stringResource(R.string.confirm_link_email_label),
                value = pending.accountEmail,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ConfirmDetailRow(
                label = stringResource(R.string.confirm_link_device_label),
                value = pending.deviceName,
            )
            if (!pending.directDeviceId.isNullOrBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ConfirmDetailRow(
                    label = stringResource(R.string.confirm_link_device_id_label),
                    value = pending.directDeviceId,
                    monospace = true,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ConfirmDetailRow(
                label = stringResource(R.string.confirm_link_session_label),
                value = pending.pairingSessionId,
                monospace = true,
            )
            if (pending.consentedCategories.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ConfirmDetailRow(
                    label = stringResource(R.string.confirm_link_categories_label),
                    value = pending.consentedCategories.joinToString(", "),
                    monospace = true,
                )
            }

            if (error != null) {
                ErrorBanner(
                    message = error,
                    modifier = Modifier.testTag("confirm_link_error_banner"),
                )
            }

            Button(
                onClick = onConfirm,
                enabled = !isBusy,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(52.dp)
                    .testTag("confirm_link_button"),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.confirm_link_button),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            OutlinedButton(
                onClick = onCancel,
                enabled = !isBusy,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_link_cancel_button"),
            ) {
                Text(text = stringResource(R.string.confirm_link_cancel))
            }
        }
    }
}

@Composable
private fun ConfirmDetailRow(
    label: String,
    value: String,
    monospace: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono)
            } else {
                MaterialTheme.typography.titleMedium
            },
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

@Composable
private fun ServerUrlConfigurationCard(
    serverUrlInput: String,
    isTesting: Boolean,
    testResult: com.example.data.repository.ConnectionTestResult?,
    onServerUrlChanged: (String) -> Unit,
    onTestConnection: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = serverUrlInput,
                onValueChange = onServerUrlChanged,
                label = { Text(stringResource(R.string.pairing_endpoint_label)) },
                placeholder = { Text(stringResource(R.string.pairing_server_url_placeholder)) },
                supportingText = { Text(stringResource(R.string.pairing_server_url_helper)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.CloudQueue,
                        contentDescription = null,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("server_url_input"),
            )

            OutlinedButton(
                onClick = onTestConnection,
                enabled = !isTesting,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("test_connection_button"),
            ) {
                if (isTesting) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(R.string.pairing_testing_connection))
                } else {
                    Text(stringResource(R.string.pairing_test_connection))
                }
            }

            if (testResult != null) {
                val container = if (testResult.isSuccess) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                }
                val content = if (testResult.isSuccess) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = container,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("connection_test_status"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (testResult.isSuccess) {
                                Icons.Outlined.CheckCircleOutline
                            } else {
                                Icons.Outlined.ErrorOutline
                            },
                            contentDescription = null,
                            tint = content,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = testResult.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = content,
                        )
                    }
                }
            }
        }
    }
}
