package com.example.brilliant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.beint.project.core.MessageEvent
import com.beint.project.core.RtmpEvent
import com.beint.project.core.SignalingEventType
import com.beint.project.core.wrapper.ProjectWrapper
import com.beint.project.core.wrapper.ProxyVideoConsumerCallback
import com.beint.project.core.wrapper.UrlConfig
import com.example.MainActivity
import com.example.data.local.BrilliantCallLogEntity
import com.example.data.local.PhoneDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

enum class EngineRegistrationState {
    IDLE,
    CONNECTING,
    REGISTERED,
    FAILED,
    NATIVE_UNAVAILABLE
}

enum class VoipCallPhase {
    DIALING,
    RINGING,
    INCOMING,
    ACTIVE,
    ENDED
}

data class ActiveVoipCall(
    val callId: String,
    val number: String,
    val displayName: String?,
    val isIncoming: Boolean,
    val phase: VoipCallPhase,
    val startedAtMs: Long = System.currentTimeMillis(),
    val connectedAtMs: Long? = null,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isOnHold: Boolean = false,
    val rateNote: String? = null,
    val statusNote: String = "",
    val audioDiagnostic: String = ""
)

data class EngineUiState(
    val nativeLibraryLoaded: Boolean = false,
    val registrationState: EngineRegistrationState = EngineRegistrationState.IDLE,
    val statusMessage: String = "Engine idle",
    val engineVersion: String = "",
    val logs: List<String> = emptyList()
)

class BrilliantEngineManager private constructor(context: Context) : ProjectWrapper.Listener {

