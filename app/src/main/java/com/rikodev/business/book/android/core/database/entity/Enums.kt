package com.rikodev.business.book.android.core.database.entity

/** Local-only sync marker carried by every synced row (spec §7.1). */
enum class SyncStatus { PENDING_PUSH, SYNCED, FAILED }

enum class MemberRole { OWNER, ADMIN, STAFF }

enum class PlanTier { FREE, PREMIUM, RIKO_OWNER }

enum class SubscriptionStatus { ACTIVE, EXPIRED, GRACE }

enum class PartyType {
    WALK_IN, ONLINE, DECORATION_VIP, WHOLESALE;

    /** VIP Trust Guard (spec §5.2): never auto-warned / auto-cancelled. */
    val isTrusted: Boolean get() = this == DECORATION_VIP || this == WHOLESALE
}

enum class MemoType { SHORT_LOCAL, COURIER }

enum class PaymentMode { FULL_CASH, FULL_DUE, PARTIAL }

enum class MemoStatus { ACTIVE, CANCELLED_REVERSED }

enum class CourierProviderType { STEADFAST }

enum class AdvanceStatus { PENDING, PAID, WAIVED_VIP }

enum class BookingStatus { DRAFT, READY, BOOKING_IN_FLIGHT, VERIFY_REQUIRED, BOOKED, CANCELLED }

enum class LedgerEntryType { MEMO_SALE, DUE_COLLECTION, ADVANCE_PAYMENT, EXPENSE, REVERSAL }

enum class PaymentChannel { CASH, BKASH, NAGAD, BANK }

enum class StockReason { SALE, RESTOCK, ADJUSTMENT, REVERSAL, COURIER_RETURN }

enum class SmsStatus { QUEUED, SENDING, SENT, FAILED }

enum class AiSource { IN_APP, EXTERNAL_BRIDGE }

enum class AiRiskTier { READ_ONLY, LOW_RISK_WRITE, HIGH_RISK_WRITE }

enum class AiActionStatus { PENDING, APPROVED, DENIED, EXPIRED }
