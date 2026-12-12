package com.example.telecom

import android.content.Intent
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import com.example.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SystemCallUiModel(
    val number: String,
    val displayName: String?,
    val state: Int,
    val isIncoming: Boolean,
    val connectedAtMs: Long?,
    val isMuted: Boolean,
    val isSpeakerOn: Boolean,
    val isOnHold: Boolean
)

class DialerInCallService : InCallService() {

    companion object {
        private var currentService: DialerInCallService? = null
        private var currentCall: Call? = null

        private val _systemCall = MutableStateFlow<SystemCallUiModel?>(null)
        val systemCall: StateFlow<SystemCallUiModel?> = _systemCall.asStateFlow()

        fun answer() {
            currentCall?.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY)
        }

        fun rejectOrHangup() {
            val call = currentCall ?: return
            val state = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                call.details.state
            } else {
                @Suppress("DEPRECATION")
                call.state
            }
            if (state == Call.STATE_RINGING) {
                call.reject(false, null)
            } else {
                call.disconnect()
            }
        }

        fun toggleMute() {
            val svc = currentService ?: return
            val next = !(_systemCall.value?.isMuted ?: false)
            _systemCall.update { it?.copy(isMuted = next) }
            svc.setMuted(next)
        }

        fun toggleSpeaker() {
            val svc = currentService ?: return
            val next = !(_systemCall.value?.isSpeakerOn ?: false)
            _systemCall.update { it?.copy(isSpeakerOn = next) }
            val route = if (next) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
            svc.setAudioRoute(route)
        }

        fun toggleHold() {
            val call = currentCall ?: return
            val onHold = _systemCall.value?.isOnHold ?: false
            if (onHold) call.unhold() else call.hold()
        }

        fun sendDtmf(digit: Char) {
            currentCall?.playDtmfTone(digit)
            currentCall?.stopDtmfTone()
        }
    }

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            publish(call, state)
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            val st = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) details.state else {
                @Suppress("DEPRECATION") call.state
            }
            publish(call, st)
        }
    }

    override fun onCreate() {
        super.onCreate()
        currentService = this
    }

    override fun onDestroy() {
        super.onDestroy()
        if (currentService === this) currentService = null
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        currentCall = call
        call.registerCallback(callback)
        val st = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) call.details.state else {
            @Suppress("DEPRECATION") call.state
        }
        publish(call, st)
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
                putExtra("open_incall", true)
            }
            startActivity(intent)
        } catch (_: Throwable) {}
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        call.unregisterCallback(callback)
        if (currentCall === call) {
            currentCall = null
            _systemCall.value = null
        }
    }

    private fun publish(call: Call, state: Int) {
        if (state == Call.STATE_DISCONNECTED) {
            _systemCall.value = null
            return
        }
        val number = call.details.handle?.schemeSpecificPart.orEmpty()
        val displayName = call.details.callerDisplayName?.takeIf { it.isNotBlank() }
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                call.details.contactDisplayName?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        _systemCall.update { existing ->
            val connectedAt = when {
                state == Call.STATE_ACTIVE -> existing?.connectedAtMs ?: System.currentTimeMillis()
                else -> existing?.connectedAtMs
            }
            SystemCallUiModel(
                number = number,
                displayName = displayName,
                state = state,
                isIncoming = state == Call.STATE_RINGING || (existing?.isIncoming == true),
                connectedAtMs = connectedAt,
                isMuted = existing?.isMuted ?: false,
                isSpeakerOn = existing?.isSpeakerOn ?: false,
                isOnHold = state == Call.STATE_HOLDING
            )
        }
    }
}
