package com.rikodev.business.book.android.core.hardware.sms

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.Ids
import com.rikodev.business.book.android.core.common.Money
import com.rikodev.business.book.android.core.common.Phones
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.entity.SmsQueueEntity
import com.rikodev.business.book.android.core.database.entity.SmsStatus
import com.rikodev.business.book.android.core.security.SecretVault
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

@Serializable
private data class BulkHttpSmsPayload(
    val to: String,
    val message: String,
    val api_key: String,
)

/**
 * Coordinates flavor-aware SMS / WhatsApp dispatch with hard VIP Trust Guard enforcement (spec §5.2, §5.4).
 */
@Singleton
class SmsDispatcher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: HisabDatabase,
    private val transport: FlavorSmsTransport,
    private val vault: SecretVault,
    private val http: HttpClient,
    private val clock: Clock,
) {
    val isDirectSimFlavor: Boolean get() = transport.supportsDirectSimQueue

    /**
     * Enqueues or prepares an SMS/WhatsApp message.
     * HARD ANTI-GOAL GUARD: Automated cutoff warnings (`isAutomatedCutoffWarning = true`)
     * NEVER fire for `DECORATION_VIP` or `WHOLESALE` parties.
     */
    suspend fun dispatch(
        shopId: String,
        rawPhone: String,
        messageBody: String,
        smsType: String,
        simSlot: Int = 0,
        preferWhatsAppOnPlayFlavor: Boolean = false,
        isAutomatedCutoffWarning: Boolean = false,
    ): SmsDispatchOutcome {
        val phone = Phones.normalize(rawPhone)
        if (!Phones.isValidBdMobile(phone)) {
            return SmsDispatchOutcome.Error("Invalid BD phone: $rawPhone")
        }

        // VIP Trust Guard (spec §1.4 & §5.2)
        if (isAutomatedCutoffWarning || smsType == TYPE_CUTOFF_REMINDER) {
            val party = db.partyDao().findByPhone(shopId, phone)
            if (party?.partyType?.isTrusted == true) {
                return SmsDispatchOutcome.SkippedVipTrustGuard
            }
        }

        val now = clock.now()

        // Path A: directPro flavor -> queue into sms_queue and trigger throttled SmsQueueWorker
        if (transport.supportsDirectSimQueue) {
            val row = SmsQueueEntity(
                id = Ids.uuid(),
                shopId = shopId,
                recipientPhone = phone,
                messageBody = messageBody,
                smsType = smsType,
                simSlot = simSlot,
                status = SmsStatus.QUEUED,
                scheduledAt = now,
                createdAt = now,
                updatedAt = now,
            )
            db.smsQueueDao().insert(row)
            triggerQueueWorker()
            return SmsDispatchOutcome.QueuedForSim(row.id)
        }

        // Path B: playStore flavor with user's configured BD Bulk SMS HTTP API
        if (vault.bulkSmsApiUrl.isNotBlank() && vault.bulkSmsApiKey.isNotBlank()) {
            val row = SmsQueueEntity(
                id = Ids.uuid(),
                shopId = shopId,
                recipientPhone = phone,
                messageBody = messageBody,
                smsType = smsType,
                simSlot = 0,
                status = SmsStatus.SENDING,
                scheduledAt = now,
                createdAt = now,
                updatedAt = now,
            )
            db.smsQueueDao().insert(row)
            return runCatching {
                val resp = http.post(vault.bulkSmsApiUrl) {
                    header("Authorization", "Bearer ${vault.bulkSmsApiKey}")
                    contentType(ContentType.Application.Json)
                    setBody(BulkHttpSmsPayload(to = phone, message = messageBody, api_key = vault.bulkSmsApiKey))
                }
                if (resp.status.value in 200..299) {
                    db.smsQueueDao().updateStatus(row.id, SmsStatus.SENT, 0, clock.now())
                    SmsDispatchOutcome.SentViaBulkApi(row.id)
                } else {
                    db.smsQueueDao().updateStatus(row.id, SmsStatus.FAILED, 1, clock.now())
                    SmsDispatchOutcome.Error("Bulk SMS HTTP ${resp.status.value}")
                }
            }.getOrElse { err ->
                db.smsQueueDao().updateStatus(row.id, SmsStatus.FAILED, 1, clock.now())
                SmsDispatchOutcome.Error(err.message ?: "Bulk SMS network error")
            }
        }

        // Path C: playStore flavor 1-tap WhatsApp / ACTION_SENDTO pre-filled intent
        val intent = transport.buildInteractiveIntent(phone, messageBody, preferWhatsAppOnPlayFlavor)
        return SmsDispatchOutcome.LaunchIntent(intent)
    }

    suspend fun retryQueuedMessage(id: String) {
        db.smsQueueDao().resetForRetry(id, clock.now())
        if (transport.supportsDirectSimQueue) {
            triggerQueueWorker()
        }
    }

    fun triggerQueueWorker() {
        runCatching {
            val req = OneTimeWorkRequestBuilder<SmsQueueWorker>().build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(SMS_QUEUE_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }
    }

    /** Processes ready rows sequentially with the mandatory 5–8s random throttle delay (spec §5.4). */
    suspend fun drainSimQueue(throttleDelayProvider: () -> Long = { Random.nextLong(5_000L, 8_001L) }): Int {
        if (!transport.supportsDirectSimQueue) return 0
        val ready = db.smsQueueDao().readyToSend(clock.now())
        var sentCount = 0
        ready.forEachIndexed { index, item ->
            if (index > 0) {
                delay(throttleDelayProvider())
            }
            db.smsQueueDao().updateStatus(item.id, SmsStatus.SENDING, item.retryCount, clock.now())
            runCatching {
                transport.sendDirectSim(item.recipientPhone, item.messageBody, item.simSlot)
            }.onSuccess {
                db.smsQueueDao().updateStatus(item.id, SmsStatus.SENT, item.retryCount, clock.now())
                sentCount++
            }.onFailure {
                db.smsQueueDao().updateStatus(item.id, SmsStatus.FAILED, item.retryCount + 1, clock.now())
            }
        }
        return sentCount
    }

    companion object {
        const val TYPE_CUTOFF_REMINDER = "CUTOFF_REMINDER"
        const val TYPE_MEMO_RECEIPT = "MEMO_RECEIPT"
        private const val SMS_QUEUE_WORK = "hisab_sim_sms_queue"
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface OpsWorkerEntryPoint {
    fun smsDispatcher(): SmsDispatcher
    fun database(): HisabDatabase
    fun clock(): Clock
    fun cutoffScheduler(): CutoffScheduleManager
}

class SmsQueueWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, OpsWorkerEntryPoint::class.java)
        ep.smsDispatcher().drainSimQueue()
        return Result.success()
    }
}

