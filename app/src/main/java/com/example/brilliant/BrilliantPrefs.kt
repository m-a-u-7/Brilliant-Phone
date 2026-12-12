package com.example.brilliant

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.UUID

data class BrilliantAccountState(
    val isLoggedIn: Boolean = false,
    val number: String = "",
    val token: String = "",
    val prefix: String = "ba",
    val balance: String = "",
    val currency: String = "BDT",
    val did: String = "",
    val displayName: String = "",
    val udid: String = ""
) {
    val formattedNumber: String
        get() = if (number.isBlank()) "" else "+$number"

    val formattedBalance: String
        get() = when {
            balance.isBlank() -> "—"
            currency.isBlank() -> balance
            else -> "$balance $currency"
        }
}

class BrilliantPrefs private constructor(context: Context) {

    companion object {
        @Volatile
        private var instance: BrilliantPrefs? = null

        fun get(context: Context): BrilliantPrefs {
            return instance ?: synchronized(this) {
                instance ?: BrilliantPrefs(context.applicationContext).also { instance = it }
            }
        }
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("brilliant_connect", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<BrilliantAccountState> = _state.asStateFlow()

    fun reload(): BrilliantAccountState {
        val fresh = readState()
        _state.value = fresh
        return fresh
    }

    fun getOrCreateUdid(): String {
        val existing = prefs.getString("udid", "").orEmpty()
        if (existing.isNotBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString("udid", created).apply()
        _state.value = readState()
        return created
    }

    private fun readState(): BrilliantAccountState {
        val token = prefs.getString("token", "").orEmpty()
        val number = prefs.getString("number", "").orEmpty()
        val udid = prefs.getString("udid", "").orEmpty()
        return BrilliantAccountState(
            isLoggedIn = token.isNotBlank() && number.isNotBlank(),
            number = number,
            token = token,
            prefix = prefs.getString("prefix", "ba").orEmpty().ifBlank { "ba" },
            balance = prefs.getString("balance", "").orEmpty(),
            currency = prefs.getString("currency", "BDT").orEmpty().ifBlank { "BDT" },
            did = prefs.getString("did", "").orEmpty(),
            displayName = prefs.getString("displayName", "").orEmpty(),
            udid = udid
        )
    }

    fun saveSession(number: String, token: String, prefix: String) {
        prefs.edit()
            .putString("number", number)
            .putString("token", token)
            .putString("prefix", prefix.ifBlank { "ba" })
            .apply()
        _state.value = readState()
    }

    fun savePendingNumber(number: String) {
        prefs.edit().putString("number", number).apply()
        _state.value = readState()
    }

    fun saveBalance(balance: String, currency: String) {
        prefs.edit()
            .putString("balance", balance)
            .putString("currency", currency)
            .apply()
        _state.value = readState()
    }

    fun saveProfile(displayName: String, did: String) {
        prefs.edit()
            .putString("displayName", displayName)
            .putString("did", did)
            .apply()
        _state.value = readState()
    }

    fun appendEngineLog(line: String) {
        val old = prefs.getString("engineLog", "").orEmpty()
        val next = (line + "\n" + old).take(6000)
        prefs.edit().putString("engineLog", next).apply()
    }

    fun getEngineLog(): String = prefs.getString("engineLog", "").orEmpty()

    fun clearEngineLog() {
        prefs.edit().remove("engineLog").apply()
    }

    fun clearSession() {
        val udid = getOrCreateUdid()
        prefs.edit()
            .clear()
            .putString("udid", udid)
            .apply()
        _state.value = readState()
    }

    fun exportSessionBackup(): String? {
        val s = reload()
        if (!s.isLoggedIn) return null
        val udid = s.udid.ifBlank { getOrCreateUdid() }
        val json = JSONObject().apply {
            put("number", s.number)
            put("token", s.token)
            put("udid", udid)
            put("prefix", s.prefix.ifBlank { "ba" })
        }.toString()
        val encoded = Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return "BP1:$encoded"
    }

    fun restoreSessionBackup(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return false
        return try {
            val jsonText = if (trimmed.startsWith("BP1:")) {
                val decoded = Base64.decode(trimmed.removePrefix("BP1:").trim(), Base64.DEFAULT)
                String(decoded, Charsets.UTF_8)
            } else {
                trimmed
            }
            val obj = JSONObject(jsonText)
            val number = obj.optString("number", "").replace(Regex("[^0-9]"), "")
            val token = obj.optString("token", "").trim()
            val udid = obj.optString("udid", "").trim()
            val prefix = obj.optString("prefix", "ba").trim().ifBlank { "ba" }
            if (number.length < 10 || token.isBlank() || udid.isBlank()) {
                return false
            }
            prefs.edit()
                .putString("number", number)
                .putString("token", token)
                .putString("udid", udid)
                .putString("prefix", prefix)
                .apply()
            _state.value = readState()
            true
        } catch (_: Throwable) {
            false
        }
    }
}
