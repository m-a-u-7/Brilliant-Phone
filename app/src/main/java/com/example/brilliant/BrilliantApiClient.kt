package com.example.brilliant

import android.os.Build
import com.example.data.local.BrilliantCallLogEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

sealed class ApiResult<out T> {
    data class Success<T>(val data: T, val message: String = "") : ApiResult<T>()
    data class Error(val message: String, val code: Int = -1) : ApiResult<Nothing>()
}

data class CallRateInfo(
    val number: String,
    val rateDisplay: String,
    val outCallPrice: Double?,
    val currency: String
)

class BrilliantApiClient(private val prefs: BrilliantPrefs) {

    companion object {
        const val BASE_URL = "https://nservices.brilliant.com.bd/zangiServices"
        const val HOST_NAME = "nservices.brilliant.com.bd"
        const val PIN_SHA256 =
            "C3:AA:4E:B2:30:36:20:CF:C7:EA:36:D2:BC:2C:5F:4B:A9:F9:62:16:72:4A:D6:BC:CF:AA:E6:40:FE:AB:89:6F"

        fun normalizeBdNumber(raw: String?): String {
            val digits = raw.orEmpty().replace(Regex("[^0-9]"), "")
            return when {
                digits.startsWith("880") -> digits
                digits.startsWith("0") -> "880" + digits.substring(1)
                digits.startsWith("1") && digits.length == 10 -> "880$digits"
                else -> digits
            }
        }

        fun formatDisplayNumber(raw: String?): String {
            val clean = raw.orEmpty().trim()
            if (clean.isBlank()) return ""
            val digits = clean.replace(Regex("[^0-9]"), "")
            return if (digits.startsWith("880") && digits.length >= 13) {
                "+880 ${digits.substring(3, 7)}-${digits.substring(7)}"
            } else if (clean.startsWith("+")) {
                clean
            } else {
                clean
            }
        }
    }

    suspend fun sendOtp(rawNumber: String, audioOtp: Boolean): ApiResult<String> {
        val normalized = normalizeBdNumber(rawNumber)
        if (normalized.length < 11) {
            return ApiResult.Error("Please enter a valid Brilliant number (e.g. 01XXXXXXXXX)")
        }
        prefs.savePendingNumber(normalized)
        val local = if (normalized.startsWith("880")) normalized.substring(3) else normalized
        val params = linkedMapOf<String, String>(
            "username" to local,
            "countryCode" to "880"
        )
        if (audioOtp) {
            params["language"] = "bn"
            params["audio"] = "audio"
            params["android"] = "1"
        } else {
            params["regionCode"] = "BD"
            params["sid"] = ""
        }
        val (code, body) = postForm("/v3/auth/validate/ba", params)
        if (code !in 200..299) {
            return ApiResult.Error(extractMessage(body).ifBlank { "OTP request failed ($code)" }, code)
        }
        val msg = extractMessage(body)
        return if (isApiSuccess(body)) {
            ApiResult.Success(msg.ifBlank { if (audioOtp) "Audio OTP call requested" else "OTP sent via SMS" }, msg)
        } else {
            ApiResult.Error(msg.ifBlank { "OTP failed ($code)" }, code)
        }
    }

    suspend fun verifyOtpAndLogin(rawNumber: String, otpCode: String): ApiResult<BrilliantAccountState> {
        val normalized = normalizeBdNumber(rawNumber)
        val otp = otpCode.trim()
        if (normalized.length < 11 || otp.isBlank()) {
            return ApiResult.Error("Enter both your Brilliant number and OTP code")
        }
        val udid = prefs.getOrCreateUdid()
        val params = linkedMapOf(
            "username" to normalized,
            "verifyCode" to otp,
            "device_token" to udid,
            "device_name" to Build.MODEL,
            "platform_version" to Build.VERSION.RELEASE,
            "app_version" to "3.6.4",
            "engine_version" to "4.7.6",
            "language" to "bn",
            "platform" to "2",
            "pushToken" to "",
            "countryCode" to "880",
            "regionCode" to "BD",
            "dev" to "0"
        )
        val (code, body) = postForm("/v3/auth/signInVN/ba", params)
        if (code !in 200..299) {
            return ApiResult.Error(extractMessage(body).ifBlank { "Login failed ($code)" }, code)
        }
        return try {
            val json = JSONObject(body)
            val bdy = json.optJSONObject("body")
            val token = bdy?.optString("accessToken", "").orEmpty()
            val num = normalizeBdNumber(bdy?.optString("number", normalized) ?: normalized)
            val prefix = bdy?.optString("prefix", "ba").orEmpty().ifBlank { "ba" }
            if (token.isNotBlank()) {
                prefs.saveSession(num, token, prefix)
                fetchBalance()
                fetchProfile()
                ApiResult.Success(prefs.state.value, "Signed in successfully")
            } else {
                ApiResult.Error(extractMessage(body).ifBlank { "Invalid OTP or login rejected ($code)" }, code)
            }
        } catch (e: Exception) {
            ApiResult.Error("Unexpected login response ($code): ${e.message}", code)
        }
    }

