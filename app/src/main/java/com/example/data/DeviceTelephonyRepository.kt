package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SimAccountOption(
    val id: String,
    val label: String,
    val carrierName: String,
    val slotIndex: Int,
    val handle: PhoneAccountHandle?
)

data class DeviceContact(
    val id: String,
    val name: String,
    val number: String,
    val normalizedKey: String,
    val isStarred: Boolean,
    val label: String = "Mobile",
    val isGoogleContact: Boolean = false,
    val accountName: String = ""
)

enum class CallSourceType {
    SIM_CALL,
    BRILLIANT_OUT,
    BRILLIANT_IN
}

enum class CallDirection {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED
}

data class UnifiedCallLogItem(
    val id: String,
    val number: String,
    val displayName: String?,
    val direction: CallDirection,
    val timestamp: Long,
    val durationSec: Long,
    val source: CallSourceType,
    val accountLabel: String,
    val rateNote: String? = null
)

class DeviceTelephonyRepository(private val context: Context) {

    fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun loadSimAccounts(): List<SimAccountOption> = withContext(Dispatchers.IO) {
        val result = mutableListOf<SimAccountOption>()
        if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) {
            return@withContext listOf(
                SimAccountOption(
                    id = "sim_default",
                    label = "Device SIM",
                    carrierName = "Cellular network",
                    slotIndex = 0,
                    handle = null
                )
            )
        }

        try {
            val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val subs = subManager?.activeSubscriptionInfoList.orEmpty()
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val handles = tm?.callCapablePhoneAccounts.orEmpty()

            if (subs.isNotEmpty()) {
                subs.sortedBy { it.simSlotIndex }.forEachIndexed { idx, sub ->
                    val slot = sub.simSlotIndex + 1
                    val carrier = sub.carrierName?.toString()?.takeIf { it.isNotBlank() }
                        ?: sub.displayName?.toString()?.takeIf { it.isNotBlank() }
                        ?: "Carrier"
                    val matchingHandle = handles.firstOrNull { h ->
                        h.id.contains(sub.subscriptionId.toString()) || h.id.contains(sub.iccId ?: "---")
                    } ?: handles.getOrNull(idx)

                    result.add(
                        SimAccountOption(
                            id = "sim_${sub.subscriptionId}",
                            label = "SIM $slot",
                            carrierName = carrier,
                            slotIndex = sub.simSlotIndex,
                            handle = matchingHandle
                        )
                    )
                }
            } else if (handles.isNotEmpty()) {
                handles.forEachIndexed { idx, handle ->
                    val acct = tm?.getPhoneAccount(handle)
                    val label = acct?.label?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${idx + 1}"
                    result.add(
                        SimAccountOption(
                            id = handle.id,
                            label = "SIM ${idx + 1}",
                            carrierName = label,
                            slotIndex = idx,
                            handle = handle
                        )
                    )
                }
            }
        } catch (_: Throwable) {}

