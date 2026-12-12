package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.DeviceTelephonyRepository
import com.example.ui.DialerTab
import com.example.ui.DialerViewModel
import com.example.ui.components.BrilliantConnectBottomSheet
import com.example.ui.components.CallSettingsBottomSheet
import com.example.ui.components.ContactsTab
import com.example.ui.components.DialpadBottomSheet
import com.example.ui.components.FavoritesTab
import com.example.ui.components.GooglePhoneBottomBar
import com.example.ui.components.GooglePhoneSearchBar
import com.example.ui.components.InCallScreen
import com.example.ui.components.RecentsTab
import com.example.ui.components.SimAndBrilliantChooserDialog
import com.example.ui.theme.BrilliantPhoneTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DialerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            BrilliantPhoneTheme {
                BrilliantPhoneApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra("open_incall", false)) {
            updateLockscreenCallFlags(true)
        }
        val action = intent.action
        val data: Uri? = intent.data
        if ((action == Intent.ACTION_DIAL || action == Intent.ACTION_VIEW) && data?.scheme == "tel") {
            val number = data.schemeSpecificPart.orEmpty()
            if (number.isNotBlank()) {
                viewModel.openDialpad(prefill = number)
            }
        } else if (action == Intent.ACTION_CALL_BUTTON) {
            viewModel.openDialpad()
        }
    }

    fun updateLockscreenCallFlags(hasCall: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(hasCall)
            setTurnScreenOn(hasCall)
        }
        if (hasCall) {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        } else {
            @Suppress("DEPRECATION")
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }
}