/**
 * Daily Courier Cutoff Guardian (spec §5.4).
 * Fires at `cutoff_time_hhmm - cutoff_lead_mins`, counts non-VIP pending advance orders,
 * posts a local notification, and optionally enqueues polite SIM reminders on `directPro`.
 */
@Singleton
class CutoffScheduleManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: HisabDatabase,
    private val smsDispatcher: SmsDispatcher,
    private val clock: Clock,
) {
    fun scheduleNextAlarm(cutoffHhmm: String, leadMins: Int) {
        runCatching {
            val parts = cutoffHhmm.split(":")
            val cutoffTime = LocalTime.of(parts[0].trim().toInt(), parts[1].trim().toInt())
            val triggerTime = cutoffTime.minusMinutes(leadMins.toLong().coerceAtLeast(15L))
            val zone = clock.zone()
            val nowDt = LocalDateTime.now(zone)
            var targetDt = LocalDateTime.of(LocalDate.now(zone), triggerTime)
            if (!targetDt.isAfter(nowDt)) {
                targetDt = targetDt.plusDays(1)
            }
            val delayMs = Duration.between(nowDt, targetDt).toMillis().coerceAtLeast(60_000L)
            val req = OneTimeWorkRequestBuilder<CutoffGuardianWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(CUTOFF_WORK_NAME, ExistingWorkPolicy.REPLACE, req)
        }
    }

    /** Core cutoff evaluation — callable directly from unit tests as well as WorkManager. */
    suspend fun runCutoffCheck(enqueueSimReminders: Boolean = false): Int {
        val shop = db.shopDao().firstShop() ?: return 0
        val pendingNonVip = db.courierOrderDao().pendingNonVipOrders(shop.id)
        if (pendingNonVip.isEmpty()) return 0

        postCutoffNotification(shop.name, shop.cutoffTimeHhmm, pendingNonVip.size)

        if (enqueueSimReminders && smsDispatcher.isDirectSimFlavor) {
            for (ord in pendingNonVip) {
                val advText = if (ord.advanceAmount > 0) Money.format(ord.advanceAmount) else Money.format(ord.codAmount)
                val msg = "${shop.name}: আপনার পার্সেল (#${ord.invoiceCode}) আজ ${shop.cutoffTimeHhmm}-এর কুরিয়ারে পাঠাতে $advText অ্যাডভান্স কনফার্ম করুন। ধন্যবাদ।"
                smsDispatcher.dispatch(
                    shopId = shop.id,
                    rawPhone = ord.recipientPhone,
                    messageBody = msg,
                    smsType = SmsDispatcher.TYPE_CUTOFF_REMINDER,
                    isAutomatedCutoffWarning = true,
                )
            }
        }
        return pendingNonVip.size
    }

    private fun postCutoffNotification(shopName: String, cutoffHhmm: String, count: Int) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Courier Cutoff Alerts",
                    NotificationManager.IMPORTANCE_HIGH,
                )
                nm.createNotificationChannel(channel)
            }
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("$shopName • কুরিয়ার কাটঅফ ($cutoffHhmm)")
                .setContentText("$count টি অর্ডারের অ্যাডভান্স এখনো বাকি আছে (VIP বাদে)।")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIF_ID, notif)
        }
    }

    companion object {
        private const val CUTOFF_WORK_NAME = "hisab_daily_cutoff_guardian"
        private const val CHANNEL_ID = "hisab_cutoff_guardian"
        private const val NOTIF_ID = 4001
    }
}

class CutoffGuardianWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val ep = EntryPointAccessors.fromApplication(applicationContext, OpsWorkerEntryPoint::class.java)
        val manager = ep.cutoffScheduler()
        manager.runCutoffCheck(enqueueSimReminders = false)
        ep.database().shopDao().firstShop()?.let { shop ->
            manager.scheduleNextAlarm(shop.cutoffTimeHhmm, shop.cutoffLeadMins)
        }
        return Result.success()
    }
}