    suspend fun fetchBalance(): ApiResult<String> {
        if (!prefs.state.value.isLoggedIn) return ApiResult.Error("Not logged in")
        val (code, body) = postForm("/v3/getuserbalance/ba", emptyMap())
        if (code !in 200..299) {
            return ApiResult.Error(extractMessage(body).ifBlank { "Balance check failed ($code)" }, code)
        }
        return try {
            val json = JSONObject(body)
            val bdy = json.optJSONObject("body")
            if (bdy != null) {
                val numeric = bdy.optDouble("balance", -1.0)
                val balText = if (numeric >= 0.0) {
                    String.format(Locale.US, "%.2f", numeric)
                } else {
                    bdy.optString("balance", "")
                }
                val currency = bdy.optString("currencyCode", "BDT").ifBlank { "BDT" }
                prefs.saveBalance(balText, currency)
                ApiResult.Success("$balText $currency".trim())
            } else {
                ApiResult.Error(extractMessage(body).ifBlank { "No balance data" }, code)
            }
        } catch (e: Exception) {
            ApiResult.Error("Balance parse error: ${e.message}", code)
        }
    }

    suspend fun fetchProfile(): ApiResult<Pair<String, String>> {
        if (!prefs.state.value.isLoggedIn) return ApiResult.Error("Not logged in")
        val (code, body) = postForm("/v3/profileGet/ba", emptyMap())
        var displayName = prefs.state.value.displayName
        var did = prefs.state.value.did
        if (code in 200..299) {
            try {
                val json = JSONObject(body)
                val bdy = json.optJSONObject("body")
                if (bdy != null) {
                    val first = bdy.optString("firstName", "").trim()
                    val last = bdy.optString("lastName", "").trim()
                    val full = listOf(first, last).filter { it.isNotBlank() }.joinToString(" ")
                    if (full.isNotBlank()) displayName = full
                    val maybeDid = bdy.optString("didNumber", bdy.optString("did", "")).trim()
                    if (maybeDid.isNotBlank()) did = maybeDid
                }
            } catch (_: Exception) {}
        }
        // Also try DID endpoint if empty
        if (did.isBlank()) {
            val (didCode, didBody) = postForm("/v3/getDidNumber/ba/ba", emptyMap())
            if (didCode in 200..299) {
                try {
                    val o = JSONObject(didBody)
                    val bdy = o.optJSONObject("body")
                    val d = bdy?.optString("didNumber", bdy.optString("number", "")).orEmpty()
                    if (d.isNotBlank()) did = d
                } catch (_: Exception) {}
            }
        }
        prefs.saveProfile(displayName, did)
        return ApiResult.Success(displayName to did)
    }

    suspend fun fetchCallPrice(rawCallee: String): ApiResult<CallRateInfo> {
        if (!prefs.state.value.isLoggedIn) return ApiResult.Error("Login to check call rate")
        val callee = normalizeBdNumber(rawCallee)
        if (callee.length < 7) return ApiResult.Error("Invalid destination number")
        val (code, body) = postForm("/v3/getCallPrice/ba", mapOf("number" to callee))
        if (code !in 200..299) {
            return ApiResult.Error(extractMessage(body).ifBlank { "Rate check failed ($code)" }, code)
        }
        return try {
            val json = JSONObject(body)
            val bdy = json.optJSONObject("body")
            val outObj = bdy?.optJSONObject("outCall")
            val price = outObj?.optDouble("price", -1.0)?.takeIf { it >= 0 }
                ?: bdy?.optDouble("price", -1.0)?.takeIf { it >= 0 }
            val currency = bdy?.optString("currencyCode", prefs.state.value.currency)
                .orEmpty().ifBlank { "BDT" }
            val display = if (price != null) {
                String.format(Locale.US, "%.4f %s/min", price, currency)
            } else {
                extractMessage(body).ifBlank { "Rate unavailable" }
            }
            ApiResult.Success(CallRateInfo(callee, display, price, currency))
        } catch (e: Exception) {
            ApiResult.Error("Rate parse error: ${e.message}", code)
        }
    }

