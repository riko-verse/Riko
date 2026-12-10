package com.rikodev.business.book.android.core.security

import android.content.Context
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.database.ledger.DeviceCodeProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stable per-install identity. Not a secret (plain prefs are fine).
 * Phase 4 replaces localUserId with the Supabase auth uid.
 */
@Singleton
class DeviceIdentity @Inject constructor(
    @ApplicationContext context: Context,
) : DeviceCodeProvider {
    private val prefs = context.getSharedPreferences("device_identity", Context.MODE_PRIVATE)

    override fun code(): String = prefs.getString(KEY_CODE, null) ?: generateCode().also {
        prefs.edit().putString(KEY_CODE, it).apply()
    }

    fun localUserId(): String = prefs.getString(KEY_USER, null) ?: Ids.uuid().also {
        prefs.edit().putString(KEY_USER, it).apply()
    }

    private fun generateCode(): String {
        val rnd = SecureRandom()
        return (1..2).map { ALPHABET[rnd.nextInt(ALPHABET.length)] }.joinToString("")
    }

    private companion object {
        const val KEY_CODE = "device_code"
        const val KEY_USER = "local_user_id"
        // No 0/O/1/I to avoid misreading on printed memos.
        const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    }
}
