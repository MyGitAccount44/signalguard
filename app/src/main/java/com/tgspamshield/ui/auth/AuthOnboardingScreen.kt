package com.tgspamshield.ui.auth

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgspamshield.domain.model.EnforcementMode
import com.tgspamshield.service.BatteryOptimizationHelper

@Composable
fun AuthOnboardingRoute(
    viewModel: AuthViewModel,
    modifier: Modifier = Modifier,
    isNotificationPermissionGrantedOverride: Boolean? = null,
    isBatteryExemptOverride: Boolean? = null,
    onRequestBatteryExemptionOverride: (() -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var systemNotificationGranted by remember(context) {
        mutableStateOf(isNotificationPermissionGranted(context))
    }
    var systemBatteryExempt by remember(context) {
        mutableStateOf(BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        systemNotificationGranted = isNotificationPermissionGranted(context)
        systemBatteryExempt = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        systemNotificationGranted = granted || isNotificationPermissionGranted(context)
    }

    val isNotificationGranted = isNotificationPermissionGrantedOverride ?: systemNotificationGranted
    val isBatteryExempt = isBatteryExemptOverride ?: systemBatteryExempt

    AuthOnboardingContent(
        uiState = uiState,
        isNotificationPermissionGranted = isNotificationGranted,
        isBatteryExempt = isBatteryExempt,
        onGetStarted = viewModel::onGetStarted,
        onCountryCodeChanged = viewModel::onCountryCodeChanged,
        onPhoneNumberChanged = viewModel::onPhoneNumberChanged,
        onSubmitPhoneNumber = viewModel::submitPhoneNumber,
        onOtpCodeChanged = viewModel::onOtpCodeChanged,
        onSubmitOtpCode = viewModel::submitOtpCode,
        onPasswordChanged = viewModel::onPasswordChanged,
        onTogglePasswordVisibility = viewModel::togglePasswordVisibility,
        onSubmitPassword = viewModel::submitPassword,
        onRetryInitialization = viewModel::retryInitialization,
        onRequestNotificationPermission = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                systemNotificationGranted = true
            }
        },
        onRequestBatteryExemption = onRequestBatteryExemptionOverride ?: {
            BatteryOptimizationHelper.requestExemption(context)
            Unit
        },
        onEnableInvitePrivacy = viewModel::enableInvitePrivacyContactsOnly,
        onSelectEnforcementMode = viewModel::selectEnforcementMode,
        onFinishSetup = viewModel::finishSetup,
        modifier = modifier,
    )
}

