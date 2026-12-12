package com.example.telecom

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import com.example.MainActivity
import com.example.brilliant.BrilliantEngineManager

class BrilliantConnectionService : ConnectionService() {

    companion object {
        private const val ACCOUNT_ID = "brilliant-out-voip"

        fun phoneAccountHandle(context: Context): PhoneAccountHandle {
            return PhoneAccountHandle(
                ComponentName(context, BrilliantConnectionService::class.java),
                ACCOUNT_ID
            )
        }

        fun registerSelfManagedAccount(context: Context, brilliantNumber: String?) {
            try {
                val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return
                val handle = phoneAccountHandle(context)
                val uriNumber = brilliantNumber?.takeIf { it.isNotBlank() } ?: "8801700000000"
                val capabilities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    PhoneAccount.CAPABILITY_SELF_MANAGED
                } else {
                    PhoneAccount.CAPABILITY_CALL_PROVIDER
                }
                val account = PhoneAccount.builder(handle, "Brilliant Out")
                    .setCapabilities(capabilities)
                    .setSupportedUriSchemes(listOf("tel", "sip"))
                    .setAddress(Uri.fromParts("tel", uriNumber, null))
                    .setSubscriptionAddress(Uri.fromParts("tel", uriNumber, null))
                    .build()
                tm.registerPhoneAccount(account)
            } catch (_: Throwable) {
                // Device OEM may restrict PhoneAccount registration; in-app SIM picker remains unaffected.
            }
        }
    }

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        val addr = request?.address
        val number = addr?.schemeSpecificPart.orEmpty()
        if (number.isNotBlank()) {
            BrilliantEngineManager.get(this).placeBrilliantOutCall(number, null)
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("open_incall", true)
            }
            startActivity(intent)
        }
        return object : Connection() {}.apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                connectionProperties = Connection.PROPERTY_SELF_MANAGED
            }
            audioModeIsVoip = true
            setAddress(addr, TelecomManager.PRESENTATION_ALLOWED)
            setInitialized()
            setDialing()
        }
    }

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection {
        return object : Connection() {}.apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                connectionProperties = Connection.PROPERTY_SELF_MANAGED
            }
            audioModeIsVoip = true
            setRinging()
        }
    }
}
