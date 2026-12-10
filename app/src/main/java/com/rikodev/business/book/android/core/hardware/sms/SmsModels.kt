package com.rikodev.business.book.android.core.hardware.sms

import android.content.Intent

/** Flavor-specific low-level transport implemented separately in src/directPro and src/playStore. */
interface FlavorSmsTransport {
    val supportsDirectSimQueue: Boolean

    /**
     * Direct SIM send (only called when [supportsDirectSimQueue] is true).
     * Throws on radio/permission error so SmsQueueWorker marks FAILED and can retry.
     */
    suspend fun sendDirectSim(phone: String, body: String, simSlot: Int)

    /** Builds a Play-policy compliant 1-tap WhatsApp or ACTION_SENDTO SMS intent. */
    fun buildInteractiveIntent(phone: String, body: String, preferWhatsApp: Boolean): Intent
}

sealed class SmsDispatchOutcome {
    data class QueuedForSim(val queueId: String) : SmsDispatchOutcome()
    data class SentViaBulkApi(val queueId: String) : SmsDispatchOutcome()
    data class LaunchIntent(val intent: Intent) : SmsDispatchOutcome()
    data object SkippedVipTrustGuard : SmsDispatchOutcome()
    data class Error(val reason: String) : SmsDispatchOutcome()
}