@Composable
fun AuthOnboardingContent(
    uiState: AuthUiState,
    isNotificationPermissionGranted: Boolean,
    isBatteryExempt: Boolean,
    onGetStarted: () -> Unit,
    onCountryCodeChanged: (String) -> Unit,
    onPhoneNumberChanged: (String) -> Unit,
    onSubmitPhoneNumber: () -> Unit,
    onOtpCodeChanged: (String) -> Unit,
    onSubmitOtpCode: () -> Unit,
    onPasswordChanged: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSubmitPassword: () -> Unit,
    onRetryInitialization: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onEnableInvitePrivacy: () -> Unit,
    onSelectEnforcementMode: (EnforcementMode) -> Unit,
    onFinishSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (val step = uiState.step) {
                    AuthStep.Welcome -> WelcomeStep(onGetStarted = onGetStarted)

                    AuthStep.Connecting -> ConnectingStep()

                    is AuthStep.ErrorState -> ErrorStep(
                        message = uiState.errorMessage ?: step.message,
                        onRetry = onRetryInitialization,
                    )

                    AuthStep.PhoneInput -> PhoneInputStep(
                        countryCode = uiState.countryCode,
                        phoneNumber = uiState.phoneNumber,
                        isSubmitting = uiState.isSubmitting,
                        errorMessage = uiState.errorMessage,
                        onCountryCodeChanged = onCountryCodeChanged,
                        onPhoneNumberChanged = onPhoneNumberChanged,
                        onSubmit = onSubmitPhoneNumber,
                    )

                    is AuthStep.OtpCode -> OtpCodeStep(
                        phoneNumber = step.phoneNumber,
                        otpCode = uiState.otpCode,
                        isSubmitting = uiState.isSubmitting,
                        errorMessage = uiState.errorMessage,
                        onOtpCodeChanged = onOtpCodeChanged,
                        onSubmit = onSubmitOtpCode,
                    )

                    is AuthStep.TwoFactorPassword -> TwoFactorPasswordStep(
                        hint = step.hint,
                        password = uiState.password,
                        isPasswordVisible = uiState.isPasswordVisible,
                        isSubmitting = uiState.isSubmitting,
                        errorMessage = uiState.errorMessage,
                        onPasswordChanged = onPasswordChanged,
                        onToggleVisibility = onTogglePasswordVisibility,
                        onSubmit = onSubmitPassword,
                    )

                    AuthStep.SetupChecklist -> SetupChecklistStep(
                        isNotificationPermissionGranted = isNotificationPermissionGranted,
                        isBatteryExempt = isBatteryExempt,
                        invitePrivacyContactsOnly = uiState.invitePrivacyContactsOnly,
                        isUpdatingInvitePrivacy = uiState.isUpdatingInvitePrivacy,
                        selectedEnforcementMode = uiState.selectedEnforcementMode,
                        errorMessage = uiState.errorMessage,
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        onRequestBatteryExemption = onRequestBatteryExemption,
                        onEnableInvitePrivacy = onEnableInvitePrivacy,
                        onSelectEnforcementMode = onSelectEnforcementMode,
                        onFinishSetup = onFinishSetup,
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep(
    onGetStarted: () -> Unit,
) {
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "TG Spam Shield",
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = "Your quiet companion that keeps unsolicited stranger messages and spam group invites out of Telegram.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "How it works",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "• Links alongside your official Telegram app — keep using Telegram normally.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "• 100% on-device privacy — never reads existing chats and never uploads your messages or contacts.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "• Only watches new incoming messages from people outside your contacts and chat history.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    Spacer(modifier = Modifier.height(8.dp))
    Button(
        onClick = onGetStarted,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("welcome_get_started_button"),
    ) {
        Text("Get Started")
    }
}

@Composable
private fun ConnectingStep() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.testTag("connecting_progress"),
        )
        Text(
            text = "Connecting to Telegram…",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Preparing your encrypted on-device session.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ErrorStep(
    message: String,
    onRetry: () -> Unit,
) {
    Text(
        text = "Connection Error",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier
                .padding(16.dp)
                .testTag("auth_error_text"),
        )
    }
    Button(
        onClick = onRetry,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_retry_button"),
    ) {
        Text("Retry")
    }
}

@Composable
private fun PhoneInputStep(
    countryCode: String,
    phoneNumber: String,
    isSubmitting: Boolean,
    errorMessage: String?,
    onCountryCodeChanged: (String) -> Unit,
    onPhoneNumberChanged: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Text(
        text = "Link Your Telegram Account",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = "Enter your Telegram phone number. Telegram will send a login code to your official Telegram app or via SMS.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = countryCode,
            onValueChange = onCountryCodeChanged,
            label = { Text("Country Code") },
            singleLine = true,
            enabled = !isSubmitting,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier
                .width(124.dp)
                .testTag("phone_country_code_input"),
        )

        OutlinedTextField(
            value = phoneNumber,
            onValueChange = onPhoneNumberChanged,
            label = { Text("Phone Number") },
            singleLine = true,
            enabled = !isSubmitting,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = { if (!isSubmitting) onSubmit() },
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("phone_number_input"),
        )
    }

    AuthInlineError(errorMessage = errorMessage)

    if (isSubmitting) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Sending verification code…",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    Button(
        onClick = onSubmit,
        enabled = !isSubmitting,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("phone_submit_button"),
    ) {
        Text("Send Code")
    }
}

