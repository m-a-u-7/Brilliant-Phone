package com.example.brilliant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.example.MainActivity

class BrilliantService : Service() {

    companion object {
        const val CHANNEL_STATUS = "brilliant_status"
        const val CHANNEL_INCOMING = "brilliant_incoming_call"
        const val NOTIF_STATUS_ID = 1001
        const val NOTIF_INCOMING_ID = 1002

        const val ACTION_START_ONLINE = "com.example.brilliant.START_ONLINE"
        const val ACTION_START_IN_CALL = "com.example.brilliant.START_IN_CALL"
        const val ACTION_SHOW_INCOMING = "com.example.brilliant.SHOW_INCOMING"
        const val ACTION_DISMISS_INCOMING = "com.example.brilliant.DISMISS_INCOMING"
        const val ACTION_ACCEPT_CALL = "com.example.brilliant.ACCEPT_CALL"
        const val ACTION_DECLINE_CALL = "com.example.brilliant.DECLINE_CALL"
        const val EXTRA_CALLER_NAME = "caller_name"
        const val EXTRA_CALLER_NUMBER = "caller_number"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels()
        when (intent?.action) {
            ACTION_ACCEPT_CALL -> {
                dismissIncomingNotification()
                startOnlineForeground(inCall = true)
                BrilliantEngineManager.get(this).acceptIncoming()
                launchInCallActivity()
            }
            ACTION_DECLINE_CALL -> {
                dismissIncomingNotification()
                BrilliantEngineManager.get(this).declineIncoming()
                startOnlineForeground(inCall = false)
            }
            ACTION_DISMISS_INCOMING -> {
                dismissIncomingNotification()
                if (!BrilliantEngineManager.get(this).callConnected) {
                    startOnlineForeground(inCall = false)
                }
            }
            ACTION_SHOW_INCOMING -> {
                startOnlineForeground(inCall = false)
                val callerName = intent.getStringExtra(EXTRA_CALLER_NAME).orEmpty()
                val callerNumber = intent.getStringExtra(EXTRA_CALLER_NUMBER).orEmpty()
                showIncomingCallNotification(callerName, callerNumber)
                launchInCallActivity()
            }
            ACTION_START_IN_CALL -> {
                startOnlineForeground(inCall = true)
            }
            else -> {
                startOnlineForeground(inCall = false)
            }
        }
        return START_STICKY
    }

    private fun launchInCallActivity() {
        try {
            val launch = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
                putExtra("open_incall", true)
            }
            startActivity(launch)
        } catch (_: Throwable) {
            // Background activity launch may be restricted; fullScreenIntent CallStyle notification handles display
        }
    }

    private fun startOnlineForeground(inCall: Boolean) {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (inCall) putExtra("open_incall", true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setContentTitle(if (inCall) "Brilliant Out Call Active" else "Brilliant Out Ready")
            .setContentText(
                if (inCall) "Active VoIP call in progress"
                else "Connected for incoming & outgoing VoIP calls"
            )
            .setSmallIcon(android.R.drawable.sym_call_outgoing)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val fgsType = if (inCall && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMic) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
            }
            try {
                startForeground(NOTIF_STATUS_ID, notification, fgsType)
            } catch (_: SecurityException) {
                try {
                    startForeground(
                        NOTIF_STATUS_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                    )
                } catch (_: SecurityException) {
                    startForeground(NOTIF_STATUS_ID, notification)
                }
            }
        } else {
            startForeground(NOTIF_STATUS_ID, notification)
        }
    }

    private fun showIncomingCallNotification(callerName: String, callerNumber: String) {
        val displayTitle = callerName.ifBlank { callerNumber.ifBlank { "Brilliant Call" } }
        val displaySub = if (callerName.isNotBlank() && callerNumber.isNotBlank()) {
            "$callerNumber • Brilliant Out"
        } else {
            "Incoming Brilliant Out call"
        }

        val fullScreenIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
                putExtra("open_incall", true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val acceptIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, BrilliantService::class.java).apply { action = ACTION_ACCEPT_CALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val declineIntent = PendingIntent.getService(
            this,
            12,
            Intent(this, BrilliantService::class.java).apply { action = ACTION_DECLINE_CALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerPerson = Person.Builder()
            .setName(displayTitle)
            .setImportant(true)
            .build()

        val notification = NotificationCompat.Builder(this, CHANNEL_INCOMING)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(displayTitle)
            .setContentText(displaySub)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenIntent)
            .setFullScreenIntent(fullScreenIntent, true)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(
                    callerPerson,
                    declineIntent,
                    acceptIntent
                )
            )
            .build().apply {
                flags = flags or Notification.FLAG_INSISTENT
            }

        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_INCOMING_ID, notification)
    }

    private fun dismissIncomingNotification() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_INCOMING_ID)
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val statusChannel = NotificationChannel(
                CHANNEL_STATUS,
                "Brilliant VoIP Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Brilliant Out VoIP active for incoming calls"
            }
            nm.createNotificationChannel(statusChannel)

            val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val incomingChannel = NotificationChannel(
                CHANNEL_INCOMING,
                "Incoming Brilliant Calls",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for incoming Brilliant Connect calls"
                setSound(
                    ringtoneUri,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(incomingChannel)
        }
    }
}