    companion object {
        private const val TAG = "BrilliantEngine"
        private val HOSTS = arrayOf(
            "nba.zangi.com", "nba.zangi.com", "zvx2.zangi.com",
            "zvx2.zangi.com", "nba.zangi.com", "nba.zangi.com"
        )
        private val PORTS = intArrayOf(5223, 443, 5223, 443, 5223, 5223)
        private val UVAR = intArrayOf(0, 0, 0, 0, 1, 2)
        private const val AUDIO_CODECS = "opus8_16;opus8_8;gsm;gsm_2g;gsm_abc;speex"
        private const val VIDEO_CODECS = "vp8.4;vp8.1;vp8_conf"

        @Volatile
        private var instance: BrilliantEngineManager? = null

        fun get(context: Context): BrilliantEngineManager {
            return instance ?: synchronized(this) {
                instance ?: BrilliantEngineManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val ctx = context.applicationContext
    private val prefs = BrilliantPrefs.get(ctx)
    private val db = PhoneDatabase.get(ctx)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _engineState = MutableStateFlow(EngineUiState())
    val engineState: StateFlow<EngineUiState> = _engineState.asStateFlow()

    private val _activeCall = MutableStateFlow<ActiveVoipCall?>(null)
    val activeCall: StateFlow<ActiveVoipCall?> = _activeCall.asStateFlow()

    private var jniLoaded = false
    private var nativeMissing = false
    private var started = false
    @Volatile var registered = false
        private set
    @Volatile var callConnected = false
        private set

    private var currentCallId: String? = null
    private var incomingCallId: String? = null
    private var currentLogId: Long? = null
    private var attempt = 0
    private var lastWorkingAttempt = 0
    private var contactResolver: ((String) -> String?)? = null

    @Volatile private var sawCallProgress = false
    @Volatile private var lastReconnectAttemptMs = 0L
    @Volatile private var reconnecting = false
    @Volatile private var networkCallbackRegistered = false
    @Volatile private var lastRxEventMs = 0L
    @Volatile private var lastPingSentMs = 0L
    @Volatile private var awaitingPong = false
    private var callWakeLock: PowerManager.WakeLock? = null

    @Volatile private var audioRunning = false
    @Volatile private var muted = false
    @Volatile private var startedAudioRate = 0
    @Volatile private var txFramesCount = 0L
    @Volatile private var rxFramesCount = 0L
    @Volatile private var initAudioResult = 0
    @Volatile private var micReadStatus = "OK"
    @Volatile private var lastEventName = ""
    private var recThread: Thread? = null
    private var playThread: Thread? = null
    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var pingThreadStarted = false

    private val inviteHandler: Handler by lazy {
        HandlerThread("InviteHandlerThread").apply { start() }.let { Handler(it.looper) }
    }

    private val audioCtrlHandler: Handler by lazy {
        HandlerThread("AudioControlThread").apply { start() }.let { Handler(it.looper) }
    }

    fun setContactResolver(resolver: (String) -> String?) {
        contactResolver = resolver
    }

    private fun log(message: String) {
        Log.i(TAG, message)
        prefs.appendEngineLog(message)
        val updated = (listOf(message) + _engineState.value.logs).take(60)
        _engineState.value = _engineState.value.copy(logs = updated)
    }

    private fun deployCert(name: String) {
        try {
            val dir = ctx.filesDir.parentFile ?: return
            val out = File(dir, name)
            if (out.exists() && out.length() > 0) return
            ctx.assets.open(name).use { input ->
                FileOutputStream(out).use { fos ->
                    input.copyTo(fos)
                    fos.flush()
                }
            }
        } catch (_: Exception) {
            // Asset may not exist if native certs are not bundled yet
        }
    }

    @Synchronized
    fun loadJni(): Boolean {
        if (jniLoaded) return true
        if (nativeMissing) return false
        return try {
            deployCert("wscert.pem")
            deployCert("ws_ca.pem")
            deployCert("public.pem")
            deployCert("public-packet.pem")
            System.loadLibrary("projectcore")
            ProjectWrapper.setListener(this)
            val dataFolder = ctx.filesDir.parent ?: ctx.filesDir.absolutePath
            val logDir = File(ctx.filesDir, "zangi").apply { mkdirs() }
            val logName = logDir.absolutePath + "/log_" +
                SimpleDateFormat("EEE", Locale.ENGLISH).format(Date()) + ".txt"
            ProjectWrapper.init(dataFolder, logName)
            jniLoaded = true
            val ver = safeEngineVersion()
            _engineState.value = _engineState.value.copy(
                nativeLibraryLoaded = true,
                engineVersion = ver,
                statusMessage = "VoIP engine loaded (v$ver)"
            )
            log("Engine loaded, version=$ver")
            true
        } catch (t: Throwable) {
            nativeMissing = true
            val msg = "Native VoIP library (libprojectcore.so) not bundled in jniLibs"
            _engineState.value = _engineState.value.copy(
                nativeLibraryLoaded = false,
                registrationState = EngineRegistrationState.NATIVE_UNAVAILABLE,
                statusMessage = msg
            )
            log("Engine load skipped: ${t.message}")
            false
        }
    }

    private fun safeEngineVersion(): String {
        return try {
            ProjectWrapper.getEngineVersion() ?: "?"
        } catch (_: Throwable) {
            "?"
        }
    }

    @Synchronized
    fun startEngine(
        forceRetryVariant: Boolean = false,
        forceRestart: Boolean = false
    ): Int {
        val account = prefs.reload()
        if (!account.isLoggedIn) {
            _engineState.value = _engineState.value.copy(
                registrationState = EngineRegistrationState.IDLE,
                statusMessage = "Sign in to Brilliant Connect first"
            )
            return -1
        }
        if (!loadJni()) return -100
        registerNetworkCallback()

        if (!forceRetryVariant && !forceRestart && started && isConnected() && registered) {
            return 0
        }

        if (forceRetryVariant) {
            attempt = (attempt + 1) % HOSTS.size
        } else if (forceRestart) {
            attempt = lastWorkingAttempt
        }

        if (started) {
            try { ProjectWrapper.unRegister(false) } catch (_: Throwable) {}
            try { ProjectWrapper.stop() } catch (_: Throwable) {}
            started = false
            registered = false
            try { Thread.sleep(250L) } catch (_: Throwable) {}
        } else {
            registered = false
        }

        _engineState.value = _engineState.value.copy(
            registrationState = EngineRegistrationState.CONNECTING,
            statusMessage = "Connecting to Brilliant signaling..."
        )

        val udid = prefs.getOrCreateUdid()
        val dm = DisplayMetrics()
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        @Suppress("DEPRECATION")
        wm?.defaultDisplay?.getRealMetrics(dm)

        var prefix = account.prefix.ifBlank { "ba" }
        var protimeSip = ""
        try {
            val p = UrlConfig.INSTANCE.getUrl(1)
            if (!p.isNullOrBlank()) prefix = p
            val s = UrlConfig.INSTANCE.getUrl(0)
            if (s != null) protimeSip = s
        } catch (t: Throwable) {
            log("UrlConfig read fallback: ${t.message}")
        }

        val host = HOSTS[attempt.coerceIn(0, HOSTS.lastIndex)]
        val port = PORTS[attempt.coerceIn(0, PORTS.lastIndex)]
        val uv = UVAR[attempt.coerceIn(0, UVAR.lastIndex)]
        val number = account.number
        val uname = when (uv) {
            1 -> "+$number"
            2 -> if (number.startsWith("880")) "0${number.substring(3)}" else number
            3 -> "ba$number"
            else -> number
        }

        log("Registering on $host:$port (variant=$uv, prefix=$prefix)")
        val r = ProjectWrapper.start(
            host, port, null, udid, "",
            uname, account.token, "",
            safeEngineVersion(), "${Build.MODEL} ${Build.VERSION.SDK_INT}",
            "3.6.4", prefix, protimeSip,
            dm.widthPixels, dm.heightPixels, 1, 1, 0
        )
        started = (r == 0)
        lastRxEventMs = System.currentTimeMillis()
        awaitingPong = false
        try { ProjectWrapper.startLogs() } catch (_: Throwable) {}
        try { ProjectWrapper.setVideoHandler(ProxyVideoConsumerCallback()) } catch (_: Throwable) {}
        try { ProjectWrapper.setAppState(true) } catch (_: Throwable) {}

        startForegroundService()
        startKeepAliveLoop()
        log("Engine start result=$r")
        return r
    }

    @Synchronized
    fun stopEngine() {
        try {
            if (jniLoaded) {
                ProjectWrapper.unRegister(false)
                ProjectWrapper.stop()
            }
        } catch (_: Throwable) {}
        started = false
        registered = false
        awaitingPong = false
        attempt = 0
        _engineState.value = _engineState.value.copy(
            registrationState = EngineRegistrationState.IDLE,
            statusMessage = "Engine stopped"
        )
    }

    fun reconnectNow() {
        scope.launch {
            if (!prefs.reload().isLoggedIn) return@launch
            if (!loadJni()) return@launch
            if (!started) {
                startEngine(forceRestart = true)
                return@launch
            }
            // Prefer clean restart on primary/last-working endpoint instead of shifting into wrong username variants
            val cycle = !registered && !isConnected() && _engineState.value.registrationState == EngineRegistrationState.FAILED
            startEngine(forceRetryVariant = cycle, forceRestart = true)
        }
    }

    fun onAppForeground(inForeground: Boolean) {
        if (!jniLoaded) return
        // Always keep setAppState(true) so Zangi routes incoming INVITEs over the persistent socket
        // instead of attempting push wakeups and returning Busy.
        try {
            ProjectWrapper.setAppState(true)
        } catch (_: Throwable) {}
        if (inForeground && prefs.reload().isLoggedIn && _activeCall.value == null) {
            scope.launch {
                ensureEngineConnected("app-resume")
            }
        }
    }

    private fun acquireCallWakeLock() {
        try {
            if (callWakeLock?.isHeld == true) return
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            callWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BrilliantPhone:VoipCall").apply {
                setReferenceCounted(false)
                acquire(2 * 60 * 60 * 1000L)
            }
        } catch (_: Throwable) {}
    }

    private fun releaseCallWakeLock() {
        try {
            if (callWakeLock?.isHeld == true) callWakeLock?.release()
        } catch (_: Throwable) {}
        callWakeLock = null
    }

    @Synchronized
    private fun registerNetworkCallback() {
        if (networkCallbackRegistered) return
        try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, object : ConnectivityManager.NetworkCallback() {
                private var activeNet: Network? = null

                override fun onAvailable(network: Network) {
                    val changed = activeNet != null && activeNet != network
                    activeNet = network
                    if (!jniLoaded || !prefs.reload().isLoggedIn) return
                    inviteHandler.post {
                        try { ProjectWrapper.onNetChange(1) } catch (_: Throwable) {}
                    }
                    if (_activeCall.value == null && (changed || !isConnected() || !registered)) {
                        log("Network available (changed=$changed) — checking engine")
                        scheduleReconnect("network-available", forceRestart = changed || !isConnected())
                    }
                }

                override fun onLost(network: Network) {
                    if (activeNet == network) activeNet = null
                    if (!jniLoaded || !prefs.reload().isLoggedIn) return
                    if (!isConnected()) {
                        registered = false
                        _engineState.value = _engineState.value.copy(
                            registrationState = EngineRegistrationState.CONNECTING,
                            statusMessage = "Network lost — waiting to reconnect..."
                        )
                    }
                }
            })
            networkCallbackRegistered = true
        } catch (t: Throwable) {
            log("NetworkCallback error: ${t.message}")
        }
    }

