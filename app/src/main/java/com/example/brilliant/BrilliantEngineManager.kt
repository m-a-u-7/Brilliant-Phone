package com.example.brilliant

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.beint.project.core.MessageEvent
import com.beint.project.core.RtmpEvent
import com.beint.project.core.SignalingEventType
import com.beint.project.core.wrapper.ProjectWrapper
import com.beint.project.core.wrapper.ProxyVideoConsumerCallback
import com.beint.project.core.wrapper.UrlConfig
import com.example.data.local.BrilliantCallLogEntity
import com.example.data.local.PhoneDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val statusNote: String = ""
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
            "nba.zangi.com", "nba.zangi.com", "nba.zangi.com",
            "nba.zangi.com", "zvx2.zangi.com", "zvx2.zangi.com"
        )
        private val PORTS = intArrayOf(5223, 443, 5223, 5223, 5223, 443)
        private val UVAR = intArrayOf(0, 0, 1, 2, 0, 0)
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
    private var contactResolver: ((String) -> String?)? = null

    @Volatile private var audioRunning = false
    @Volatile private var muted = false
    private var recThread: Thread? = null
    private var playThread: Thread? = null
    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null
    private var pingThreadStarted = false

    private val inviteHandler: Handler by lazy {
        HandlerThread("InviteHandlerThread").apply { start() }.let { Handler(it.looper) }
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
    fun startEngine(forceRetryVariant: Boolean = false): Int {
        val account = prefs.reload()
        if (!account.isLoggedIn) {
            _engineState.value = _engineState.value.copy(
                registrationState = EngineRegistrationState.IDLE,
                statusMessage = "Sign in to Brilliant Connect first"
            )
            return -1
        }
        if (!loadJni()) return -100
        if (!forceRetryVariant && started && isConnected() && registered) {
            return 0
        }
        if (forceRetryVariant) {
            attempt = (attempt + 1) % HOSTS.size
            try { ProjectWrapper.stop() } catch (_: Throwable) {}
            started = false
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
        attempt = 0
        _engineState.value = _engineState.value.copy(
            registrationState = EngineRegistrationState.IDLE,
            statusMessage = "Engine stopped"
        )
    }

    private fun startForegroundService() {
        try {
            val svc = Intent(ctx, BrilliantService::class.java).apply {
                action = BrilliantService.ACTION_START_ONLINE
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
                    Thread.sleep(30_000L)
                    if (started && jniLoaded) {
                        ProjectWrapper.sendPing()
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

        val callId = UUID.randomUUID().toString()
        currentCallId = callId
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
                "Connecting to Brilliant signaling..."
            }
        )
        recordCallStart(callee, resolvedName, callType = 2, source = "BRILLIANT_OUT", rateNote = rateNote)

        scope.launch {
            if (!registered || !isConnected()) {
                startEngine()
                // Wait up to 6 seconds for signaling registration to complete
                for (i in 0 until 24) {
                    if (registered && isConnected()) break
                    if (_activeCall.value?.callId != callId) return@launch
                    Thread.sleep(250L)
                }
            }

            if (_activeCall.value?.callId != callId) return@launch

            val latch = CountDownLatch(1)
            var res = -100
            inviteHandler.post {
                try {
                    if (!isConnected()) {
                        res = -101
                    } else {
                        val prep = ProjectWrapper.prepareCall(callId, callee)
                        log("prepareCall($callee)=$prep")
                        if (prep >= 0) {
                            try {
                                val tr = ProjectWrapper.trying(callId, AUDIO_CODECS, VIDEO_CODECS, localIp(), 2)
                                log("trying=$tr")
                            } catch (e: Throwable) {
                                log("trying error: ${e.message}")
                            }
                            res = ProjectWrapper.callVoip(callee, "audio", AUDIO_CODECS, 2, callId, localIp(), 0)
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
            if (res == -101 && _activeCall.value?.callId == callId) {
                _activeCall.value = _activeCall.value?.copy(
                    statusNote = "Signaling not connected yet. Try Engine Reconnect."
                )
            } else if (_activeCall.value?.callId == callId) {
                _activeCall.value = _activeCall.value?.copy(
                    statusNote = "Calling via Brilliant Out..."
                )
            }
        }
    }

    fun acceptIncoming() {
        val id = incomingCallId ?: currentCallId ?: return
        if (!jniLoaded) return
        val latch = CountDownLatch(1)
        var res = -1
        inviteHandler.post {
            try {
                res = ProjectWrapper.acceptCall(id, AUDIO_CODECS, VIDEO_CODECS, localIp(), 2)
            } catch (t: Throwable) {
                log("acceptCall error: ${t.message}")
            } finally {
                latch.countDown()
            }
        }
        try { latch.await(5, TimeUnit.SECONDS) } catch (_: Exception) {}
        log("acceptCall result=$res")
        currentCallId = id
        callConnected = true
        _activeCall.value = _activeCall.value?.copy(
            phase = VoipCallPhase.ACTIVE,
            connectedAtMs = System.currentTimeMillis(),
            statusNote = "Brilliant Out • HD Audio"
        )
        dismissIncomingNotification()
        startAudio()
    }

    fun declineIncoming() {
        val id = incomingCallId ?: currentCallId
        dismissIncomingNotification()
        if (id != null && jniLoaded) {
            inviteHandler.post {
                try {
                    val r = ProjectWrapper.declineCall(id)
                    log("declineCall=$r")
                } catch (_: Throwable) {}
            }
        }
        finalizeCallRecord(callType = 5)
        incomingCallId = null
        currentCallId = null
        callConnected = false
        stopAudio()
        _activeCall.value = null
    }

    fun hangup() {
        val active = _activeCall.value
        val id = currentCallId ?: incomingCallId
        dismissIncomingNotification()
        stopAudio()
        if (id != null && jniLoaded) {
            inviteHandler.post {
                try {
                    val r = ProjectWrapper.hangupCall(id)
                    log("hangupCall=$r")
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
        callConnected = false
        currentCallId = null
        incomingCallId = null
        muted = false
        _activeCall.value = null
    }

    fun toggleMute() {
        muted = !muted
        _activeCall.value = _activeCall.value?.copy(isMuted = muted)
    }

    fun toggleSpeaker() {
        val next = !(_activeCall.value?.isSpeakerOn ?: false)
        setSpeaker(next)
        _activeCall.value = _activeCall.value?.copy(isSpeakerOn = next)
    }

    fun toggleHold() {
        val id = currentCallId ?: return
        val nextHold = !(_activeCall.value?.isOnHold ?: false)
        if (jniLoaded) {
            inviteHandler.post {
                try {
                    ProjectWrapper.holdCall(id, nextHold)
                } catch (_: Throwable) {}
            }
        }
        _activeCall.value = _activeCall.value?.copy(
            isOnHold = nextHold,
            statusNote = if (nextHold) "Call on hold" else "Brilliant Out • HD Audio"
        )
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

    fun setSpeaker(on: Boolean) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = on
            }
            if (jniLoaded) ProjectWrapper.setSpeakerphoneOn(on)
        } catch (t: Throwable) {
            log("speaker failed: ${t.message}")
        }
    }

    @Synchronized
    private fun startAudio() {
        if (audioRunning || !jniLoaded) return
        val rate = try {
            ProjectWrapper.getAudioRate().takeIf { it > 0 } ?: 16000
        } catch (_: Throwable) {
            16000
        }
        val frame = (rate * 20 / 1000) * 2
        log("Audio init rate=$rate frame=$frame")
        try { ProjectWrapper.initAudioProcess(frame, 0) } catch (_: Throwable) {}
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) am.mode = AudioManager.MODE_IN_COMMUNICATION
        audioRunning = true

        recThread = Thread({
            try {
                val min = AudioRecord.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(min, frame * 4)
                )
                recorder?.startRecording()
                val buf = ByteArray(frame)
                val silent = ByteArray(frame)
                while (audioRunning) {
                    val n = recorder?.read(buf, 0, frame) ?: -1
                    if (n > 0 && callConnected) {
                        ProjectWrapper.sendAudio(if (muted) silent else buf, n)
                    } else {
                        Thread.sleep(5)
                    }
                }
            } catch (t: Throwable) {
                log("Recorder stopped: ${t.message}")
            } finally {
                try { recorder?.stop(); recorder?.release() } catch (_: Throwable) {}
                recorder = null
            }
        }, "BrilliantRecorder").apply { start() }

        playThread = Thread({
            try {
                val min = AudioTrack.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                player = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(min, frame * 4))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                player?.play()
                val buf = ByteArray(frame)
                while (audioRunning) {
                    val n = if (callConnected) ProjectWrapper.getAudio(buf, frame) else 0
                    if (n > 0) {
                        player?.write(buf, 0, minOf(n, frame))
                    } else {
                        Thread.sleep(5)
                    }
                }
            } catch (t: Throwable) {
                log("Player stopped: ${t.message}")
            } finally {
                try { player?.stop(); player?.release() } catch (_: Throwable) {}
                player = null
            }
        }, "BrilliantPlayer").apply { start() }
    }

    @Synchronized
    private fun stopAudio() {
        if (!audioRunning) return
        audioRunning = false
        try { if (jniLoaded) ProjectWrapper.destroyAudioProcess() } catch (_: Throwable) {}
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
            am.mode = AudioManager.MODE_NORMAL
        }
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

    override fun onEvent(e: RtmpEvent?) {
        if (e == null) return
        val t = e.eventType
        log("Event: $t number=${e.callNumber} reason=${e.reason}")

        when (t) {
            SignalingEventType.reg_event_type_registration_success -> {
                attempt = 0
                registered = true
                _engineState.value = _engineState.value.copy(
                    registrationState = EngineRegistrationState.REGISTERED,
                    statusMessage = "Online & ready for Brilliant Out calls"
                )
            }
            SignalingEventType.reg_event_type_registration_failure -> {
                registered = false
                _engineState.value = _engineState.value.copy(
                    registrationState = EngineRegistrationState.FAILED,
                    statusMessage = "Registration failed (reason=${e.reason}) — tap Reconnect"
                )
                if (attempt == 0) {
                    scope.launch { startEngine(forceRetryVariant = true) }
                }
            }
            SignalingEventType.call_event_type_incoming,
            SignalingEventType.call_event_type_incoming_second -> {
                val iid = e.incomingCallId ?: e.callId ?: UUID.randomUUID().toString()
                val num = BrilliantApiClient.normalizeBdNumber(e.callNumber)
                val resolvedName = contactResolver?.invoke(num) ?: e.displayName?.takeIf { it.isNotBlank() }
                incomingCallId = iid
                currentCallId = iid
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
                } catch (_: Throwable) {}
            }
            SignalingEventType.call_event_type_ringing,
            SignalingEventType.call_event_type_ringing_wm -> {
                _activeCall.value = _activeCall.value?.copy(
                    phase = VoipCallPhase.RINGING,
                    statusNote = "Ringing..."
                )
            }
            SignalingEventType.call_event_type_accepted,
            SignalingEventType.call_event_type_connected -> {
                callConnected = true
                _activeCall.value = _activeCall.value?.copy(
                    phase = VoipCallPhase.ACTIVE,
                    connectedAtMs = _activeCall.value?.connectedAtMs ?: System.currentTimeMillis(),
                    statusNote = "Brilliant Out • HD Audio"
                )
                startAudio()
            }
            SignalingEventType.status_event_audio,
            SignalingEventType.call_event_result_accept -> {
                startAudio()
            }
            SignalingEventType.call_event_type_closed,
            SignalingEventType.call_event_type_decline,
            SignalingEventType.call_event_type_canceled,
            SignalingEventType.call_event_end,
            SignalingEventType.call_event_type_faild,
            SignalingEventType.call_event_type_notenoughcredit,
            SignalingEventType.call_event_type_busy_here,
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
                finalizeCallRecord(finalType, duration)
                callConnected = false
                stopAudio()
                dismissIncomingNotification()
                currentCallId = null
                incomingCallId = null
                _activeCall.value = null
            }
            else -> Unit
        }
    }

    override fun onChat(e: MessageEvent?) {
        // Messaging intentionally excluded to keep app lightweight.
    }

    override fun onService(a: String?, b: String?) {
        if (!a.isNullOrBlank()) log("Service: $a")
    }
}