    suspend fun fetchServerCallHistory(): ApiResult<List<BrilliantCallLogEntity>> {
        if (!prefs.state.value.isLoggedIn) return ApiResult.Error("Not logged in")
        val (code, body) = postForm("/v3/getCallHistory/ba", emptyMap())
        if (code !in 200..299) {
            return ApiResult.Error(extractMessage(body).ifBlank { "History fetch failed ($code)" }, code)
        }
        return try {
            val json = JSONObject(body)
            val list = mutableListOf<BrilliantCallLogEntity>()
            val arr: JSONArray? = json.optJSONArray("body")
                ?: json.optJSONObject("body")?.optJSONArray("list")
                ?: json.optJSONObject("body")?.optJSONArray("calls")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val num = item.optString("callee", item.optString("number", item.optString("to", ""))).trim()
                    if (num.isBlank()) continue
                    val ts = item.optLong("date", item.optLong("timestamp", System.currentTimeMillis()))
                    val duration = item.optLong("duration", 0L)
                    val dir = item.optString("direction", item.optString("type", "OUT")).uppercase(Locale.US)
                    val callType = when {
                        dir.contains("MISS") -> 3
                        dir.contains("IN") -> 1
                        else -> 2
                    }
                    list.add(
                        BrilliantCallLogEntity(
                            number = normalizeBdNumber(num),
                            displayName = item.optString("name", "").ifBlank { null },
                            callType = callType,
                            timestamp = if (ts < 10_000_000_000L) ts * 1000L else ts,
                            durationSec = duration,
                            source = if (callType == 1) "BRILLIANT_IN" else "BRILLIANT_OUT"
                        )
                    )
                }
            }
            ApiResult.Success(list)
        } catch (e: Exception) {
            ApiResult.Error("History parse error: ${e.message}", code)
        }
    }

    suspend fun logout(): ApiResult<Unit> {
        if (prefs.state.value.isLoggedIn) {
            postForm("/v3/logout/ba", emptyMap())
        }
        prefs.clearSession()
        return ApiResult.Success(Unit)
    }

    private suspend fun postForm(path: String, params: Map<String, String>): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                val formBody = buildString {
                    params.entries.forEachIndexed { idx, entry ->
                        if (idx > 0) append('&')
                        append(URLEncoder.encode(entry.key, "UTF-8"))
                        append('=')
                        append(URLEncoder.encode(entry.value, "UTF-8"))
                    }
                }
                val fullUrl = if (path.startsWith("http")) path else BASE_URL + path
                conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                    if (this is HttpsURLConnection) {
                        sslSocketFactory = createPinnedSslContext().socketFactory
                        setHostnameVerifier { host, _ -> HOST_NAME == host }
                    }
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 20_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    setRequestProperty("x-access-number", prefs.state.value.number)
                    setRequestProperty("x-access-token", prefs.state.value.token)
                    setRequestProperty("x-access-prefix", prefs.state.value.prefix)
                }
                conn.outputStream.use { os ->
                    os.write(formBody.toByteArray(Charsets.UTF_8))
                }
                val code = conn.responseCode
                val stream = if (code >= 400) conn.errorStream else conn.inputStream
                val body = readStream(stream)
                code to body
            } catch (e: Exception) {
                -1 to (e.message ?: "Network error")
            } finally {
                conn?.disconnect()
            }
        }

    private fun readStream(stream: InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
    }

    private fun createPinnedSslContext(): SSLContext {
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain == null) throw CertificateException("Certificate chain is null")
                for (cert in chain) {
                    val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                    val hex = digest.joinToString(":") { String.format(Locale.US, "%02X", it) }
                    if (PIN_SHA256 == hex) return
                }
                throw CertificateException("Certificate pinning failure")
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
        }
    }

    private fun isApiSuccess(body: String): Boolean {
        return try {
            val o = JSONObject(body)
            val status = o.optString("status", "")
            status.equals("SUCCESS", ignoreCase = true) ||
                status.equals("OK", ignoreCase = true) ||
                o.optInt("status", -1) == 200 ||
                o.optBoolean("success", false) ||
                !o.optString("status", "").equals("ERROR", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    private fun extractMessage(body: String): String {
        return try {
            val o = JSONObject(body)
            val msg = o.optString("message", "").trim()
            val status = o.optString("status", "").trim()
            when {
                msg.isNotBlank() -> msg
                status.isNotBlank() -> status
                else -> body.take(240)
            }
        } catch (_: Exception) {
            body.take(240)
        }
    }
}
