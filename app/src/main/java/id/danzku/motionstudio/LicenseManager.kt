package id.danzku.motionstudio

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import kotlin.concurrent.thread

data class LicenseState(
    val active: Boolean,
    val licenseKey: String,
    val plan: String,
    val expiresAt: String,
    val lastVerifiedAt: Long
)

data class LicensePlan(
    val code: String,
    val title: String,
    val durationLabel: String,
    val badgeText: String,
    val priceIdr: Long,
    val priceFormatted: String,
    val description: String
)

object LicenseManager {
    private const val PREFS_NAME = "danzku_license_prefs"
    private const val KEY_TOKEN = "license_key"
    private const val KEY_PLAN = "plan"
    private const val KEY_EXPIRES = "expires_at"
    private const val KEY_VERIFIED_AT = "verified_at"
    private const val KEY_CACHED_PLANS = "cached_plans_json"

    private val mainHandler = Handler(Looper.getMainLooper())

    fun formatRupiah(amount: Long): String {
        val raw = kotlin.math.max(0L, amount).toString()
        val sb = StringBuilder()
        var count = 0
        for (i in raw.length - 1 downTo 0) {
            sb.append(raw[i])
            count++
            if (count % 3 == 0 && i > 0) sb.append('.')
        }
        return "Rp " + sb.reverse().toString()
    }

    fun defaultPlans(): List<LicensePlan> = listOf(
        LicensePlan("daily", "Harian", "Aktif 1 Hari", "DAILY", 5000L, formatRupiah(5000L), "Akses penuh ekspor selama 24 jam"),
        LicensePlan("weekly", "Mingguan", "Aktif 7 Hari", "WEEKLY", 15000L, formatRupiah(15000L), "Cocok untuk proyek mingguan"),
        LicensePlan("monthly", "Bulanan", "Aktif 30 Hari", "POPULER", 45000L, formatRupiah(45000L), "Pilihan hemat untuk kreator rutin"),
        LicensePlan("lifetime", "Sekali Bayar", "Aktif Selamanya", "LIFETIME", 199000L, formatRupiah(199000L), "Bayar sekali tanpa perpanjangan")
    )