    private fun scheduleReconnect(reason: String, forceRestart: Boolean = false) {
        val now = System.currentTimeMillis()
        if (reconnecting || now - lastReconnectAttemptMs < 4_000L) return
        lastReconnectAttemptMs = now
        scope.launch {
            ensureEngineConnected(reason, forceRestart)
        }
    }

    private fun verifyLivePong(timeoutMs: Long = 1500L): Boolean {
        if (!jniLoaded || !started || !isConnected() || !registered) return false
        val rxAge = System.currentTimeMillis() - lastRxEventMs
        if (rxAge in 0..8_000L) return true
        val pingTs = System.currentTimeMillis()
        lastPingSentMs = pingTs
        awaitingPong = true
        try {
            ProjectWrapper.sendPing()
        } catch (_: Throwable) {
            return false
        }
        val deadline = pingTs + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!isConnected() || !registered) return false
            if (lastRxEventMs >= pingTs) {
                awaitingPong = false
                return true
            }
            try { Thread.sleep(100L) } catch (_: Throwable) { break }
        }
        return lastRxEventMs >= pingTs && isConnected() && registered
    }

    private fun ensureEngineConnected(reason: String, forceRestart: Boolean = false): Boolean {
        if (!prefs.reload().isLoggedIn) return false
        if (!loadJni()) return false
        if (reconnecting) {
            for (i in 0 until 15) {
                if (!reconnecting) break
                try { Thread.sleep(200L) } catch (_: Throwable) { break }
            }
            if (started && isConnected() && registered && !forceRestart) return true
        }
        if (!forceRestart && started && isConnected() && registered) {
            if (verifyLivePong(timeoutMs = 1500L)) return true
            log("Zombie socket detected ($reason) — pong timeout, restarting engine")
            registered = false
            awaitingPong = false
        }
        if (reconnecting) return registered && isConnected()
        reconnecting = true
        return try {
            val needFullRestart = forceRestart || !isConnected() || !registered
            log("Reconnecting engine ($reason, connected=${isConnected()}, reg=$registered, force=$needFullRestart)")
            if (!needFullRestart && started && !isConnected()) {
                try {
                    val rc = ProjectWrapper.reconnect(0)
                    log("ProjectWrapper.reconnect(0)=$rc")
                    for (i in 0 until 8) {
                        if (isConnected() && registered) return true
                        Thread.sleep(300L)
                    }
                } catch (_: Throwable) {}
            }
            startEngine(forceRestart = true)
            for (i in 0 until 20) {
                if (isConnected() && registered) return true
                Thread.sleep(250L)
            }
            isConnected() && registered
        } finally {
            reconnecting = false
        }
    }

    private fun startForegroundService(inCall: Boolean = false) {
        try {
            val svc = Intent(ctx, BrilliantService::class.java).apply {
                action = if (inCall) BrilliantService.ACTION_START_IN_CALL else BrilliantService.ACTION_START_ONLINE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(svc)
            } else {
                ctx.startService(svc)
            }
        } catch (t: Throwable) {
            log("Foreground service error: ${t.message}")
        }
    }

    private fun startKeepAliveLoop() {
        if (pingThreadStarted) return
        pingThreadStarted = true
        Thread({
            while (true) {
                try {
                    Thread.sleep(10_000L)
                    if (!jniLoaded || !prefs.reload().isLoggedIn) continue
                    // Never restart or tear down the VoIP engine while a call is active
                    if (_activeCall.value != null) continue
                    try { ProjectWrapper.setAppState(true) } catch (_: Throwable) {}
                    val connected = isConnected()
                    val now = System.currentTimeMillis()
                    if (!started || !connected || !registered) {
                        log("Keepalive detected disconnect (started=$started connected=$connected reg=$registered)")
                        awaitingPong = false
                        ensureEngineConnected("keepalive-disconnected", forceRestart = true)
                    } else if (awaitingPong && now - lastPingSentMs >= 6_000L && lastRxEventMs < lastPingSentMs) {
                        log("Keepalive pong timeout (${now - lastPingSentMs}ms) — forcing clean reconnect")
                        registered = false
                        awaitingPong = false
                        ensureEngineConnected("keepalive-pong-timeout", forceRestart = true)
                    } else if (now - lastRxEventMs >= 10_000L) {
                        lastPingSentMs = now
                        awaitingPong = true
                        try { ProjectWrapper.sendPing() } catch (_: Throwable) {}
                    }
                } catch (_: Throwable) {}
            }
        }, "BrilliantKeepAlive").apply { isDaemon = true }.start()
    }

    fun isConnected(): Boolean {
        return try {
            jniLoaded && ProjectWrapper.isConnected() > 0
        } catch (_: Throwable) {
            false
        }
    }

    fun localIp(): String {
        return try {
            Collections.list(NetworkInterface.getNetworkInterfaces()).firstNotNullOfOrNull { ni ->
                Collections.list(ni.inetAddresses).firstOrNull { a ->
                    !a.isLoopbackAddress && a is Inet4Address
                }?.hostAddress
            }.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun placeBrilliantOutCall(
        rawNumber: String,
        contactName: String?,
        rateNote: String? = null
    ) {
        val callee = BrilliantApiClient.normalizeBdNumber(rawNumber)
        if (callee.length < 7) return
        val resolvedName = contactName ?: contactResolver?.invoke(callee)

        if (!jniLoaded && !nativeMissing) {
            loadJni()
        }

        if (nativeMissing) {
            val tempId = UUID.randomUUID().toString()
            currentCallId = tempId
            _activeCall.value = ActiveVoipCall(
                callId = tempId,
                number = callee,
                displayName = resolvedName,
                isIncoming = false,
                phase = VoipCallPhase.DIALING,
                rateNote = rateNote,
                statusNote = "Native libprojectcore.so missing in APK jniLibs"
            )
            recordCallStart(callee, resolvedName, callType = 2, source = "BRILLIANT_OUT", rateNote = rateNote)
            return
        }

        var callId = UUID.randomUUID().toString()
        currentCallId = callId
        callConnected = false
        sawCallProgress = false
        acquireCallWakeLock()
        startForegroundService(inCall = true)
        _activeCall.value = ActiveVoipCall(
            callId = callId,
            number = callee,
            displayName = resolvedName,
            isIncoming = false,
            phase = VoipCallPhase.DIALING,
            rateNote = rateNote,
            statusNote = if (registered && isConnected()) {
                "Calling via Brilliant Out..."
            } else {
                "Reconnecting Brilliant signaling..."
            }
        )
        recordCallStart(callee, resolvedName, callType = 2, source = "BRILLIANT_OUT", rateNote = rateNote)

        scope.launch {
            if (!ensureEngineConnected("outgoing-dial")) {
                val cur = _activeCall.value
                if (cur?.callId == callId) {
                    _activeCall.value = cur.copy(
                        statusNote = "Signaling not connected yet. Check internet or tap Reconnect."
                    )
                }
                return@launch
            }

            if (_activeCall.value?.callId != callId) return@launch

            suspend fun sendInviteOnce(cid: String): Int {
                val latch = CountDownLatch(1)
                var res = -100
                inviteHandler.post {
                    try {
                        if (!isConnected()) {
                            res = -101
                        } else {
                            val prep = ProjectWrapper.prepareCall(cid, callee)
                            log("prepareCall($callee)=$prep")
                            if (prep >= 0) {
                                try {
                                    val tr = ProjectWrapper.trying(cid, AUDIO_CODECS, VIDEO_CODECS, localIp(), 2)
                                    log("trying=$tr")
                                } catch (e: Throwable) {
                                    log("trying error: ${e.message}")
                                }
                                res = ProjectWrapper.callVoip(callee, "audio", AUDIO_CODECS, 2, cid, localIp(), 0)
                                log("callVoip=$res")
                            } else {
                                res = prep
                            }
                        }
                    } catch (t: Throwable) {
                        log("callOut error: ${t.message}")
                    } finally {
                        latch.countDown()
                    }
                }
                try { latch.await(10, TimeUnit.SECONDS) } catch (_: Exception) {}
                return res
            }

            var res = sendInviteOnce(callId)
            val curAfterFirst = _activeCall.value
            if (curAfterFirst?.callId == callId && res == -101) {
                // Socket dropped right before invite; force clean restart and retry once
                _activeCall.value = curAfterFirst.copy(statusNote = "Reconnecting signaling...")
                if (ensureEngineConnected("dial-retry-not-connected", forceRestart = true) &&
                    _activeCall.value?.callId == callId
                ) {
                    res = sendInviteOnce(callId)
                }
            }

            // Watchdog: if still DIALING with zero progress after ~4s, verify socket liveness and recover once
            var retriedAfterDrop = false
            for (step in 0 until 16) {
                Thread.sleep(500L)
                val cur = _activeCall.value ?: return@launch
                if (cur.callId != callId) return@launch
                if (sawCallProgress || callConnected || cur.phase != VoipCallPhase.DIALING) {
                    return@launch
                }
                val deadOrStuck = !isConnected() || !registered || (step >= 7 && !verifyLivePong(timeoutMs = 1200L))
                if (!retriedAfterDrop && deadOrStuck) {
                    retriedAfterDrop = true
                    log("Dial watchdog: socket dead/stalled during dialing (step=$step), recovering...")
                    _activeCall.value = cur.copy(statusNote = "Connection dropped — reconnecting...")
                    inviteHandler.post {
                        try {
                            ProjectWrapper.hangupCall(callId)
                            if (!ProjectWrapper.isCallIdle()) ProjectWrapper.closeCall(callId)
                        } catch (_: Throwable) {}
                    }
                    if (ensureEngineConnected("dial-watchdog", forceRestart = true)) {
                        val activeNow = _activeCall.value ?: return@launch
                        if (activeNow.callId != callId) return@launch
                        val retryId = UUID.randomUUID().toString()
                        callId = retryId
                        currentCallId = retryId
                        _activeCall.value = activeNow.copy(
                            callId = retryId,
                            statusNote = "Retrying Brilliant Out call..."
                        )
                        sendInviteOnce(retryId)
                    }
                }
            }

            val finalCur = _activeCall.value
            if (finalCur?.callId == callId && finalCur.phase == VoipCallPhase.DIALING && !sawCallProgress) {
                if (!isConnected()) {
                    _activeCall.value = finalCur.copy(
                        statusNote = "Signaling disconnected. Tap Hangup and Reconnect."
                    )
                }
            }
        }
    }

    fun acceptIncoming() {
        val id = incomingCallId ?: currentCallId ?: return
        if (!jniLoaded) return
        currentCallId = id
        callConnected = true
        _activeCall.update { cur ->
            cur?.copy(
                phase = VoipCallPhase.ACTIVE,
                connectedAtMs = cur.connectedAtMs ?: System.currentTimeMillis(),
                statusNote = "Brilliant Out • HD Audio"
            )
        }
        dismissIncomingNotification()
        startForegroundService(inCall = true)
        inviteHandler.post {
            val res = try {
                ProjectWrapper.acceptCall(id, AUDIO_CODECS, VIDEO_CODECS, localIp(), 2)
            } catch (t: Throwable) {
                log("acceptCall error: ${t.message}")
                -1
            }
            log("acceptCall result=$res")
            audioCtrlHandler.post { restartAudioIfNeeded() }
        }
    }

    fun declineIncoming() {
        val id = incomingCallId ?: currentCallId
        incomingCallId = null
        currentCallId = null
        callConnected = false
        sawCallProgress = false
        _activeCall.value = null
        dismissIncomingNotification()
        releaseCallWakeLock()
        audioCtrlHandler.post { stopAudio() }
        if (id != null && jniLoaded) {
            inviteHandler.post {
                try {
                    val r = ProjectWrapper.declineCall(id)
                    val c = ProjectWrapper.closeCall(id)
                    log("declineCall=$r closeCall=$c idle=${ProjectWrapper.isCallIdle()}")
                } catch (_: Throwable) {}
            }
        }
        finalizeCallRecord(callType = 5)
    }

    fun hangup() {
        val active = _activeCall.value
        val id = currentCallId ?: incomingCallId
        callConnected = false
        sawCallProgress = false
        currentCallId = null
        incomingCallId = null
        muted = false
        _activeCall.value = null
        dismissIncomingNotification()
        releaseCallWakeLock()
        audioCtrlHandler.post { stopAudio() }
        if (id != null && jniLoaded) {
            inviteHandler.post {
                try {
                    val r = ProjectWrapper.hangupCall(id)
                    val c = ProjectWrapper.closeCall(id)
                    log("hangupCall=$r closeCall=$c idle=${ProjectWrapper.isCallIdle()}")
                } catch (_: Throwable) {}
            }
        }
        val wasConnected = active?.connectedAtMs != null
        val durationSec = if (wasConnected && active?.connectedAtMs != null) {
            ((System.currentTimeMillis() - active.connectedAtMs) / 1000L).coerceAtLeast(1L)
        } else {
            0L
        }
        val finalType = when {
            active?.isIncoming == true && !wasConnected -> 3
            active?.isIncoming == true -> 1
            else -> 2
        }
        finalizeCallRecord(callType = finalType, durationSec = durationSec)
    }

    fun toggleMute() {
        val next = !muted
        muted = next
        _activeCall.update { it?.copy(isMuted = next) }
    }

    fun toggleSpeaker() {
        val next = !(_activeCall.value?.isSpeakerOn ?: false)
        _activeCall.update { it?.copy(isSpeakerOn = next) }
        audioCtrlHandler.post {
            setSpeaker(next)
        }
    }

    fun toggleHold() {
        val id = currentCallId ?: return
        val nextHold = !(_activeCall.value?.isOnHold ?: false)
        _activeCall.update {
            it?.copy(
                isOnHold = nextHold,
                statusNote = if (nextHold) "Call on hold" else "Brilliant Out • HD Audio"
            )
        }
        if (jniLoaded) {
            inviteHandler.post {
                try {
                    ProjectWrapper.holdCall(id, nextHold)
                } catch (_: Throwable) {}
            }
        }
    }

    fun sendDtmf(digit: String) {
        val id = currentCallId ?: return
        if (jniLoaded) {
            inviteHandler.post {
                try {
                    ProjectWrapper.sendDtmf(id, digit)
                } catch (_: Throwable) {}
            }
        }
    }

    @Suppress("DEPRECATION")
    fun setSpeaker(on: Boolean) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val targetType = if (on) {
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    } else {
                        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    val targetDev = am.availableCommunicationDevices.firstOrNull { it.type == targetType }
                    if (targetDev != null) {
                        am.setCommunicationDevice(targetDev)
                    } else if (!on) {
                        am.clearCommunicationDevice()
                    } else {
                        am.isSpeakerphoneOn = true
                    }
                } else {
                    am.isSpeakerphoneOn = on
                }
            }
            if (jniLoaded) ProjectWrapper.setSpeakerphoneOn(on)
            try {
                player?.setVolume(if (on) 0.55f else 1.0f)
            } catch (_: Throwable) {}
        } catch (t: Throwable) {
            log("speaker failed: ${t.message}")
        }
    }

    private fun updateAudioDiag(diag: String) {
        _activeCall.update { it?.copy(audioDiagnostic = diag) }
    }

    @Suppress("DEPRECATION")
    @Synchronized
    private fun restartAudioIfNeeded() {
        val currentRate = try {
            ProjectWrapper.getAudioRate().takeIf { it > 0 } ?: 8000
        } catch (_: Throwable) {
            8000
        }
        if (!audioRunning) {
            startAudio()
        } else if (currentRate != startedAudioRate || (txFramesCount == 0L && rxFramesCount == 0L)) {
            log("Restarting audio on call connect (prevRate=$startedAudioRate newRate=$currentRate tx=$txFramesCount rx=$rxFramesCount)")
            stopAudio()
            startAudio()
        }
    }

    @Suppress("DEPRECATION")
    @Synchronized
    private fun startAudio() {
        if (audioRunning || !jniLoaded) return

        val hasMic = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            log("Audio error: RECORD_AUDIO permission missing")
            updateAudioDiag("Microphone permission missing!")
        }

        val rate = try {
            ProjectWrapper.getAudioRate().takeIf { it > 0 } ?: 8000
        } catch (_: Throwable) {
            8000
        }
        startedAudioRate = rate
        txFramesCount = 0L
        rxFramesCount = 0L
        val frame = (rate * 20 / 1000) * 2
        log("Audio init rate=$rate frame=$frame micPerm=$hasMic")

        initAudioResult = try {
            ProjectWrapper.initAudioProcess(frame, 0).also {
                log("initAudioProcess($frame, 0)=$it")
            }
        } catch (e: Throwable) {
            log("initAudioProcess error: ${e.message}")
            -99
        }
        updateAudioDiag("Audio ${rate}Hz aec=$initAudioResult mic=${if (hasMic) "OK" else "NO"}")

        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        .build()
                    audioFocusRequest = req
                    am.requestAudioFocus(req)
                } else {
                    am.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                }
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                val speakerOn = _activeCall.value?.isSpeakerOn ?: false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val targetType = if (speakerOn) {
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    } else {
                        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    val targetDev = am.availableCommunicationDevices.firstOrNull { it.type == targetType }
                    if (targetDev != null) {
                        am.setCommunicationDevice(targetDev)
                    } else if (speakerOn) {
                        am.isSpeakerphoneOn = true
                    }
                } else {
                    am.isSpeakerphoneOn = speakerOn
                }
                if (speakerOn) {
                    ProjectWrapper.setSpeakerphoneOn(true)
                }
            } catch (t: Throwable) {
                log("AudioManager setup warning: ${t.message}")
            }
        }

        audioRunning = true

        recThread = Thread({
            try {
                Process.setThreadPriority(-19)
            } catch (_: Throwable) {}
            var localRec: AudioRecord? = null
            var aec: AcousticEchoCanceler? = null
            var ns: NoiseSuppressor? = null
            micReadStatus = "OK"
            try {
                val min = AudioRecord.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                // Match ZangiProxyAudioProducer: use minimum capture buffer to keep AEC delay tight
                val bufSize = maxOf(min, frame)
                val rec = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
                localRec = rec
                recorder = rec
                if (rec.state != AudioRecord.STATE_INITIALIZED) {
                    micReadStatus = "Init(${rec.state})"
                    log("AudioRecord init failed state=${rec.state}")
                    updateAudioDiag("Mic init failed (${rec.state})")
                    return@Thread
                }
                try {
                    if (AcousticEchoCanceler.isAvailable()) {
                        aec = AcousticEchoCanceler.create(rec.audioSessionId)?.apply {
                            enabled = true
                        }
                    }
                } catch (_: Throwable) {}
                try {
                    if (NoiseSuppressor.isAvailable()) {
                        ns = NoiseSuppressor.create(rec.audioSessionId)?.apply {
                            enabled = true
                        }
                    }
                } catch (_: Throwable) {}
                rec.startRecording()
                log("Recorder started rate=$rate min=$min buf=$bufSize aec=${aec?.enabled} ns=${ns?.enabled}")
                val buf = ByteArray(frame)
                val silent = ByteArray(frame)
                while (audioRunning && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    val n = rec.read(buf, 0, frame)
                    if (n > 0) {
                        if (callConnected) {
                            ProjectWrapper.sendAudio(if (muted) silent else buf, n)
                            txFramesCount++
                            if (txFramesCount == 1L) log("TX audio flowing (${n}B)")
                        }
                    } else if (n < 0) {
                        micReadStatus = "Read($n)"
                        Thread.sleep(5)
                    }
                }
            } catch (t: Throwable) {
                log("Recorder stopped: ${t.message}")
                updateAudioDiag("Mic error: ${t.message}")
            } finally {
                try { aec?.release() } catch (_: Throwable) {}
                try { ns?.release() } catch (_: Throwable) {}
                try { localRec?.stop(); localRec?.release() } catch (_: Throwable) {}
                if (recorder === localRec) recorder = null
            }
        }, "AudioRecorderThread").apply { start() }

        playThread = Thread({
            try {
                Process.setThreadPriority(-19)
            } catch (_: Throwable) {}
            var localTrk: AudioTrack? = null
            try {
                val min = AudioTrack.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                // Match ZangiProxyAudioConsumer: ((rate * 20) / 1000) << 2 == frame * 2
                val bufSize = maxOf(min, frame * 2)
                val trk = AudioTrack(
                    AudioManager.STREAM_VOICE_CALL,
                    rate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize,
                    AudioTrack.MODE_STREAM
                )
                localTrk = trk
                player = trk
                if (trk.state != AudioTrack.STATE_INITIALIZED) {
                    log("AudioTrack init failed state=${trk.state}")
                    updateAudioDiag("Speaker init failed (${trk.state})")
                    return@Thread
                }
                if (_activeCall.value?.isSpeakerOn == true) {
                    try { trk.setVolume(0.55f) } catch (_: Throwable) {}
                }
                log("Player prepared rate=$rate min=$min buf=$bufSize")
                val buf = ByteArray(frame)
                var baseMs = SystemClock.elapsedRealtime()
                var frameIndex = 0L
                while (audioRunning) {
                    val n = if (callConnected) ProjectWrapper.getAudio(buf, frame) else 0
                    if (n == -987) {
                        log("Player stopped by native sentinel (-987)")
                        break
                    }
                    if (n > 0) {
                        if (trk.playState != AudioTrack.PLAYSTATE_PLAYING) {
                            trk.play()
                        }
                        val written = trk.write(buf, 0, minOf(n, frame))
                        if (written < 0) {
                            log("AudioTrack write error=$written")
                        }
                        rxFramesCount++
                        if (rxFramesCount == 1L) {
                            log("RX audio flowing (${n}B)")
                        }
                        val elapsed = (SystemClock.elapsedRealtime() - baseMs) - (20L * frameIndex)
                        if (elapsed < 0L || elapsed > 200L) {
                            baseMs = SystemClock.elapsedRealtime()
                            frameIndex = 0L
                        } else {
                            val waitMs = 20L - elapsed - 8L
                            if (waitMs > 0L) {
                                Thread.sleep(waitMs)
                            }
                            frameIndex++
                        }
                    } else {
                        Thread.sleep(20L)
                        baseMs = SystemClock.elapsedRealtime()
                        frameIndex = 0L
                    }
                }
            } catch (t: Throwable) {
                log("Player stopped: ${t.message}")
                updateAudioDiag("Speaker error: ${t.message}")
            } finally {
                try { localTrk?.stop(); localTrk?.release() } catch (_: Throwable) {}
                if (player === localTrk) player = null
            }
        }, "AudioConsumerThread").apply { start() }
    }

    @Suppress("DEPRECATION")
    @Synchronized
    private fun stopAudio() {
        if (!audioRunning) return
        audioRunning = false
        val rt = recThread
        val pt = playThread
        recThread = null
        playThread = null
        try { rt?.join(350L) } catch (_: Throwable) {}
        try { pt?.join(350L) } catch (_: Throwable) {}
        try { if (jniLoaded) ProjectWrapper.destroyAudioProcess() } catch (_: Throwable) {}
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                } else {
                    am.abandonAudioFocus(null)
                }
                am.isMicrophoneMute = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                } else {
                    am.isSpeakerphoneOn = false
                }
                am.mode = AudioManager.MODE_NORMAL
            } catch (_: Throwable) {}
        }
        audioFocusRequest = null
    }

    private fun dismissIncomingNotification() {
        try {
            ctx.startService(
                Intent(ctx, BrilliantService::class.java).apply {
                    action = BrilliantService.ACTION_DISMISS_INCOMING
                }
            )
        } catch (_: Throwable) {}
    }

    private fun recordCallStart(
        number: String,
        displayName: String?,
        callType: Int,
        source: String,
        rateNote: String? = null
    ) {
        scope.launch {
            currentLogId = db.callLogDao().insert(
                BrilliantCallLogEntity(
                    number = number,
                    displayName = displayName,
                    callType = callType,
                    timestamp = System.currentTimeMillis(),
                    durationSec = 0L,
                    source = source,
                    rateNote = rateNote
                )
            )
        }
    }

    private fun finalizeCallRecord(callType: Int, durationSec: Long = 0L) {
        val logId = currentLogId ?: return
        currentLogId = null
        scope.launch {
            db.callLogDao().updateCallOutcome(logId, durationSec, callType)
        }
    }

    private fun endCallWithOptionalBanner(
        finalType: Int,
        durationSec: Long,
        failureBanner: String? = null
    ) {
        val closingId = currentCallId ?: incomingCallId
        finalizeCallRecord(finalType, durationSec)
        callConnected = false
        sawCallProgress = false
        audioCtrlHandler.post { stopAudio() }
        releaseCallWakeLock()
        dismissIncomingNotification()
        currentCallId = null
        incomingCallId = null
        muted = false
        if (closingId != null && jniLoaded) {
            inviteHandler.post {
                try {
                    ProjectWrapper.closeCall(closingId)
                } catch (_: Throwable) {}
            }
        }
        val current = _activeCall.value
        if (failureBanner != null && current != null) {
            val endedCall = current.copy(
                phase = VoipCallPhase.ENDED,
                statusNote = failureBanner
            )
            _activeCall.value = endedCall
            val endedId = endedCall.callId
            scope.launch {
                Thread.sleep(2400L)
                if (_activeCall.value?.callId == endedId && _activeCall.value?.phase == VoipCallPhase.ENDED) {
                    _activeCall.value = null
                }
            }
        } else {
            _activeCall.value = null
        }
    }

    override fun onEvent(e: RtmpEvent?) {
        if (e == null) return
        lastRxEventMs = System.currentTimeMillis()
        awaitingPong = false
        val t = e.eventType
        if (t != SignalingEventType.event_pong && t != SignalingEventType.event_ping) {
            lastEventName = t.name
            log("Event: $t num=${e.callNumber} reason=${e.reason}")
        }

        when (t) {
            SignalingEventType.event_connected,
            SignalingEventType.status_event_tcpconnected -> {
                if (!registered && started) {
                    _engineState.value = _engineState.value.copy(
                        registrationState = EngineRegistrationState.CONNECTING,
                        statusMessage = "Connected — registering..."
                    )
                }
            }
            SignalingEventType.event_disconnected,
            SignalingEventType.status_event_tcpdisconnected,
            SignalingEventType.reg_event_type_unregistration_success -> {
                registered = false
                _engineState.value = _engineState.value.copy(
                    registrationState = EngineRegistrationState.CONNECTING,
                    statusMessage = "Connection dropped — reconnecting..."
                )
                if (_activeCall.value == null && prefs.reload().isLoggedIn) {
                    scheduleReconnect("event-$t", forceRestart = t == SignalingEventType.status_event_tcpdisconnected)
                }
            }
            SignalingEventType.reg_event_type_registration_success -> {
                lastWorkingAttempt = attempt
                registered = true
                _engineState.value = _engineState.value.copy(
                    registrationState = EngineRegistrationState.REGISTERED,
                    statusMessage = "Online & ready for Brilliant Out calls"
                )
                inviteHandler.post {
                    try {
                        ProjectWrapper.setAppState(true)
                        ProjectWrapper.onNetChange(1)
                    } catch (_: Throwable) {}
                }
            }
            SignalingEventType.reg_event_type_registration_failure -> {
                registered = false
                _engineState.value = _engineState.value.copy(
                    registrationState = EngineRegistrationState.FAILED,
                    statusMessage = "Registration failed (reason=${e.reason}) — retrying..."
                )
                if (attempt < 3) {
                    scope.launch { startEngine(forceRetryVariant = true) }
                } else {
                    // Reset back to last working variant so keepalive can cleanly re-register
                    attempt = lastWorkingAttempt
                }
            }
            SignalingEventType.call_event_type_incoming,
            SignalingEventType.call_event_type_incoming_second -> {
                val iid = e.incomingCallId?.takeIf { it.isNotBlank() }
                    ?: e.callId?.takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString()
                if (_activeCall.value?.callId == iid) {
                    return
                }
                val num = BrilliantApiClient.normalizeBdNumber(e.callNumber)
                val resolvedName = contactResolver?.invoke(num) ?: e.displayName?.takeIf { it.isNotBlank() }
                incomingCallId = iid
                currentCallId = iid
                callConnected = false
                sawCallProgress = true
                acquireCallWakeLock()
                _activeCall.value = ActiveVoipCall(
                    callId = iid,
                    number = num,
                    displayName = resolvedName,
                    isIncoming = true,
                    phase = VoipCallPhase.INCOMING,
                    statusNote = "Incoming Brilliant Out call"
                )
                recordCallStart(num, resolvedName, callType = 1, source = "BRILLIANT_IN")
                inviteHandler.post {
                    try {
                        ProjectWrapper.trying(iid, AUDIO_CODECS, VIDEO_CODECS, localIp(), 2)
                    } catch (_: Throwable) {}
                }
                try {
                    val svc = Intent(ctx, BrilliantService::class.java).apply {
                        action = BrilliantService.ACTION_SHOW_INCOMING
                        putExtra(BrilliantService.EXTRA_CALLER_NAME, resolvedName.orEmpty())
                        putExtra(BrilliantService.EXTRA_CALLER_NUMBER, BrilliantApiClient.formatDisplayNumber(num))
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        ctx.startForegroundService(svc)
                    } else {
                        ctx.startService(svc)
                    }
                } catch (t: Throwable) {
                    log("Incoming FGS error: ${t.message}")
                }
                try {
                    val launch = Intent(ctx, MainActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                        )
                        putExtra("open_incall", true)
                    }
                    ctx.startActivity(launch)
                } catch (t: Throwable) {
                    log("Incoming launch UI fallback to notification: ${t.message}")
                }
            }
            SignalingEventType.status_event_call_prepared,
            SignalingEventType.call_event_type_inprogress,
            SignalingEventType.call_event_type_media -> {
                sawCallProgress = true
                val cur = _activeCall.value
                if (cur != null && cur.phase == VoipCallPhase.DIALING) {
                    _activeCall.value = cur.copy(statusNote = "Connecting call...")
                }
            }
            SignalingEventType.call_event_type_ringing,
            SignalingEventType.call_event_type_ringing_wm,
            SignalingEventType.call_event_result_ringing -> {
                sawCallProgress = true
                val cur = _activeCall.value
                if (cur != null && cur.phase != VoipCallPhase.ACTIVE) {
                    _activeCall.value = cur.copy(
                        phase = VoipCallPhase.RINGING,
                        statusNote = "Ringing..."
                    )
                }
            }
            SignalingEventType.call_event_type_accepted,
            SignalingEventType.call_event_type_connected -> {
                sawCallProgress = true
                callConnected = true
                _activeCall.update { cur ->
                    cur?.copy(
                        phase = VoipCallPhase.ACTIVE,
                        connectedAtMs = cur.connectedAtMs ?: System.currentTimeMillis(),
                        statusNote = "Brilliant Out • HD Audio"
                    )
                }
                startForegroundService(inCall = true)
                audioCtrlHandler.post { restartAudioIfNeeded() }
            }
            SignalingEventType.status_event_audio,
            SignalingEventType.call_event_result_accept -> {
                sawCallProgress = true
                if (callConnected) {
                    audioCtrlHandler.post { restartAudioIfNeeded() }
                }
            }
            SignalingEventType.status_event_noaudio -> {
                log("Warning: native engine reported status_event_noaudio")
            }
            SignalingEventType.call_event_type_notenoughcredit,
            SignalingEventType.call_event_type_busy_here,
            SignalingEventType.call_event_type_busy_here_2,
            SignalingEventType.call_event_type_requesttimeout,
            SignalingEventType.call_event_type_temporarily_unavailable,
            SignalingEventType.call_event_type_not_found,
            SignalingEventType.call_event_type_service_unavailable,
            SignalingEventType.call_event_type_forbidden,
            SignalingEventType.call_event_type_incompleteaddress,
            SignalingEventType.call_event_type_nosuchcall,
            SignalingEventType.call_event_type_not_acceptable_here,
            SignalingEventType.call_event_type_request_terminated,
            SignalingEventType.call_event_type_calllimitreached,
            SignalingEventType.call_event_type_faild,
            SignalingEventType.status_event_type_callfailed,
            SignalingEventType.status_event_type_acceptfailed,
            SignalingEventType.rtmp_call_event_type_request_terminated,
            SignalingEventType.rtmp_call_event_type_internal_server_error -> {
                val prev = _activeCall.value
                val wasConnected = prev?.connectedAtMs != null
                val duration = if (wasConnected && prev?.connectedAtMs != null) {
                    ((System.currentTimeMillis() - prev.connectedAtMs) / 1000L).coerceAtLeast(1L)
                } else 0L
                val finalType = if (prev?.isIncoming == true) (if (wasConnected) 1 else 3) else 2
                val banner = when (t) {
                    SignalingEventType.call_event_type_notenoughcredit -> "Insufficient Brilliant balance"
                    SignalingEventType.call_event_type_busy_here,
                    SignalingEventType.call_event_type_busy_here_2 -> "User busy"
                    SignalingEventType.call_event_type_requesttimeout -> "No answer / timeout"
                    SignalingEventType.call_event_type_temporarily_unavailable,
                    SignalingEventType.call_event_type_not_found -> "Number unreachable"
                    SignalingEventType.call_event_type_service_unavailable -> "Service unavailable"
                    SignalingEventType.call_event_type_forbidden -> "Call forbidden"
                    else -> "Call failed (${e.reason})"
                }
                endCallWithOptionalBanner(finalType, duration, banner)
            }
            SignalingEventType.call_event_type_closed,
            SignalingEventType.call_event_type_decline,
            SignalingEventType.call_event_type_canceled,
            SignalingEventType.call_event_end,
            SignalingEventType.call_event_type_missedcall -> {
                val prev = _activeCall.value
                val wasConnected = prev?.connectedAtMs != null
                val duration = if (wasConnected && prev?.connectedAtMs != null) {
                    ((System.currentTimeMillis() - prev.connectedAtMs) / 1000L).coerceAtLeast(1L)
                } else 0L
                val finalType = when {
                    t == SignalingEventType.call_event_type_missedcall -> 3
                    prev?.isIncoming == true && !wasConnected -> 3
                    prev?.isIncoming == true -> 1
                    else -> 2
                }
                endCallWithOptionalBanner(finalType, duration, null)
            }
            else -> Unit
        }
    }

    override fun onChat(e: MessageEvent?) {
        // Messaging intentionally excluded to keep app lightweight.
    }

    override fun onService(a: String?, b: String?) {
        if (a.isNullOrBlank()) return
        if (!a.startsWith("statistics")) {
            lastRxEventMs = System.currentTimeMillis()
            log("Service: $a${if (b.isNullOrBlank()) "" else " ($b)"}")
        }
        if (a == "socketEventHandler" && !isConnected() && prefs.reload().isLoggedIn) {
            registered = false
            awaitingPong = false
            _engineState.value = _engineState.value.copy(
                registrationState = EngineRegistrationState.CONNECTING,
                statusMessage = "Socket reset — reconnecting..."
            )
            if (_activeCall.value == null) {
                scheduleReconnect("socketEvent=$b", forceRestart = true)
            }
        }
    }
}
