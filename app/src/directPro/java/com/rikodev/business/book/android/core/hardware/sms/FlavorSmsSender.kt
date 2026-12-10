package com.rikodev.business.book.android.core.hardware.sms

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `directPro` flavor ONLY: Direct dual-SIM SmsManager dispatch (spec §2 #3, §5.4).
 * Never compiled into the `playStore` flavor bytecode.
 */
@Singleton
class FlavorSmsSender @Inject constructor(
    @ApplicationContext private val context: Context,
) : FlavorSmsTransport {

    override val supportsDirectSimQueue: Boolean = true

    @Suppress("DEPRECATION")
    override suspend fun sendDirectSim(phone: String, body: String, simSlot: Int) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) throw SecurityException("SEND_SMS permission not granted")

        val smsManager = resolveSmsManager(simSlot)
        val parts = smsManager.divideMessage(body)
        if (parts.size <= 1) {
            smsManager.sendTextMessage(phone, null, body, null, null)
        } else {
            smsManager.sendMultipartTextMessage(phone, null, parts, null, null)
        }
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

    @Suppress("DEPRECATION", "MissingPermission")
    private fun resolveSmsManager(simSlot: Int): SmsManager {
        val phoneStateGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

        if (phoneStateGranted) {
            val subMgr = context.getSystemService(SubscriptionManager::class.java)
            val activeList = subMgr?.activeSubscriptionInfoList.orEmpty()
            val targetSub = activeList.firstOrNull { it.simSlotIndex == simSlot } ?: activeList.firstOrNull()
            if (targetSub != null) {
                return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)
                        .createForSubscriptionId(targetSub.subscriptionId)
                } else {
                    SmsManager.getSmsManagerForSubscriptionId(targetSub.subscriptionId)
                }
            }
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            SmsManager.getDefault()
        }
    }
}