@Composable
fun BrilliantPhoneApp(viewModel: DialerViewModel) {
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val recentFilter by viewModel.recentFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val dialpadOpen by viewModel.dialpadOpen.collectAsStateWithLifecycle()
    val dialedNumber by viewModel.dialedNumber.collectAsStateWithLifecycle()
    val simAccounts by viewModel.simAccounts.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val filteredContacts by viewModel.filteredContacts.collectAsStateWithLifecycle()
    val dialpadMatches by viewModel.dialpadMatches.collectAsStateWithLifecycle()
    val localFavorites by viewModel.localFavorites.collectAsStateWithLifecycle()
    val unifiedCallLogs by viewModel.unifiedCallLogs.collectAsStateWithLifecycle()
    val pendingCallTarget by viewModel.pendingCallTarget.collectAsStateWithLifecycle()
    val showBrilliantSheet by viewModel.showBrilliantSheet.collectAsStateWithLifecycle()
    val showSettingsSheet by viewModel.showSettingsSheet.collectAsStateWithLifecycle()
    val brilliantAccount by viewModel.brilliantAccount.collectAsStateWithLifecycle()
    val brilliantUi by viewModel.brilliantUi.collectAsStateWithLifecycle()
    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val activeVoipCall by viewModel.activeVoipCall.collectAsStateWithLifecycle()
    val activeSystemCall by viewModel.activeSystemCall.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    @Suppress("UNUSED_VARIABLE")
    val permissionsVersion by viewModel.permissionsVersion.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshDeviceData()
    }

    val defaultDialerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshDeviceData()
    }

    val requestAllCallingPermissions: () -> Unit = {
        val perms = buildList {
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(perms)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onAppForegroundChanged(true)
                Lifecycle.Event.ON_STOP -> viewModel.onAppForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val hasActiveCall = activeVoipCall != null || activeSystemCall != null
    LaunchedEffect(hasActiveCall) {
        (context as? MainActivity)?.updateLockscreenCallFlags(hasActiveCall)
    }

    LaunchedEffect(Unit) {
        if (!viewModel.hasContactPermission() ||
            !viewModel.hasCallLogPermission() ||
            !viewModel.hasPhonePermissions() ||
            !viewModel.hasAudioPermission() ||
            !viewModel.hasNotificationPermission()
        ) {
            requestAllCallingPermissions()
        }
    }

    // Active Call Screen takes over full screen (Incoming or Active VoIP / SIM call)
    if (activeVoipCall != null || activeSystemCall != null) {
        InCallScreen(
            voipCall = activeVoipCall,
            systemCall = activeSystemCall,
            onAccept = viewModel::acceptActiveCall,
            onDeclineOrHangup = viewModel::declineOrHangupActiveCall,
            onToggleMute = viewModel::toggleActiveMute,
            onToggleSpeaker = viewModel::toggleActiveSpeaker,
            onToggleHold = viewModel::toggleActiveHold,
            onSendDtmf = viewModel::sendActiveDtmf
        )
        return
    }

    BackHandler(enabled = dialpadOpen || showBrilliantSheet || showSettingsSheet || pendingCallTarget != null) {
        when {
            pendingCallTarget != null -> viewModel.dismissCallChooser()
            showBrilliantSheet -> viewModel.closeBrilliantSheet()
            showSettingsSheet -> viewModel.closeSettingsSheet()
            dialpadOpen -> viewModel.closeDialpad()
        }
    }

    val favoriteKeys = localFavorites.map { it.numberKey }.toSet()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            GooglePhoneSearchBar(
                query = searchQuery,
                onQueryChange = viewModel::updateSearchQuery,
                brilliantAccount = brilliantAccount,
                engineRegState = engineState.registrationState,
                onOpenBrilliantConnect = viewModel::openBrilliantSheet,
                onOpenCallSettings = viewModel::openSettingsSheet,
                onRefreshLogs = viewModel::refreshDeviceData,
                onClearBrilliantLogs = viewModel::clearBrilliantHistory
            )
        },
        bottomBar = {
            GooglePhoneBottomBar(
                selectedTab = selectedTab,
                onSelectTab = viewModel::selectTab
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { viewModel.openDialpad() },
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .size(60.dp)
                    .testTag("open_dialpad_fab")
            ) {
                Icon(
                    imageVector = Icons.Default.Dialpad,
                    contentDescription = "Open keypad",
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
            ) {
                when (selectedTab) {
                    DialerTab.FAVORITES -> FavoritesTab(
                        localFavorites = localFavorites,
                        contacts = contacts,
                        hasContactsPermission = viewModel.hasContactPermission(),
                        onRequestPermissions = requestAllCallingPermissions,
                        onCall = { number, name -> viewModel.requestCallChooser(number, name) },
                        onOpenContactsTab = { viewModel.selectTab(DialerTab.CONTACTS) }
                    )
                    DialerTab.RECENTS -> RecentsTab(
                        logs = unifiedCallLogs,
                        selectedFilter = recentFilter,
                        onSelectFilter = viewModel::setRecentFilter,
                        isSyncing = isSyncing,
                        isDefaultDialer = viewModel.isDefaultDialer(),
                        hasCallLogPermission = viewModel.hasCallLogPermission(),
                        onRequestPermissions = requestAllCallingPermissions,
                        onRequestDefaultDialer = {
                            viewModel.buildDefaultDialerIntent()?.let { defaultDialerLauncher.launch(it) }
                        },
                        onSyncAll = {
                            viewModel.syncAllNow(forceServerHistory = true, triggerGoogleContactsSync = true)
                        },
                        onCall = { number, name -> viewModel.requestCallChooser(number, name) },
                        onOpenBrilliantConnect = viewModel::openBrilliantSheet
                    )
                    DialerTab.CONTACTS -> ContactsTab(
                        contacts = filteredContacts,
                        favoriteKeys = favoriteKeys,
                        isSyncing = isSyncing,
                        hasContactsPermission = viewModel.hasContactPermission(),
                        onRequestPermissions = requestAllCallingPermissions,
                        onSyncGoogleContacts = {
                            viewModel.syncAllNow(forceServerHistory = false, triggerGoogleContactsSync = true)
                        },
                        onCall = { number, name -> viewModel.requestCallChooser(number, name) },
                        onToggleFavorite = { contact ->
                            viewModel.toggleFavorite(contact.name, contact.number)
                        }
                    )
                }
            }
        }
    }

    if (dialpadOpen) {
        DialpadBottomSheet(
            dialedNumber = dialedNumber,
            matches = dialpadMatches,
            onDigit = viewModel::appendDialDigit,
            onBackspace = viewModel::backspaceDialDigit,
            onClear = viewModel::clearDialNumber,
            onSelectSuggestion = { contact ->
                viewModel.setDialNumber(contact.number)
                viewModel.requestCallChooser(contact.number, contact.name)
            },
            onCallClick = {
                viewModel.requestCallChooser(dialedNumber)
            },
            onDismiss = viewModel::closeDialpad
        )
    }

    pendingCallTarget?.let { target ->
        SimAndBrilliantChooserDialog(
            target = target,
            simAccounts = simAccounts,
            brilliantAccount = brilliantAccount,
            isDefaultDialer = viewModel.isDefaultDialer(),
            onRequestDefaultDialer = {
                viewModel.buildDefaultDialerIntent()?.let { defaultDialerLauncher.launch(it) }
            },
            onSelectSim = viewModel::placeCallWithSim,
            onSelectBrilliantOut = viewModel::placeCallWithBrilliantOut,
            onDismiss = viewModel::dismissCallChooser
        )
    }

    if (showBrilliantSheet) {
        BrilliantConnectBottomSheet(
            account = brilliantAccount,
            engineState = engineState,
            uiState = brilliantUi,
            onPhoneChange = viewModel::updateBrilliantPhone,
            onOtpChange = viewModel::updateBrilliantOtp,
            onSendSmsOtp = { viewModel.sendOtp(audio = false) },
            onSendAudioOtp = { viewModel.sendOtp(audio = true) },
            onLoginWithOtp = viewModel::loginWithOtp,
            onRefreshBalance = viewModel::refreshBrilliantBalance,
            onReconnectEngine = viewModel::reconnectEngine,
            onSyncHistory = viewModel::syncServerCallHistory,
            onRateQueryChange = viewModel::updateRateQuery,
            onCheckRate = viewModel::checkBrilliantRate,
            onBackupInputChange = viewModel::updateBackupInput,
            onGetBackupString = viewModel::getSessionBackupString,
            onBackupCopied = viewModel::notifyBackupCopied,
            onRestoreBackup = viewModel::restoreSessionBackup,
            onLogout = viewModel::logoutBrilliant,
            onDismiss = viewModel::closeBrilliantSheet
        )
    }

    if (showSettingsSheet) {
        CallSettingsBottomSheet(
            isDefaultDialer = viewModel.isDefaultDialer(),
            hasContacts = viewModel.hasContactPermission(),
            hasCallLog = viewModel.hasCallLogPermission(),
            hasPhone = viewModel.hasPhonePermissions(),
            hasAudio = viewModel.hasAudioPermission(),
            hasNotifications = viewModel.hasNotificationPermission(),
            canFullScreenIncoming = viewModel.canUseFullScreenIntent(),
            isBatteryUnrestricted = viewModel.isIgnoringBatteryOptimizations(),
            onRequestDefaultDialer = {
                viewModel.buildDefaultDialerIntent()?.let { defaultDialerLauncher.launch(it) }
            },
            onRequestFullScreenIncoming = {
                viewModel.buildFullScreenIntentSettingsIntent()?.let { defaultDialerLauncher.launch(it) }
            },
            onRequestBatteryUnrestricted = {
                defaultDialerLauncher.launch(viewModel.buildBatteryOptimizationSettingsIntent())
            },
            onRequestPermissions = requestAllCallingPermissions,
            onOpenBrilliantConnect = viewModel::openBrilliantSheet,
            onDismiss = viewModel::closeSettingsSheet
        )
    }
}
