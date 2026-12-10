package com.rikodev.business.book.android.core.hardware.sms

import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `playStore` flavor ONLY: 100% Google Play SMS policy compliant.
 * Zero direct telephony SMS APIs, zero `SEND_SMS` permissions.
 * Uses 1-tap `https://wa.me/...` or `ACTION_SENDTO` (`smsto:`) intents (or user's HTTP Bulk SMS API).
 */
@Singleton
class FlavorSmsSender @Inject constructor(
    @ApplicationContext private val context: Context,
) : FlavorSmsTransport {

    override val supportsDirectSimQueue: Boolean = false

    override suspend fun sendDirectSim(phone: String, body: String, simSlot: Int) {
        throw UnsupportedOperationException("Direct SIM SMS is disabled in playStore flavor")
    }

    override fun buildInteractiveIntent(phone: String, body: String, preferWhatsApp: Boolean): Intent =
        if (preferWhatsApp) {
            val intl = if (phone.startsWith("88")) phone else "88$phone"
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$intl?text=${Uri.encode(body)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$phone")).apply {
                putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
}
