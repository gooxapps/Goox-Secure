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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.LocationPrecision
import com.example.ui.CompanionUiState

@Composable
fun ConsentPermissionsScreen(
    state: CompanionUiState,
    onToggleHealth: (Boolean) -> Unit,
    onToggleLocation: (Boolean) -> Unit,
    onSelectPrecision: (LocationPrecision) -> Unit,
    onToggleContinuousLocation: (Boolean) -> Unit,
    onToggleAppInventory: (Boolean) -> Unit,
    onConfirmAppInventory: () -> Unit,
    onDismissAppInventory: () -> Unit,
    onToggleSecurityEvents: (Boolean) -> Unit,
    onAcceptPermissionRationale: () -> Unit,
    onDeclinePermissionRationale: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val consent = state.consentState

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.consents_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.consents_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.locationDeniedNoticeVisible) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("permission_denied_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = stringResource(R.string.permission_denied_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }

        // Device Health
        ConsentToggleCard(
            icon = Icons.Outlined.BatteryChargingFull,
            title = stringResource(R.string.consent_health_title),
            description = stringResource(R.string.consent_health_desc),
            checked = consent.deviceHealthEnabled,
            onCheckedChange = onToggleHealth,
            switchTestTag = "toggle_health",
        )

        // Optional Location + Precision + Continuous FGS
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.consent_location_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.consent_location_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = consent.locationEnabled,
                        onCheckedChange = onToggleLocation,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_location"),
                    )
                }

                val permSummary = when {
                    state.hasFineLocation -> "Permission: Precise & Approximate (${stringResource(R.string.permission_status_granted)})"
                    state.hasCoarseLocation -> "Permission: Approximate (${stringResource(R.string.permission_status_granted)})"
                    else -> "Permission: Location (${stringResource(R.string.permission_status_denied)})"
                }
                Text(
                    text = permSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (consent.locationEnabled) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        FilterChip(
                            selected = consent.locationPrecision == LocationPrecision.APPROXIMATE,
                            onClick = { onSelectPrecision(LocationPrecision.APPROXIMATE) },
                            label = { Text(stringResource(R.string.consent_location_precision_approx)) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("precision_approximate"),
                        )
                        FilterChip(
                            selected = consent.locationPrecision == LocationPrecision.PRECISE,
                            onClick = { onSelectPrecision(LocationPrecision.PRECISE) },
                            label = { Text(stringResource(R.string.consent_location_precision_precise)) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("precision_precise"),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.consent_continuous_location_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.consent_continuous_location_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = consent.continuousLocationEnabled,
                            onCheckedChange = onToggleContinuousLocation,
                            enabled = !consent.collectionPaused,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_continuous_location"),
                        )
                    }
                }
            }
        }

        // Scoped Installed-App Inventory (Explicit opt-in + confirmation, zero QUERY_ALL_PACKAGES)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Apps,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.consent_app_inventory_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.consent_app_inventory_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = consent.appInventoryEnabled,
                        onCheckedChange = onToggleAppInventory,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_app_inventory"),
                    )
                }
                if (consent.appInventoryEnabled) {
                    Text(
                        text = "Scope: Launcher-visible apps only (${state.visibleApps.size} visible). No private app data is inspected.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Security Events
        ConsentToggleCard(
            icon = Icons.Outlined.Security,
            title = stringResource(R.string.consent_security_events_title),
            description = stringResource(R.string.consent_security_events_desc),
            checked = consent.securityEventsEnabled,
            onCheckedChange = onToggleSecurityEvents,
            switchTestTag = "toggle_security_events",
        )

        Spacer(modifier = Modifier.height(12.dp))
    }

    // Explicit confirmation dialog before enabling scoped app inventory
    if (state.showAppInventoryConfirmDialog) {
        AlertDialog(
            onDismissRequest = onDismissAppInventory,
            title = { Text("Enable Scoped App Inventory?") },
            text = {
                Text(
                    "GOOX Secure will list launcher-visible app names, package IDs, and versions using Android's scoped <queries> package visibility (never QUERY_ALL_PACKAGES). You can revoke this toggle at any time.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmAppInventory,
                    modifier = Modifier.testTag("confirm_app_inventory_button"),
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAppInventory) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            modifier = Modifier.testTag("app_inventory_confirm_dialog"),
        )
    }

    // In-app explanation dialog BEFORE triggering Android system runtime permission prompt
    val rationale = state.pendingPermissionRationale
    if (rationale != null) {
        AlertDialog(
            onDismissRequest = onDeclinePermissionRationale,
            title = { Text(rationale.title) },
            text = { Text(rationale.body) },
            confirmButton = {
                TextButton(
                    onClick = onAcceptPermissionRationale,
                    modifier = Modifier.testTag("permission_rationale_continue"),
                ) {
                    Text(stringResource(R.string.permission_rationale_continue))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDeclinePermissionRationale,
                    modifier = Modifier.testTag("permission_rationale_decline"),
                ) {
                    Text(stringResource(R.string.permission_rationale_decline))
                }
            },
            modifier = Modifier.testTag("permission_rationale_dialog"),
        )
    }
}

@Composable
private fun ConsentToggleCard(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(switchTestTag),
            )
        }
    }
}
