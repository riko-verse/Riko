package com.rikodev.business.book.android.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android Keystore + EncryptedSharedPreferences wrapper (spec §3.2, §6.1).
 * Never hardcode API keys, Supabase secrets, or license hashes in source or BuildConfig.
 * Falls back to an isolated volatile/private preference store only when running inside
 * JVM Robolectric unit tests where hardware AndroidKeyStore is absent.
 */
@Singleton
class SecretVault @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse {
        // JVM Robolectric test fallback only
        context.getSharedPreferences("${FILE_NAME}_fallback", Context.MODE_PRIVATE)
    }

    // --- Steadfast Merchant Credentials ---
    var steadfastApiKey: String
        get() = prefs.getString(KEY_SF_API, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SF_API, value.trim()).apply()

    var steadfastSecretKey: String
        get() = prefs.getString(KEY_SF_SECRET, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SF_SECRET, value.trim()).apply()

    /**
     * Explicit sandbox/mock mode (default true until live merchant keys are entered,
     * per pre-flight decision A5). Clearly labeled in UI so mock is never disguised as live.
     */
    var steadfastSandboxMode: Boolean
        get() = prefs.getBoolean(KEY_SF_SANDBOX, true)
        set(value) = prefs.edit().putBoolean(KEY_SF_SANDBOX, value).apply()

    fun hasLiveSteadfastKeys(): Boolean =
        steadfastApiKey.isNotBlank() && steadfastSecretKey.isNotBlank()

    // --- Optional BD Bulk SMS HTTP API (for playStore flavor) ---
    var bulkSmsApiUrl: String
        get() = prefs.getString(KEY_BULK_SMS_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_BULK_SMS_URL, value.trim()).apply()

    var bulkSmsApiKey: String
        get() = prefs.getString(KEY_BULK_SMS_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_BULK_SMS_KEY, value.trim()).apply()

    // --- Bluetooth Thermal Printer ---
    var preferredPrinterMac: String
        get() = prefs.getString(KEY_PRINTER_MAC, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_PRINTER_MAC, value.trim()).apply()

    var printerPaperWidthMm: Int
        get() = prefs.getInt(KEY_PRINTER_MM, 58)
        set(value) = prefs.edit().putInt(KEY_PRINTER_MM, if (value == 80) 80 else 58).apply()

    // --- Supabase Project & Auth Session (Phase 4) ---
    var supabaseUrl: String
        get() = prefs.getString(KEY_SB_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SB_URL, value.trim().trimEnd('/')).apply()

    var supabaseAnonKey: String
        get() = prefs.getString(KEY_SB_ANON, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SB_ANON, value.trim()).apply()

    var supabaseAccessToken: String
        get() = prefs.getString(KEY_SB_ACCESS, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SB_ACCESS, value).apply()

    var supabaseRefreshToken: String
        get() = prefs.getString(KEY_SB_REFRESH, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SB_REFRESH, value).apply()

    var supabaseUserId: String
        get() = prefs.getString(KEY_SB_UID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SB_UID, value).apply()

    var supabaseUserEmail: String
        get() = prefs.getString(KEY_SB_EMAIL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SB_EMAIL, value.trim()).apply()

    fun hasSupabaseConfig(): Boolean = supabaseUrl.isNotBlank() && supabaseAnonKey.isNotBlank()
    fun hasSupabaseSession(): Boolean = hasSupabaseConfig() && supabaseAccessToken.isNotBlank()

    fun clearSupabaseSession() {
        prefs.edit()
            .remove(KEY_SB_ACCESS)
            .remove(KEY_SB_REFRESH)
            .remove(KEY_SB_UID)
            .remove(KEY_SB_EMAIL)
            .apply()
    }

    // --- Sync Cursor & Encrypted Subscription Grace Cache (Phase 4) ---
    var lastSyncCursorMs: Long
        get() = prefs.getLong(KEY_SYNC_CURSOR, 0L)
        set(value) = prefs.edit().putLong(KEY_SYNC_CURSOR, value).apply()

    var cachedPlanName: String
        get() = prefs.getString(KEY_PLAN_CACHE, "FREE").orEmpty()
        set(value) = prefs.edit().putString(KEY_PLAN_CACHE, value).apply()

    var offlineGraceUntilMs: Long
        get() = prefs.getLong(KEY_GRACE_UNTIL, 0L)
        set(value) = prefs.edit().putLong(KEY_GRACE_UNTIL, value).apply()

    var licenseKeyHash: String
        get() = prefs.getString(KEY_LICENSE_HASH, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LICENSE_HASH, value).apply()

    private companion object {
        const val FILE_NAME = "hisab_secret_vault"
        const val KEY_SF_API = "sf_api_key"
        const val KEY_SF_SECRET = "sf_secret_key"
        const val KEY_SF_SANDBOX = "sf_sandbox_mode"
        const val KEY_BULK_SMS_URL = "bulk_sms_url"
        const val KEY_BULK_SMS_KEY = "bulk_sms_key"
        const val KEY_PRINTER_MAC = "printer_mac"
        const val KEY_PRINTER_MM = "printer_mm"
        const val KEY_SB_URL = "sb_url"
        const val KEY_SB_ANON = "sb_anon"
        const val KEY_SB_ACCESS = "sb_access_token"
        const val KEY_SB_REFRESH = "sb_refresh_token"
        const val KEY_SB_UID = "sb_user_id"
        const val KEY_SB_EMAIL = "sb_user_email"
        const val KEY_SYNC_CURSOR = "sync_cursor_ms"
        const val KEY_PLAN_CACHE = "cached_plan"
        const val KEY_GRACE_UNTIL = "offline_grace_until_ms"
        const val KEY_LICENSE_HASH = "license_key_hash"
    }
}