        if (result.isEmpty()) {
            result.add(
                SimAccountOption(
                    id = "sim_1",
                    label = "SIM 1",
                    carrierName = "Mobile network",
                    slotIndex = 0,
                    handle = null
                )
            )
        }
        result
    }

    fun requestGoogleContactsSync() {
        try {
            val extras = Bundle().apply {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
            ContentResolver.requestSync(null, ContactsContract.AUTHORITY, extras)
        } catch (_: Throwable) {}
    }

    suspend fun loadDeviceContacts(): List<DeviceContact> = withContext(Dispatchers.IO) {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return@withContext emptyList()
        val rawRows = mutableListOf<DeviceContact>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.STARRED,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.RawContacts.ACCOUNT_TYPE,
            ContactsContract.RawContacts.ACCOUNT_NAME
        )
        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC"
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val idxName = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val idxNum = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val idxStar = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
                val idxType = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val idxAccType = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
                val idxAccName = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                while (cursor.moveToNext()) {
                    val id = if (idxId >= 0) cursor.getString(idxId).orEmpty() else ""
                    val name = if (idxName >= 0) cursor.getString(idxName).orEmpty().trim() else ""
                    val number = if (idxNum >= 0) cursor.getString(idxNum).orEmpty().trim() else ""
                    if (number.isBlank()) continue
                    val norm = normalizeMatchKey(number)
                    val starred = idxStar >= 0 && cursor.getInt(idxStar) == 1
                    val typeInt = if (idxType >= 0) cursor.getInt(idxType) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val typeLabel = ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        context.resources, typeInt, null
                    ).toString()
                    val acctType = if (idxAccType >= 0) cursor.getString(idxAccType).orEmpty() else ""
                    val acctName = if (idxAccName >= 0) cursor.getString(idxAccName).orEmpty() else ""
                    val isGoogle = acctType == "com.google"
                    rawRows.add(
                        DeviceContact(
                            id = id,
                            name = name.ifBlank { number },
                            number = number,
                            normalizedKey = norm,
                            isStarred = starred,
                            label = typeLabel,
                            isGoogleContact = isGoogle,
                            accountName = acctName
                        )
                    )
                }
            }
        } catch (_: Throwable) {}

        // Deduplicate by (name, normalizedKey), prioritizing Google Contacts entries
        val deduped = LinkedHashMap<String, DeviceContact>(rawRows.size)
        for (row in rawRows) {
            val key = "${row.name.lowercase()}|${row.normalizedKey.ifBlank { row.number }}"
            val existing = deduped[key]
            if (existing == null || (!existing.isGoogleContact && row.isGoogleContact)) {
                deduped[key] = row.copy(isStarred = row.isStarred || (existing?.isStarred == true))
            } else if (row.isStarred && !existing.isStarred) {
                deduped[key] = existing.copy(isStarred = true)
            }
        }
        deduped.values.toList()
    }

    @SuppressLint("MissingPermission")
    suspend fun loadSystemCallLogs(simAccounts: List<SimAccountOption>): List<UnifiedCallLogItem> =
        withContext(Dispatchers.IO) {
            if (!hasPermission(Manifest.permission.READ_CALL_LOG)) return@withContext emptyList()
            val items = mutableListOf<UnifiedCallLogItem>()
            val projection = arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.PHONE_ACCOUNT_ID
            )
            try {
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${CallLog.Calls.DATE} DESC LIMIT 150"
                )?.use { cursor ->
                    val idxId = cursor.getColumnIndex(CallLog.Calls._ID)
                    val idxNum = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                    val idxName = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                    val idxType = cursor.getColumnIndex(CallLog.Calls.TYPE)
                    val idxDate = cursor.getColumnIndex(CallLog.Calls.DATE)
                    val idxDur = cursor.getColumnIndex(CallLog.Calls.DURATION)
                    val idxAcct = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)
                    while (cursor.moveToNext()) {
                        val id = if (idxId >= 0) cursor.getString(idxId).orEmpty() else ""
                        val number = if (idxNum >= 0) cursor.getString(idxNum).orEmpty() else ""
                        val name = if (idxName >= 0) cursor.getString(idxName)?.takeIf { it.isNotBlank() } else null
                        val type = if (idxType >= 0) cursor.getInt(idxType) else CallLog.Calls.OUTGOING_TYPE
                        val date = if (idxDate >= 0) cursor.getLong(idxDate) else 0L
                        val dur = if (idxDur >= 0) cursor.getLong(idxDur) else 0L
                        val acctId = if (idxAcct >= 0) cursor.getString(idxAcct).orEmpty() else ""

                        val direction = when (type) {
                            CallLog.Calls.INCOMING_TYPE -> CallDirection.INCOMING
                            CallLog.Calls.MISSED_TYPE -> CallDirection.MISSED
                            CallLog.Calls.REJECTED_TYPE -> CallDirection.REJECTED
                            else -> CallDirection.OUTGOING
                        }
                        val matchedSim = simAccounts.firstOrNull {
                            it.handle?.id == acctId || (acctId.isNotBlank() && it.id.endsWith(acctId))
                        }
                        val acctLabel = matchedSim?.let { "${it.label} • ${it.carrierName}" }
                            ?: "SIM"

                        items.add(
                            UnifiedCallLogItem(
                                id = "sys_$id",
                                number = number.ifBlank { "Unknown" },
                                displayName = name,
                                direction = direction,
                                timestamp = date,
                                durationSec = dur,
                                source = CallSourceType.SIM_CALL,
                                accountLabel = acctLabel
                            )
                        )
                    }
                }
            } catch (_: Throwable) {}
            items
        }

    @SuppressLint("MissingPermission")
    fun placeSimCall(number: String, sim: SimAccountOption?): Boolean {
        val clean = number.trim()
        if (clean.isBlank()) return false
        val uri = Uri.fromParts("tel", clean, null)
        return try {
            if (hasPermission(Manifest.permission.CALL_PHONE)) {
                val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                if (tm != null) {
                    val extras = Bundle().apply {
                        if (sim?.handle != null) {
                            putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim.handle)
                        }
                    }
                    tm.placeCall(uri, extras)
                    return true
                }
                val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (sim?.handle != null) {
                        putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim.handle)
                    }
                }
                context.startActivity(callIntent)
                true
            } else {
                val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(dialIntent)
                false
            }
        } catch (_: Throwable) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_DIAL, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                )
            } catch (_: Throwable) {}
            false
        }
    }

    companion object {
        fun normalizeMatchKey(raw: String): String {
            val digits = raw.replace(Regex("[^0-9]"), "")
            return if (digits.length > 10) digits.takeLast(10) else digits
        }

        fun matchesT9(name: String, number: String, query: String): Boolean {
            if (query.isBlank()) return true
            val q = query.trim().lowercase()
            if (name.lowercase().contains(q) || number.replace(Regex("[^0-9+]"), "").contains(q)) {
                return true
            }
            val digitsOnly = q.replace(Regex("[^0-9]"), "")
            if (digitsOnly.isNotEmpty()) {
                val t9Name = toT9Digits(name)
                if (t9Name.contains(digitsOnly)) return true
            }
            return false
        }

        private fun toT9Digits(text: String): String {
            val sb = StringBuilder(text.length)
            for (ch in text.lowercase()) {
                val d = when (ch) {
                    'a', 'b', 'c' -> '2'
                    'd', 'e', 'f' -> '3'
                    'g', 'h', 'i' -> '4'
                    'j', 'k', 'l' -> '5'
                    'm', 'n', 'o' -> '6'
                    'p', 'q', 'r', 's' -> '7'
                    't', 'u', 'v' -> '8'
                    'w', 'x', 'y', 'z' -> '9'
                    in '0'..'9' -> ch
                    else -> null
                }
                if (d != null) sb.append(d)
            }
            return sb.toString()
        }
    }
}