    fun getCachedPlans(context: Context): List<LicensePlan> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CACHED_PLANS, null) ?: return defaultPlans()
        return parsePlansArray(raw)
    }

    private fun parsePlansArray(raw: String): List<LicensePlan> {
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<LicensePlan>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val code = obj.optString("code", "").trim()
                if (code.isEmpty()) continue
                val price = obj.optLong("price_idr", 0L)
                val formatted = obj.optString("price_formatted", "").ifBlank { formatRupiah(price) }
                list.add(
                    LicensePlan(
                        code = code,
                        title = obj.optString("title", code),
                        durationLabel = obj.optString("duration_label", ""),
                        badgeText = obj.optString("badge_text", code.uppercase()),
                        priceIdr = price,
                        priceFormatted = formatted,
                        description = obj.optString("description", "")
                    )
                )
            }
            list
        } catch (_: Throwable) {
            defaultPlans()
        }
    }

    fun fetchPlans(
        context: Context,
        onResult: (Boolean, List<LicensePlan>) -> Unit
    ) {
        val appCtx = context.applicationContext
        val baseUrl = BuildConfig.LICENSE_API_BASE_URL.trimEnd('/')
        thread(name = "danzku-license-plans") {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$baseUrl/api/license/plans")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                    val json = JSONObject(raw)
                    if (json.optBoolean("ok", false)) {
                        val arr = json.optJSONArray("plans") ?: JSONArray()
                        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_CACHED_PLANS, arr.toString())
                            .apply()
                        val plans = parsePlansArray(arr.toString())
                        mainHandler.post { onResult(true, plans) }
                        return@thread
                    }
                }
                val fallback = getCachedPlans(appCtx)
                mainHandler.post { onResult(false, fallback) }
            } catch (_: Throwable) {
                val fallback = getCachedPlans(appCtx)
                mainHandler.post { onResult(false, fallback) }
            } finally {
                conn?.disconnect()
            }
        }
    }

    fun getDeviceId(context: Context): String {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        return raw?.trim().orEmpty().ifEmpty { "unknown-device" }
    }

    @Suppress("DEPRECATION")
    fun getAppSha1(context: Context): String {
        return try {
            val pm = context.packageManager
            val pkg = context.packageName
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
            } else {
                pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
            }
            val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return ""
            val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
            digest.joinToString(":") { String.format("%02X", it) }
        } catch (_: Throwable) {
            ""
        }
    }

    fun currentState(context: Context): LicenseState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val token = prefs.getString(KEY_TOKEN, "") ?: ""
        val plan = prefs.getString(KEY_PLAN, "") ?: ""
        val expires = prefs.getString(KEY_EXPIRES, "") ?: ""
        val verifiedAt = prefs.getLong(KEY_VERIFIED_AT, 0L)
        if (token.isBlank()) {
            return LicenseState(false, "", "", "", 0L)
        }
        val validTime = if (expires.equals("LIFETIME", ignoreCase = true)) {
            true
        } else {
            try {
                Instant.parse(expires).toEpochMilli() > System.currentTimeMillis()
            } catch (_: Throwable) {
                false
            }
        }
        return LicenseState(validTime, token, plan, expires, verifiedAt)
    }

    fun isLicensed(context: Context): Boolean = currentState(context).active

    fun clearLicense(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_TOKEN)
            .remove(KEY_PLAN)
            .remove(KEY_EXPIRES)
            .remove(KEY_VERIFIED_AT)
            .apply()
    }

    private fun saveState(context: Context, key: String, plan: String, expiresAt: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_TOKEN, key)
            .putString(KEY_PLAN, plan)
            .putString(KEY_EXPIRES, expiresAt)
            .putLong(KEY_VERIFIED_AT, System.currentTimeMillis())
            .apply()
    }

    fun activateToken(
        context: Context,
        token: String,
        onResult: (Boolean, String) -> Unit
    ) {
        postLicenseRequest(context, "/api/license/activate", token.trim(), onResult)
    }

    fun verifySavedToken(
        context: Context,
        onResult: (Boolean, String) -> Unit
    ) {
        val state = currentState(context)
        if (state.licenseKey.isBlank()) {
            mainHandler.post { onResult(false, "Belum ada token tersimpan") }
            return
        }
        postLicenseRequest(context, "/api/license/verify", state.licenseKey, onResult)
    }

    private fun postLicenseRequest(
        context: Context,
        endpoint: String,
        token: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val appCtx = context.applicationContext
        val deviceId = getDeviceId(appCtx)
        val appSha1 = getAppSha1(appCtx)
        val baseUrl = BuildConfig.LICENSE_API_BASE_URL.trimEnd('/')

        thread(name = "danzku-license-api") {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$baseUrl$endpoint")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    if (appSha1.isNotEmpty()) setRequestProperty("X-App-Sha1", appSha1)
                }
                val bodyJson = JSONObject()
                    .put("license_key", token)
                    .put("device_id", deviceId)
                    .put("app_sha1", appSha1)
                    .put("app_version", BuildConfig.VERSION_NAME)
                    .toString()

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(bodyJson)
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
                val raw = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                val resJson = JSONObject(raw)
                val ok = resJson.optBoolean("ok", false)
                if (ok) {
                    val plan = resJson.optString("plan", "monthly")
                    val expires = resJson.optString("expires_at", "LIFETIME")
                    saveState(appCtx, token, plan, expires)
                    mainHandler.post { onResult(true, "Lisensi aktif ($plan)") }
                } else {
                    val err = resJson.optString("error", "Verifikasi lisensi gagal ($code)")
                    if (code == 403 || code == 404) {
                        clearLicense(appCtx)
                    }
                    mainHandler.post { onResult(false, err) }
                }
            } catch (t: Throwable) {
                mainHandler.post {
                    onResult(false, "Gagal menghubungi server: " + (t.message ?: "periksa koneksi"))
                }
            } finally {
                conn?.disconnect()
            }
        }
    }
}
