package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DialerSip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhoneCallback
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.brilliant.BrilliantAccountState
import com.example.brilliant.EngineRegistrationState
import com.example.brilliant.EngineUiState
import com.example.ui.BrilliantSheetUiState
import com.example.ui.theme.BrilliantTeal
import com.example.ui.theme.BrilliantTealLight
import com.example.ui.theme.CallGreen
import com.example.ui.theme.CallRed
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrilliantConnectBottomSheet(
    account: BrilliantAccountState,
    engineState: EngineUiState,
    uiState: BrilliantSheetUiState,
    onPhoneChange: (String) -> Unit,
    onOtpChange: (String) -> Unit,
    onSendSmsOtp: () -> Unit,
    onSendAudioOtp: () -> Unit,
    onLoginWithOtp: () -> Unit,
    onRefreshBalance: () -> Unit,
    onReconnectEngine: () -> Unit,
    onSyncHistory: () -> Unit,
    onRateQueryChange: (String) -> Unit,
    onCheckRate: () -> Unit,
    onBackupInputChange: (String) -> Unit,
    onGetBackupString: () -> String?,
    onBackupCopied: () -> Unit,
    onRestoreBackup: () -> Unit,
    onLogout: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var showRestoreBox by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = BrilliantTealLight,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PhoneInTalk,
                            contentDescription = null,
                            tint = BrilliantTeal
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Brilliant Connect",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (account.isLoggedIn) {
                            "VoIP Calling & Account"
                        } else {
                            "Sign in with OTP for Brilliant Out"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_brilliant_sheet_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            if (uiState.isBusy) {
                LinearProgressIndicator(
                    color = BrilliantTeal,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (uiState.statusMessage.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (uiState.isError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        BrilliantTealLight
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.isError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            Color(0xFF004D40)
                        },
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (!account.isLoggedIn) {
                // Login Form
                OutlinedTextField(
                    value = uiState.phoneInput,
                    onValueChange = onPhoneChange,
                    label = { Text("Brilliant Number") },
                    placeholder = { Text("01XXXXXXXXX") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("brilliant_phone_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onSendSmsOtp,
                        enabled = !uiState.isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("send_sms_otp_button")
                    ) {
                        Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("SMS OTP")
                    }
                    OutlinedButton(
                        onClick = onSendAudioOtp,
                        enabled = !uiState.isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("send_audio_otp_button")
                    ) {
                        Icon(Icons.Default.PhoneCallback, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Audio OTP")
                    }
                }

                OutlinedTextField(
                    value = uiState.otpInput,
                    onValueChange = onOtpChange,
                    label = { Text("OTP Verification Code") },
                    placeholder = { Text("Enter OTP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("brilliant_otp_input")
                )

                Button(
                    onClick = onLoginWithOtp,
                    enabled = !uiState.isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrilliantTeal,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("brilliant_login_button")
                ) {
                    Text("Verify & Sign In")
                }

                HorizontalDivider()

                TextButton(
                    onClick = { showRestoreBox = !showRestoreBox },
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .testTag("toggle_restore_backup_button")
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (showRestoreBox) "Hide Backup Restore"
                        else "Restore Saved Login (No OTP Needed)"
                    )
                }

                AnimatedVisibility(visible = showRestoreBox) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = uiState.backupInput,
                            onValueChange = onBackupInputChange,
                            label = { Text("Paste Session Backup (BP1:...)") },
                            placeholder = { Text("BP1:...") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("backup_restore_input")
                        )
                        OutlinedButton(
                            onClick = onRestoreBackup,
                            enabled = !uiState.isBusy && uiState.backupInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("restore_backup_button")
                        ) {
                            Text("Restore Session Without OTP")
                        }
                    }
                }
            } else {
                // Logged-in Profile & Balance Card
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (account.displayName.isNotBlank()) {
                                    Text(
                                        text = account.displayName,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                Text(
                                    text = account.formattedNumber,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = BrilliantTeal,
                                    modifier = Modifier.testTag("brilliant_account_number")
                                )
                                if (account.did.isNotBlank()) {
                                    Text(
                                        text = "DID: ${account.did}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(
                                onClick = onRefreshBalance,
                                modifier = Modifier.testTag("refresh_balance_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh balance")
                            }
                        }

                        HorizontalDivider()

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = BrilliantTeal,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Current Balance",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Text(
                                text = account.formattedBalance,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = BrilliantTeal,
                                modifier = Modifier.testTag("brilliant_balance_text")
                            )
                        }
                    }
                }

                // VoIP Engine Status Card
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (engineState.registrationState == EngineRegistrationState.REGISTERED) {
                                    Icons.Default.CheckCircle
                                } else {
                                    Icons.Default.DialerSip
                                },
                                contentDescription = null,
                                tint = if (engineState.registrationState == EngineRegistrationState.REGISTERED) {
                                    CallGreen
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "VoIP Engine Status",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Text(
                            text = engineState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (engineState.logs.isNotEmpty()) {
                            Text(
                                text = engineState.logs.take(5).joinToString("\n"),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onReconnectEngine,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reconnect_engine_button")
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reconnect")
                            }
                            OutlinedButton(
                                onClick = onSyncHistory,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sync_brilliant_history_button")
                            ) {
                                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sync Calls")
                            }
                        }
                    }
                }

                // Call Rate Checker
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = uiState.rateQueryInput,
                        onValueChange = onRateQueryChange,
                        label = { Text("Check call rate") },
                        placeholder = { Text("01XXXXXXXXX") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("rate_check_input")
                    )
                    Button(
                        onClick = onCheckRate,
                        enabled = !uiState.isBusy && uiState.rateQueryInput.isNotBlank(),
                        modifier = Modifier.testTag("rate_check_button")
                    ) {
                        Text("Check")
                    }
                }

                if (uiState.rateCheckResult.isNotBlank()) {
                    Text(
                        text = uiState.rateCheckResult,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        color = BrilliantTeal
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            val backup = onGetBackupString()
                            if (!backup.isNullOrBlank()) {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Brilliant Session Backup", backup))
                                onBackupCopied()
                            }
                        },
                        modifier = Modifier.testTag("copy_session_backup_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy Login Backup")
                    }

                    TextButton(
                        onClick = onLogout,
                        colors = ButtonDefaults.textButtonColors(contentColor = CallRed),
                        modifier = Modifier.testTag("brilliant_logout_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign out")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallSettingsBottomSheet(
    isDefaultDialer: Boolean,
    hasContacts: Boolean,
    hasCallLog: Boolean,
    hasPhone: Boolean,
    hasAudio: Boolean,
    hasNotifications: Boolean,
    canFullScreenIncoming: Boolean,
    isBatteryUnrestricted: Boolean,
    onRequestDefaultDialer: () -> Unit,
    onRequestFullScreenIncoming: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenBrilliantConnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Call Settings", style = MaterialTheme.typography.titleLarge)

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Default Phone App", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (isDefaultDialer) {
                                "Active as your default dialer & call screen"
                            } else {
                                "Set as default to handle SIM incoming/outgoing call UI"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!isDefaultDialer) {
                        Button(
                            onClick = onRequestDefaultDialer,
                            modifier = Modifier.testTag("set_default_dialer_button")
                        ) {
                            Text("Set Default")
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Full-Screen Incoming Calls", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (canFullScreenIncoming) {
                                "Allowed — incoming VoIP calls can pop up over lock screen"
                            } else {
                                "Enable so incoming Brilliant calls open in front instead of staying hidden"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!canFullScreenIncoming) {
                        Button(
                            onClick = onRequestFullScreenIncoming,
                            modifier = Modifier.testTag("enable_fullscreen_calls_button")
                        ) {
                            Text("Allow")
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Background Battery Saver", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (isBatteryUnrestricted) {
                                "Unrestricted — Brilliant stays online for incoming calls"
                            } else {
                                "Set Brilliant Phone to 'No restrictions' so incoming calls don't fail when screen is off"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!isBatteryUnrestricted) {
                        Button(
                            onClick = onRequestBatteryUnrestricted,
                            modifier = Modifier.testTag("battery_unrestricted_button")
                        ) {
                            Text("Fix")
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Permissions", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Contacts: ${if (hasContacts) "Granted" else "Needed"} • " +
                            "Call Log: ${if (hasCallLog) "Granted" else "Needed"} • " +
                            "Phone: ${if (hasPhone) "Granted" else "Needed"} • " +
                            "Mic: ${if (hasAudio) "Granted" else "Needed"} • " +
                            "Notifications: ${if (hasNotifications) "Granted" else "Needed"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!hasContacts || !hasCallLog || !hasPhone || !hasAudio || !hasNotifications) {
                        OutlinedButton(
                            onClick = onRequestPermissions,
                            modifier = Modifier.testTag("settings_grant_permissions_button")
                        ) {
                            Text("Grant missing permissions")
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onOpenBrilliantConnect()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_open_brilliant_button")
            ) {
                Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Brilliant Connect Account & Engine")
            }
        }
    }
}
