package com.example.ui

import android.app.Application
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.brilliant.ActiveVoipCall
import com.example.brilliant.ApiResult
import com.example.brilliant.BrilliantAccountState
import com.example.brilliant.BrilliantApiClient
import com.example.brilliant.BrilliantEngineManager
import com.example.brilliant.BrilliantPrefs
import com.example.brilliant.CallRateInfo
import com.example.brilliant.EngineUiState
import com.example.data.CallDirection
import com.example.data.CallSourceType
import com.example.data.DeviceContact
import com.example.data.DeviceTelephonyRepository
import com.example.data.SimAccountOption
import com.example.data.UnifiedCallLogItem
import com.example.data.local.BrilliantCallLogEntity
import com.example.data.local.FavoriteContactEntity
import com.example.data.local.PhoneDatabase
import com.example.telecom.BrilliantConnectionService
import com.example.telecom.DialerInCallService
import com.example.telecom.SystemCallUiModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DialerTab {
    FAVORITES,
    RECENTS,
    CONTACTS
}

enum class RecentFilter(val label: String) {
    ALL("All"),
    MISSED("Missed"),
    BRILLIANT("Brilliant Out"),
    SIM("SIM")
}

data class PendingCallTarget(
    val number: String,
    val displayName: String? = null,
    val rateText: String? = null,
    val isCheckingRate: Boolean = false
)

data class BrilliantSheetUiState(
    val phoneInput: String = "",
    val otpInput: String = "",
    val rateQueryInput: String = "",
    val backupInput: String = "",
    val isBusy: Boolean = false,
    val statusMessage: String = "",
    val isError: Boolean = false,
    val rateCheckResult: String = ""
)

class DialerViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    private val db = PhoneDatabase.get(ctx)
    private val prefs = BrilliantPrefs.get(ctx)
    private val api = BrilliantApiClient(prefs)
    private val engine = BrilliantEngineManager.get(ctx)
    private val repo = DeviceTelephonyRepository(ctx)

    private val _selectedTab = MutableStateFlow(DialerTab.RECENTS)
    val selectedTab: StateFlow<DialerTab> = _selectedTab.asStateFlow()

    private val _recentFilter = MutableStateFlow(RecentFilter.ALL)
    val recentFilter: StateFlow<RecentFilter> = _recentFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _dialpadOpen = MutableStateFlow(false)
    val dialpadOpen: StateFlow<Boolean> = _dialpadOpen.asStateFlow()

    private val _dialedNumber = MutableStateFlow("")
    val dialedNumber: StateFlow<String> = _dialedNumber.asStateFlow()

    private val _simAccounts = MutableStateFlow<List<SimAccountOption>>(emptyList())
    val simAccounts: StateFlow<List<SimAccountOption>> = _simAccounts.asStateFlow()

    private val _contacts = MutableStateFlow<List<DeviceContact>>(emptyList())
    val contacts: StateFlow<List<DeviceContact>> = _contacts.asStateFlow()

    private val _systemLogs = MutableStateFlow<List<UnifiedCallLogItem>>(emptyList())

    private val _pendingCallTarget = MutableStateFlow<PendingCallTarget?>(null)
    val pendingCallTarget: StateFlow<PendingCallTarget?> = _pendingCallTarget.asStateFlow()

    private val _showBrilliantSheet = MutableStateFlow(false)
    val showBrilliantSheet: StateFlow<Boolean> = _showBrilliantSheet.asStateFlow()

    private val _showSettingsSheet = MutableStateFlow(false)
    val showSettingsSheet: StateFlow<Boolean> = _showSettingsSheet.asStateFlow()

    private val _brilliantUi = MutableStateFlow(
        BrilliantSheetUiState(phoneInput = prefs.state.value.number)
    )
    val brilliantUi: StateFlow<BrilliantSheetUiState> = _brilliantUi.asStateFlow()

    private val _permissionsVersion = MutableStateFlow(0)
    val permissionsVersion: StateFlow<Int> = _permissionsVersion.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    val brilliantAccount: StateFlow<BrilliantAccountState> = prefs.state
    val engineState: StateFlow<EngineUiState> = engine.engineState
    val activeVoipCall: StateFlow<ActiveVoipCall?> = engine.activeCall
    val activeSystemCall: StateFlow<SystemCallUiModel?> = DialerInCallService.systemCall

    val localFavorites: StateFlow<List<FavoriteContactEntity>> =
        db.favoriteDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unifiedCallLogs: StateFlow<List<UnifiedCallLogItem>> = combine(
        _systemLogs,
        db.callLogDao().observeAll(),
        _contacts,
        _recentFilter,
        _searchQuery
    ) { sysLogs, brilliantLogs, contactList, filter, query ->
        val contactByKey = contactList.associateBy { it.normalizedKey }

        val mappedBrilliant = brilliantLogs.map { item ->
            val key = DeviceTelephonyRepository.normalizeMatchKey(item.number)
            val resolvedName = item.displayName ?: contactByKey[key]?.name
            val dir = when (item.callType) {
                1 -> CallDirection.INCOMING
                3 -> CallDirection.MISSED
                5 -> CallDirection.REJECTED
                else -> CallDirection.OUTGOING
            }
            val src = if (item.source == "BRILLIANT_IN") CallSourceType.BRILLIANT_IN else CallSourceType.BRILLIANT_OUT
            UnifiedCallLogItem(
                id = "br_${item.id}",
                number = item.number,
                displayName = resolvedName,
                direction = dir,
                timestamp = item.timestamp,
                durationSec = item.durationSec,
                source = src,
                accountLabel = "Brilliant Out",
                rateNote = item.rateNote
            )
        }

        val resolvedSys = sysLogs.map { item ->
            val key = DeviceTelephonyRepository.normalizeMatchKey(item.number)
            val resolvedName = item.displayName ?: contactByKey[key]?.name
            item.copy(displayName = resolvedName)
        }

        val merged = (mappedBrilliant + resolvedSys)
            .sortedByDescending { it.timestamp }
            .filter { item ->
                when (filter) {
                    RecentFilter.ALL -> true
                    RecentFilter.MISSED -> item.direction == CallDirection.MISSED
                    RecentFilter.BRILLIANT -> item.source != CallSourceType.SIM_CALL
                    RecentFilter.SIM -> item.source == CallSourceType.SIM_CALL
                }
            }
            .filter { item ->
                if (query.isBlank()) true
                else DeviceTelephonyRepository.matchesT9(
                    item.displayName ?: "",
                    item.number,
                    query
                )
            }
        merged
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredContacts: StateFlow<List<DeviceContact>> = combine(
        _contacts,
        _searchQuery
    ) { list, query ->
        if (query.isBlank()) list
        else list.filter { DeviceTelephonyRepository.matchesT9(it.name, it.number, query) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dialpadMatches: StateFlow<List<DeviceContact>> = combine(
        _contacts,
        _dialedNumber
    ) { list, dialed ->
        if (dialed.isBlank()) emptyList()
        else list.filter { DeviceTelephonyRepository.matchesT9(it.name, it.number, dialed) }.take(5)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var rateLookupJob: Job? = null
    private var syncJob: Job? = null
    private var lastServerHistorySyncMs = 0L

    private val contentHandler = Handler(Looper.getMainLooper())
    private val contactsObserver = object : ContentObserver(contentHandler) {
        override fun onChange(selfChange: Boolean) {
            scheduleDeviceSync(includeServerHistory = false)
        }
    }
    private val callLogObserver = object : ContentObserver(contentHandler) {
        override fun onChange(selfChange: Boolean) {
            scheduleDeviceSync(includeServerHistory = true)
        }
    }

    init {
        engine.setContactResolver { rawNum ->
            val key = DeviceTelephonyRepository.normalizeMatchKey(rawNum)
            _contacts.value.firstOrNull { it.normalizedKey == key }?.name
        }
        registerContentObservers()
        observeCallEndForAutoSync()
        syncAllNow(forceServerHistory = true)
        if (prefs.state.value.isLoggedIn) {
            BrilliantConnectionService.registerSelfManagedAccount(ctx, prefs.state.value.number)
            viewModelScope.launch(Dispatchers.IO) {
                api.fetchBalance()
                engine.startEngine()
            }
        }
    }

    private fun registerContentObservers() {
        try {
            ctx.contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                contactsObserver
            )
            ctx.contentResolver.registerContentObserver(
                CallLog.Calls.CONTENT_URI,
                true,
                callLogObserver
            )
        } catch (_: Throwable) {}
    }

    private fun observeCallEndForAutoSync() {
        viewModelScope.launch {
            var hadVoip = false
            engine.activeCall.collect { call ->
                if (call != null) {
                    hadVoip = true
                } else if (hadVoip) {
                    hadVoip = false
                    syncAllNow(forceServerHistory = true)
                }
            }
        }
        viewModelScope.launch {
            var hadSim = false
            DialerInCallService.systemCall.collect { call ->
                if (call != null) {
                    hadSim = true
                } else if (hadSim) {
                    hadSim = false
                    kotlinx.coroutines.delay(500L)
                    syncAllNow(forceServerHistory = false)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            ctx.contentResolver.unregisterContentObserver(contactsObserver)
            ctx.contentResolver.unregisterContentObserver(callLogObserver)
        } catch (_: Throwable) {}
    }

    fun selectTab(tab: DialerTab) {
        _selectedTab.value = tab
        when (tab) {
            DialerTab.RECENTS -> syncAllNow(forceServerHistory = false)
            DialerTab.CONTACTS, DialerTab.FAVORITES -> syncAllNow(
                forceServerHistory = false,
                triggerGoogleContactsSync = true
            )
        }
    }

    fun setRecentFilter(filter: RecentFilter) {
        _recentFilter.value = filter
        syncAllNow(forceServerHistory = false)
    }

    fun updateSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun openDialpad(prefill: String = "") {
        if (prefill.isNotEmpty()) _dialedNumber.value = prefill
        _dialpadOpen.value = true
    }

    fun closeDialpad() {
        _dialpadOpen.value = false
    }

    fun appendDialDigit(ch: String) {
        _dialedNumber.value += ch
    }

    fun backspaceDialDigit() {
        val cur = _dialedNumber.value
        if (cur.isNotEmpty()) _dialedNumber.value = cur.dropLast(1)
    }

    fun clearDialNumber() {
        _dialedNumber.value = ""
    }

    fun setDialNumber(value: String) {
        _dialedNumber.value = value
    }

    fun refreshDeviceData() {
        _permissionsVersion.value += 1
        syncAllNow(forceServerHistory = true, triggerGoogleContactsSync = true)
    }

    private fun scheduleDeviceSync(includeServerHistory: Boolean) {
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            kotlinx.coroutines.delay(350L)
            syncAllInternal(
                forceServerHistory = includeServerHistory,
                triggerGoogleContactsSync = false
            )
        }
    }

    fun syncAllNow(
        forceServerHistory: Boolean = true,
        triggerGoogleContactsSync: Boolean = false
    ) {
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            syncAllInternal(
                forceServerHistory = forceServerHistory,
                triggerGoogleContactsSync = triggerGoogleContactsSync
            )
        }
    }

    private suspend fun syncAllInternal(
        forceServerHistory: Boolean,
        triggerGoogleContactsSync: Boolean
    ) {
        _isSyncing.value = true
        try {
            if (triggerGoogleContactsSync && hasContactPermission()) {
                repo.requestGoogleContactsSync()
            }
            val sims = repo.loadSimAccounts()
            _simAccounts.value = sims
            _contacts.value = repo.loadDeviceContacts()
            _systemLogs.value = repo.loadSystemCallLogs(sims)

            val now = System.currentTimeMillis()
            val shouldFetchServer = prefs.state.value.isLoggedIn &&
                (forceServerHistory || now - lastServerHistorySyncMs >= 8_000L)
            if (shouldFetchServer) {
                lastServerHistorySyncMs = now
                when (val res = api.fetchServerCallHistory()) {
                    is ApiResult.Success -> {
                        insertUniqueBrilliantLogs(res.data)
                    }
                    is ApiResult.Error -> Unit
                }
            }
        } finally {
            _isSyncing.value = false
        }
    }

    private suspend fun insertUniqueBrilliantLogs(entries: List<BrilliantCallLogEntity>) {
        for (entry in entries) {
            val dup = db.callLogDao().existsSimilar(
                number = entry.number,
                callType = entry.callType,
                minTs = entry.timestamp - 5_000L,
                maxTs = entry.timestamp + 5_000L
            )
            if (!dup) {
                db.callLogDao().insert(entry)
            }
        }
    }

    fun hasContactPermission(): Boolean = repo.hasPermission(android.Manifest.permission.READ_CONTACTS)
    fun hasCallLogPermission(): Boolean = repo.hasPermission(android.Manifest.permission.READ_CALL_LOG)
    fun hasPhonePermissions(): Boolean =
        repo.hasPermission(android.Manifest.permission.CALL_PHONE) &&
            repo.hasPermission(android.Manifest.permission.READ_PHONE_STATE)
    fun hasAudioPermission(): Boolean = repo.hasPermission(android.Manifest.permission.RECORD_AUDIO)
    fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            repo.hasPermission(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }

    fun canUseFullScreenIntent(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.canUseFullScreenIntent() == true
            } catch (_: Throwable) {
                false
            }
        } else {
            true
        }
    }

    fun buildFullScreenIntentSettingsIntent(): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = Uri.parse("package:${ctx.packageName}")
            }
        } else {
            null
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        return try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
            pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        } catch (_: Throwable) {
            false
        }
    }

    fun buildBatteryOptimizationSettingsIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }

    fun isDefaultDialer(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = ctx.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                rm?.isRoleHeld(RoleManager.ROLE_DIALER) == true
            } else {
                val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                tm?.defaultDialerPackage == ctx.packageName
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun buildDefaultDialerIntent(): Intent? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = ctx.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                rm?.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            } else {
                Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
                    putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, ctx.packageName)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun requestCallChooser(rawNumber: String, displayName: String? = null) {
        val clean = rawNumber.trim()
        if (clean.isBlank()) return
        val resolvedName = displayName ?: _contacts.value.firstOrNull {
            it.normalizedKey == DeviceTelephonyRepository.normalizeMatchKey(clean)
        }?.name

        val isLoggedIn = prefs.state.value.isLoggedIn
        _pendingCallTarget.value = PendingCallTarget(
            number = clean,
            displayName = resolvedName,
            rateText = null,
            isCheckingRate = isLoggedIn
        )

        rateLookupJob?.cancel()
        if (isLoggedIn) {
            rateLookupJob = viewModelScope.launch {
                val res = api.fetchCallPrice(clean)
                val current = _pendingCallTarget.value ?: return@launch
                if (current.number == clean) {
                    _pendingCallTarget.value = when (res) {
                        is ApiResult.Success -> current.copy(
                            rateText = res.data.rateDisplay,
                            isCheckingRate = false
                        )
                        is ApiResult.Error -> current.copy(isCheckingRate = false)
                    }
                }
            }
        }
    }

    fun dismissCallChooser() {
        rateLookupJob?.cancel()
        _pendingCallTarget.value = null
    }

    fun placeCallWithSim(sim: SimAccountOption) {
        val target = _pendingCallTarget.value ?: return
        dismissCallChooser()
        _dialpadOpen.value = false
        repo.placeSimCall(target.number, sim)
    }

    fun placeCallWithBrilliantOut() {
        val target = _pendingCallTarget.value ?: return
        dismissCallChooser()
        if (!prefs.state.value.isLoggedIn) {
            _showBrilliantSheet.value = true
            _brilliantUi.value = _brilliantUi.value.copy(
                statusMessage = "Sign in to Brilliant Connect to place Brilliant Out calls",
                isError = true
            )
            return
        }
        _dialpadOpen.value = false
        engine.placeBrilliantOutCall(target.number, target.displayName, target.rateText)
    }

    fun toggleFavorite(name: String, number: String) {
        val key = DeviceTelephonyRepository.normalizeMatchKey(number).ifBlank { number }
        viewModelScope.launch {
            if (db.favoriteDao().exists(key)) {
                db.favoriteDao().deleteByKey(key)
            } else {
                db.favoriteDao().upsert(
                    FavoriteContactEntity(
                        numberKey = key,
                        name = name.ifBlank { number },
                        number = number,
                        colorIndex = kotlin.math.abs(name.hashCode())
                    )
                )
            }
        }
    }

    fun clearBrilliantHistory() {
        viewModelScope.launch {
            db.callLogDao().clearAll()
        }
    }

    // ---- Brilliant Connect Account Sheet Actions ----

    fun openBrilliantSheet() {
        _brilliantUi.value = _brilliantUi.value.copy(
            phoneInput = _brilliantUi.value.phoneInput.ifBlank { prefs.state.value.number }
        )
        _showBrilliantSheet.value = true
    }

    fun closeBrilliantSheet() {
        _showBrilliantSheet.value = false
    }

    fun openSettingsSheet() {
        _showSettingsSheet.value = true
    }

    fun closeSettingsSheet() {
        _showSettingsSheet.value = false
    }

    fun updateBrilliantPhone(v: String) {
        _brilliantUi.value = _brilliantUi.value.copy(phoneInput = v)
    }

    fun updateBrilliantOtp(v: String) {
        _brilliantUi.value = _brilliantUi.value.copy(otpInput = v)
    }

    fun updateRateQuery(v: String) {
        _brilliantUi.value = _brilliantUi.value.copy(rateQueryInput = v)
    }

    fun updateBackupInput(v: String) {
        _brilliantUi.value = _brilliantUi.value.copy(backupInput = v)
    }

    fun getSessionBackupString(): String? = prefs.exportSessionBackup()

    fun notifyBackupCopied() {
        _brilliantUi.value = _brilliantUi.value.copy(
            statusMessage = "Session backup copied! Save it in Notes to sign in later without OTP.",
            isError = false
        )
    }

    fun restoreSessionBackup() {
        val raw = _brilliantUi.value.backupInput
        viewModelScope.launch {
            _brilliantUi.value = _brilliantUi.value.copy(
                isBusy = true,
                statusMessage = "Restoring session...",
                isError = false
            )
            if (!prefs.restoreSessionBackup(raw)) {
                _brilliantUi.value = _brilliantUi.value.copy(
                    isBusy = false,
                    statusMessage = "Invalid backup key. Paste the full BP1:... text.",
                    isError = true
                )
                return@launch
            }
            val balRes = api.fetchBalance()
            api.fetchProfile()
            val acct = prefs.reload()
            if (balRes is ApiResult.Success) {
                BrilliantConnectionService.registerSelfManagedAccount(ctx, acct.number)
                viewModelScope.launch(Dispatchers.IO) {
                    engine.startEngine(forceRestart = true)
                }
                _brilliantUi.value = _brilliantUi.value.copy(
                    isBusy = false,
                    backupInput = "",
                    phoneInput = acct.number,
                    statusMessage = "Restored ${acct.formattedNumber} without OTP!",
                    isError = false
                )
            } else if (balRes is ApiResult.Error) {
                prefs.clearSession()
                _brilliantUi.value = _brilliantUi.value.copy(
                    isBusy = false,
                    statusMessage = "Saved token expired or rejected (${balRes.message}). Sign in with OTP.",
                    isError = true
                )
            }
        }
    }

    fun sendOtp(audio: Boolean) {
        val num = _brilliantUi.value.phoneInput
        viewModelScope.launch {
            _brilliantUi.value = _brilliantUi.value.copy(
                isBusy = true,
                statusMessage = if (audio) "Requesting Audio OTP call..." else "Sending SMS OTP...",
                isError = false
            )
            when (val res = api.sendOtp(num, audio)) {
                is ApiResult.Success -> _brilliantUi.value = _brilliantUi.value.copy(
                    isBusy = false,
                    statusMessage = res.data,
                    isError = false
                )
                is ApiResult.Error -> _brilliantUi.value = _brilliantUi.value.copy(
                    isBusy = false,
                    statusMessage = res.message,
                    isError = true
                )
            }
        }
    }

    fun loginWithOtp() {
        val num = _brilliantUi.value.phoneInput
        val otp = _brilliantUi.value.otpInput
        viewModelScope.launch {
            _brilliantUi.value = _brilliantUi.value.copy(
                isBusy = true,
                statusMessage = "Verifying OTP & signing in...",
                isError = false
            )
            when (val res = api.verifyOtpAndLogin(num, otp)) {
                is ApiResult.Success -> {
                    BrilliantConnectionService.registerSelfManagedAccount(ctx, res.data.number)
                    viewModelScope.launch(Dispatchers.IO) {
                        engine.startEngine()
                    }
                    _brilliantUi.value = _brilliantUi.value.copy(
                        isBusy = false,
                        otpInput = "",
                        statusMessage = "Signed in as ${res.data.formattedNumber}",
                        isError = false
                    )
                }
                is ApiResult.Error -> _brilliantUi.value = _brilliantUi.value.copy(
                    isBusy = false,
                    statusMessage = res.message,
                    isError = true
                )
            }
        }
    }

    fun refreshBrilliantBalance() {
        viewModelScope.launch {
            _brilliantUi.value = _brilliantUi.value.copy(isBusy = true, isError = false)
            val balRes = api.fetchBalance()
            api.fetchProfile()
            _brilliantUi.value = when (balRes) {
                is ApiResult.Success -> _brilliantUi.value.copy(
                    isBusy = false,
                    statusMessage = "Balance updated: ${balRes.data}",
                    isError = false
                )
                is ApiResult.Error -> _brilliantUi.value.copy(
                    isBusy = false,
                    statusMessage = balRes.message,
                    isError = true
                )
            }
        }
    }

    fun checkBrilliantRate() {
        val q = _brilliantUi.value.rateQueryInput
        viewModelScope.launch {
            _brilliantUi.value = _brilliantUi.value.copy(isBusy = true)
            when (val res = api.fetchCallPrice(q)) {
                is ApiResult.Success -> _brilliantUi.value = _brilliantUi.value.copy(
                    isBusy = false,
                    rateCheckResult = "+${res.data.number}: ${res.data.rateDisplay}",
                    isError = false
                )
                is ApiResult.Error -> _brilliantUi.value = _brilliantUi.value.copy(
                    isBusy = false,
                    rateCheckResult = res.message,
                    isError = true
                )
            }
        }
    }

    fun syncServerCallHistory() {
        viewModelScope.launch {
            _isSyncing.value = true
            _brilliantUi.value = _brilliantUi.value.copy(isBusy = true)
            try {
                val sims = repo.loadSimAccounts()
                _simAccounts.value = sims
                _systemLogs.value = repo.loadSystemCallLogs(sims)
                when (val res = api.fetchServerCallHistory()) {
                    is ApiResult.Success -> {
                        insertUniqueBrilliantLogs(res.data)
                        lastServerHistorySyncMs = System.currentTimeMillis()
                        _brilliantUi.value = _brilliantUi.value.copy(
                            isBusy = false,
                            statusMessage = "Synced ${res.data.size} Brilliant + phone call records",
                            isError = false
                        )
                    }
                    is ApiResult.Error -> _brilliantUi.value = _brilliantUi.value.copy(
                        isBusy = false,
                        statusMessage = res.message,
                        isError = true
                    )
                }
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun reconnectEngine() {
        engine.reconnectNow()
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        engine.onAppForeground(inForeground)
        if (inForeground) {
            syncAllNow(forceServerHistory = false)
        }
    }

    fun logoutBrilliant() {
        viewModelScope.launch {
            _brilliantUi.value = _brilliantUi.value.copy(isBusy = true)
            engine.stopEngine()
            api.logout()
            _brilliantUi.value = BrilliantSheetUiState(
                statusMessage = "Signed out of Brilliant Connect"
            )
        }
    }

    // ---- Active Call Controls ----

    fun acceptActiveCall() {
        if (activeVoipCall.value != null) engine.acceptIncoming()
        else if (activeSystemCall.value != null) DialerInCallService.answer()
    }

    fun declineOrHangupActiveCall() {
        val voip = activeVoipCall.value
        if (voip != null) {
            if (voip.phase == com.example.brilliant.VoipCallPhase.INCOMING) {
                engine.declineIncoming()
            } else {
                engine.hangup()
            }
        } else if (activeSystemCall.value != null) {
            DialerInCallService.rejectOrHangup()
        }
    }

    fun toggleActiveMute() {
        if (activeVoipCall.value != null) engine.toggleMute()
        else if (activeSystemCall.value != null) DialerInCallService.toggleMute()
    }

    fun toggleActiveSpeaker() {
        if (activeVoipCall.value != null) engine.toggleSpeaker()
        else if (activeSystemCall.value != null) DialerInCallService.toggleSpeaker()
    }

    fun toggleActiveHold() {
        if (activeVoipCall.value != null) engine.toggleHold()
        else if (activeSystemCall.value != null) DialerInCallService.toggleHold()
    }

    fun sendActiveDtmf(digit: Char) {
        if (activeVoipCall.value != null) engine.sendDtmf(digit.toString())
        else if (activeSystemCall.value != null) DialerInCallService.sendDtmf(digit)
    }
}