@Composable
private fun OtpCodeStep(
    phoneNumber: String?,
    otpCode: String,
    isSubmitting: Boolean,
    errorMessage: String?,
    onOtpCodeChanged: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Text(
        text = "Enter Verification Code",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = if (!phoneNumber.isNullOrBlank()) {
            "We sent a verification code to $phoneNumber. Check your official Telegram app or SMS."
        } else {
            "Check your official Telegram app or SMS for your verification code."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    OutlinedTextField(
        value = otpCode,
        onValueChange = onOtpCodeChanged,
        label = { Text("Verification Code") },
        singleLine = true,
        enabled = !isSubmitting,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = { if (!isSubmitting) onSubmit() },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("otp_code_input"),
    )

    AuthInlineError(errorMessage = errorMessage)

    if (isSubmitting) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Verifying code…",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    Button(
        onClick = onSubmit,
        enabled = !isSubmitting,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("otp_submit_button"),
    ) {
        Text("Verify Code")
    }
}

@Composable
private fun TwoFactorPasswordStep(
    hint: String,
    password: String,
    isPasswordVisible: Boolean,
    isSubmitting: Boolean,
    errorMessage: String?,
    onPasswordChanged: (String) -> Unit,
    onToggleVisibility: () -> Unit,
    onSubmit: () -> Unit,
) {
    Text(
        text = "Two-Step Verification",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = "Your Telegram account is protected with a 2FA cloud password.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (hint.isNotBlank()) {
        Text(
            text = "Hint: $hint",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("password_hint_text"),
        )
    }

    OutlinedTextField(
        value = password,
        onValueChange = onPasswordChanged,
        label = { Text("2FA Cloud Password") },
        singleLine = true,
        enabled = !isSubmitting,
        visualTransformation = if (isPasswordVisible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            TextButton(
                onClick = onToggleVisibility,
                modifier = Modifier.testTag("password_visibility_toggle"),
            ) {
                Text(if (isPasswordVisible) "Hide" else "Show")
            }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = { if (!isSubmitting) onSubmit() },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("password_input"),
    )

    AuthInlineError(errorMessage = errorMessage)

    if (isSubmitting) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Verifying password…",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    Button(
        onClick = onSubmit,
        enabled = !isSubmitting,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("password_submit_button"),
    ) {
        Text("Verify Password")
    }
}

@Composable
private fun SetupChecklistStep(
    isNotificationPermissionGranted: Boolean,
    isBatteryExempt: Boolean,
    invitePrivacyContactsOnly: Boolean?,
    isUpdatingInvitePrivacy: Boolean,
    selectedEnforcementMode: EnforcementMode,
    errorMessage: String?,
    onRequestNotificationPermission: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onEnableInvitePrivacy: () -> Unit,
    onSelectEnforcementMode: (EnforcementMode) -> Unit,
    onFinishSetup: () -> Unit,
) {
    Text(
        text = "Quick Setup Checklist",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = "Finish these quick steps so spam protection runs reliably in the background.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    AuthInlineError(errorMessage = errorMessage)

    // Step 1: Notifications
    ChecklistCard(
        title = "1. Silent Background Notification",
        description = "Allows Android to keep TG Spam Shield running quietly in the background.",
        isCompleted = isNotificationPermissionGranted,
        completedLabel = "Granted",
        completedTestTag = "checklist_notification_status",
        actionContent = {
            OutlinedButton(
                onClick = onRequestNotificationPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("checklist_notification_button"),
            ) {
                Text("Grant Notification Permission")
            }
        },
    )

    // Step 2: Battery Optimization
    ChecklistCard(
        title = "2. Battery Optimization Exemption",
        description = "Prevents Android from pausing TG Spam Shield when your screen is off so incoming spam is stopped right away.",
        isCompleted = isBatteryExempt,
        completedLabel = "Exempt",
        completedTestTag = "checklist_battery_status",
        actionContent = {
            OutlinedButton(
                onClick = onRequestBatteryExemption,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("checklist_battery_button"),
            ) {
                Text("Disable Battery Optimization")
            }
        },
    )

    // Step 3: Native Group Invite Privacy
    ChecklistCard(
        title = "3. Group Invite Privacy",
        description = "Sets your Telegram privacy rule so only people in your contacts can add you to groups.",
        isCompleted = invitePrivacyContactsOnly == true,
        completedLabel = "Contacts Only Enabled",
        completedTestTag = "checklist_invite_privacy_status",
        actionContent = {
            OutlinedButton(
                onClick = onEnableInvitePrivacy,
                enabled = !isUpdatingInvitePrivacy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("checklist_invite_privacy_button"),
            ) {
                if (isUpdatingInvitePrivacy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Restrict Group Invites to Contacts Only")
            }
        },
    )

    // Step 4: Initial Enforcement Mode Picker
    Card(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "4. Choose Initial Protection Mode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "You can switch modes anytime from the Dashboard.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            EnforcementModeOption(
                title = "Block & Delete (Recommended)",
                description = "Blocks unsolicited stranger DMs and removes the chat locally.",
                selected = selectedEnforcementMode == EnforcementMode.BLOCK_AND_DELETE,
                onClick = { onSelectEnforcementMode(EnforcementMode.BLOCK_AND_DELETE) },
                testTag = "checklist_mode_block_and_delete",
            )
            EnforcementModeOption(
                title = "Archive & Mute",
                description = "Mutes notifications and moves stranger DMs into your Archive folder.",
                selected = selectedEnforcementMode == EnforcementMode.ARCHIVE_AND_MUTE,
                onClick = { onSelectEnforcementMode(EnforcementMode.ARCHIVE_AND_MUTE) },
                testTag = "checklist_mode_archive_and_mute",
            )
            EnforcementModeOption(
                title = "Shadow / Dry-Run",
                description = "Logs what would be caught without blocking or moving any chats.",
                selected = selectedEnforcementMode == EnforcementMode.SHADOW,
                onClick = { onSelectEnforcementMode(EnforcementMode.SHADOW) },
                testTag = "checklist_mode_shadow",
            )
        }
    }

    Spacer(modifier = Modifier.height(4.dp))
    Button(
        onClick = onFinishSetup,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("checklist_finish_button"),
    ) {
        Text("Finish Setup")
    }
}

@Composable
private fun ChecklistCard(
    title: String,
    description: String,
    isCompleted: Boolean,
    completedLabel: String,
    completedTestTag: String,
    actionContent: @Composable () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (isCompleted) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.testTag(completedTestTag),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = completedLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!isCompleted) {
                actionContent()
            }
        }
    }
}

@Composable
private fun EnforcementModeOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton,
            )
            .testTag(testTag),
        border = BorderStroke(width = if (selected) 2.dp else 1.dp, color = borderColor),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AuthInlineError(errorMessage: String?) {
    if (!errorMessage.isNullOrBlank()) {
        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("auth_error_text"),
        )
    }
}

private fun isNotificationPermissionGranted(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}
