package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ManagementMode
import com.example.ui.CompanionUiState
import com.example.ui.CompanionViewModel

import com.example.ui.components.StepByStepGuideCard
import com.example.ui.theme.PaperCanvas
import com.example.ui.theme.PaperHeroEnd
import com.example.ui.theme.PaperHeroStart

/**
 * Stepped one-by-one onboarding flow.
 * - Never shows or promises an "Allow all" button.
 * - Explains every permission, telemetry category, and Android Enterprise enrollment step separately.
 * - Continues cleanly in reduced-functionality mode whenever the user declines a step.
 */
@Composable
fun OnboardingDisclosureScreen(
    state: CompanionUiState,
    onSelectMode: (ManagementMode) -> Unit,
    onStartSteps: () -> Unit,
    onBackStep: () -> Unit,
    onDecisionHealth: (Boolean) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onDeclineLocation: () -> Unit,
    onDecisionAppInventory: (Boolean) -> Unit,
    onStartWorkProfileEnrollment: () -> Unit,
    onContinueEnterpriseReduced: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onDeclineNotifications: () -> Unit,
    onOpenPrivacyPolicy: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val step = state.onboardingStep
    val totalSteps = CompanionViewModel.TOTAL_ONBOARDING_STEPS

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        PaperHeroStart.copy(alpha = 0.45f),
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Step Progress Indicator
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_step_counter, step + 1, totalSteps),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("onboarding_step_label"),
                    )
                    if (step > 0) {
                        TextButton(
                            onClick = onBackStep,
                            modifier = Modifier.testTag("onboarding_back_button"),
                        ) {
                            Text(stringResource(R.string.onboarding_back))
                        }
                    }
                }
                LinearProgressIndicator(
                    progress = { (step + 1).toFloat() / totalSteps.toFloat() },
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            when (step) {
                0 -> StepOneDisclosureAndMode(
                    selectedMode = state.managementMode,
                    privacyPolicyUrl = state.privacyPolicyUrl,
                    onSelectMode = onSelectMode,
                    onContinue = onStartSteps,
                    onOpenPrivacyPolicy = onOpenPrivacyPolicy,
                )

                1 -> StepDecisionCard(
                    icon = Icons.Outlined.BatteryChargingFull,
                    badge = "STEP 2 • NO SYSTEM PERMISSION NEEDED",
                    title = stringResource(R.string.consent_health_title),
                    explanation = stringResource(R.string.consent_health_desc),
                    requirement = "Uses standard Android battery, OS version, and connectivity APIs only. Never reads personal files or messages.",
                    reducedModeNote = "If you decline, battery and OS health will not be sent. Account linking and privacy controls still work.",
                    primaryLabel = "Enable Device Health",
                    primaryTestTag = "onboarding_health_enable",
                    declineTestTag = "onboarding_health_decline",
                    onAccept = { onDecisionHealth(true) },
                    onDecline = { onDecisionHealth(false) },
                )

                2 -> StepDecisionCard(
                    icon = Icons.Outlined.LocationOn,
                    badge = "STEP 3 • OPTIONAL ANDROID PERMISSION",
                    title = stringResource(R.string.consent_location_title),
                    explanation = "GOOX Secure requests approximate location only when you opt in. Precise or continuous foreground location is never forced during setup.",
                    requirement = "Documented Android permission: ACCESS_COARSE_LOCATION (optional).",
                    reducedModeNote = "If you decline, location sharing remains off and the app continues cleanly in reduced-functionality mode.",
                    primaryLabel = "Allow Approximate Location",
                    primaryTestTag = "onboarding_location_allow",
                    declineTestTag = "onboarding_location_decline",
                    onAccept = onRequestLocationPermission,
                    onDecline = onDeclineLocation,
                )

                3 -> if (state.managementMode == ManagementMode.PERSONAL_COMPANION) {
                    StepDecisionCard(
                        icon = Icons.Outlined.Apps,
                        badge = "STEP 4 • PERSONAL MODE OPTIONAL INVENTORY",
                        title = stringResource(R.string.consent_app_inventory_title),
                        explanation = "Reports only launcher-visible app names, package IDs, and versions where legally and technically permitted by Android package visibility rules.",
                        requirement = "Scoped launcher query (<queries> MAIN/LAUNCHER). Never requests QUERY_ALL_PACKAGES or reads app data.",
                        reducedModeNote = "If you decline, installed apps are never queried or uploaded.",
                        primaryLabel = "Enable Scoped App Inventory",
                        primaryTestTag = "onboarding_apps_enable",
                        declineTestTag = "onboarding_apps_decline",
                        onAccept = { onDecisionAppInventory(true) },
                        onDecline = { onDecisionAppInventory(false) },
                    )
                } else {
                    StepEnterpriseEnrollmentCard(
                        roleName = state.enterpriseCapabilities.role.displayName,
                        isEnrolled = state.enterpriseCapabilities.role != com.example.domain.EnterpriseRole.UNENROLLED,
                        onStartWorkProfile = onStartWorkProfileEnrollment,
                        onContinueReduced = onContinueEnterpriseReduced,
                    )
                }

                else -> StepDecisionCard(
                    icon = Icons.Outlined.NotificationsActive,
                    badge = "STEP 5 • VISIBLE ALERTS & TRANSPARENCY",
                    title = "Allow Visible Alert Notifications",
                    explanation = "Shows visible notifications whenever your dashboard triggers a high-impact allowlisted command (such as Ring Device or Request Location) or when continuous location is active.",
                    requirement = "Documented Android 13+ permission: POST_NOTIFICATIONS (optional).",
                    reducedModeNote = "If you decline, all events still appear in your in-app audit log and you can finish setup in reduced-functionality mode.",
                    primaryLabel = "Allow Notifications & Finish Setup",
                    primaryTestTag = "onboarding_notifications_allow",
                    declineTestTag = "onboarding_notifications_decline",
                    onAccept = onRequestNotificationPermission,
                    onDecline = onDeclineNotifications,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StepOneDisclosureAndMode(
    selectedMode: ManagementMode,
    privacyPolicyUrl: String,
    onSelectMode: (ManagementMode) -> Unit,
    onContinue: () -> Unit,
    onOpenPrivacyPolicy: (String) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("disclosure_header_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(PaperHeroStart, PaperHeroEnd),
                    ),
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = stringResource(R.string.cd_app_shield),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column {
                    Text(
                        text = stringResource(R.string.disclosure_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.disclosure_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Text(
                text = stringResource(R.string.disclosure_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    StepByStepGuideCard(
        disclosureCompleted = false,
        serverConnected = false,
        devicePaired = false,
        telemetrySynced = false,
        initiallyExpanded = false,
    )

    // Clear Mode Separation Selection
    ModeChoiceCard(
        icon = Icons.Outlined.Person,
        title = stringResource(R.string.disclosure_mode_personal_title),
        body = stringResource(R.string.disclosure_mode_personal_body),
        selected = selectedMode == ManagementMode.PERSONAL_COMPANION,
        onClick = { onSelectMode(ManagementMode.PERSONAL_COMPANION) },
        testTag = "mode_option_personal",
    )

    ModeChoiceCard(
        icon = Icons.Outlined.Business,
        title = stringResource(R.string.disclosure_mode_enterprise_title),
        body = stringResource(R.string.disclosure_mode_enterprise_body),
        selected = selectedMode == ManagementMode.ENTERPRISE_MANAGED,
        onClick = { onSelectMode(ManagementMode.ENTERPRISE_MANAGED) },
        testTag = "mode_option_enterprise",
    )

    // Strictly Prohibited Disclosure
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.Block,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.disclosure_never_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.disclosure_never_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    Button(
        onClick = onContinue,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .height(52.dp)
            .testTag("disclosure_continue_button"),
    ) {
        Text(
            text = stringResource(R.string.disclosure_accept_button),
            style = MaterialTheme.typography.labelLarge,
        )
    }

    OutlinedButton(
        onClick = { onOpenPrivacyPolicy(privacyPolicyUrl) },
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("disclosure_privacy_policy_button"),
    ) {
        Icon(
            imageVector = Icons.Outlined.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(text = stringResource(R.string.disclosure_policy_link))
    }
}

@Composable
private fun ModeChoiceCard(
    icon: ImageVector,
    title: String,
    body: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RadioButton(
                selected = selected,
                onClick = onClick,
            )
        }
    }
}

@Composable
private fun StepDecisionCard(
    icon: ImageVector,
    badge: String,
    title: String,
    explanation: String,
    requirement: String,
    reducedModeNote: String,
    primaryLabel: String,
    primaryTestTag: String,
    declineTestTag: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = explanation,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Android Requirement",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = requirement,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Text(
                text = reducedModeNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
                onClick = onAccept,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(50.dp)
                    .testTag(primaryTestTag),
            ) {
                Text(primaryLabel)
            }

            OutlinedButton(
                onClick = onDecline,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag(declineTestTag),
            ) {
                Text(stringResource(R.string.onboarding_decline_reduced))
            }
        }
    }
}

@Composable
private fun StepEnterpriseEnrollmentCard(
    roleName: String,
    isEnrolled: Boolean,
    onStartWorkProfile: () -> Unit,
    onContinueReduced: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Business,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
                Text(
                    text = "STEP 4 • ANDROID ENTERPRISE PROVISIONING",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = "Documented Enterprise Enrollment",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Current Android Enterprise role: $roleName",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("onboarding_enterprise_role_text"),
            )
            Text(
                text = "Enterprise policies (screen-lock complexity, managed Wi-Fi, app restrictions, camera/USB policies, remote lock, and managed wipe) work strictly through documented Android Enterprise Device Owner (QR/Zero-Touch during factory setup) or Work Profile provisioning.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "If you skip enrollment now, GOOX Secure continues in reduced-functionality mode and clearly displays \"Not supported on this device\" for unavailable enterprise actions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!isEnrolled) {
                Button(
                    onClick = onStartWorkProfile,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .height(50.dp)
                        .testTag("onboarding_enterprise_enroll_button"),
                ) {
                    Text(stringResource(R.string.enterprise_enroll_work_profile))
                }
            }

            OutlinedButton(
                onClick = onContinueReduced,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(48.dp)
                    .testTag("onboarding_enterprise_decline"),
            ) {
                Text(
                    text = if (isEnrolled) {
                        "Continue with Active Enrollment"
                    } else {
                        stringResource(R.string.onboarding_decline_reduced)
                    },
                )
            }
        }
    }
}
