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
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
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
import com.example.R
import com.example.domain.PendingLinkConfirmation
import com.example.security.SecureScreenEffect
import com.example.ui.CompanionUiState
import com.example.ui.PairingAuthMode

@Composable
fun PairingScreen(
    state: CompanionUiState,
    onSelectMode: (PairingAuthMode) -> Unit,
    onPairingCodeChanged: (String) -> Unit,
    onEmailChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onDeviceNameChanged: (String) -> Unit,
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
            .background(MaterialTheme.colorScheme.background),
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
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pairing_code_input"),
                            )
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

            // Transparent API endpoint badge
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.pairing_endpoint_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = state.apiBaseUrl,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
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
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ConfirmDetailRow(
                label = stringResource(R.string.confirm_link_session_label),
                value = pending.pairingSessionId,
                monospace = true,
            )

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
                MaterialTheme.typography.labelMedium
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
