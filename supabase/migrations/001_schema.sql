-- ============================================================================
-- HISAB BOOK — SUPABASE POSTGRESQL SCHEMA (Phase 4, Spec §7.1)
-- Money amounts are stored as BIGINT poisha (1 BDT = 100 poisha) for zero drift.
-- Timestamps are BIGINT epoch milliseconds matching Android Room entities 1:1.
-- ============================================================================

CREATE TABLE IF NOT EXISTS public.shops (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL,
    name TEXT NOT NULL,
    phone TEXT NOT NULL DEFAULT '',
    address TEXT NOT NULL DEFAULT '',
    cutoff_time_hhmm TEXT NOT NULL DEFAULT '16:00',
    cutoff_lead_mins INTEGER NOT NULL DEFAULT 120,
    currency_symbol TEXT NOT NULL DEFAULT '৳',
    owner_user_id TEXT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS public.shop_members (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    user_id TEXT NOT NULL,
    display_name TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'STAFF')),
    can_view_profit BOOLEAN NOT NULL DEFAULT FALSE,
    edit_lock_minutes INTEGER NOT NULL DEFAULT 15,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1,
    UNIQUE (shop_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_shop_members_user ON public.shop_members(user_id, is_active);
CREATE INDEX IF NOT EXISTS idx_shop_members_updated ON public.shop_members(shop_id, updated_at);

CREATE TABLE IF NOT EXISTS public.subscriptions (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    plan TEXT NOT NULL DEFAULT 'FREE' CHECK (plan IN ('FREE', 'PREMIUM', 'RIKO_OWNER')),
    status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'EXPIRED', 'GRACE')),
    expires_at BIGINT NULL,
    offline_grace_until BIGINT NULL,
    license_key_hash TEXT NULL,
    entitlements_json TEXT NOT NULL DEFAULT '{}',
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_subscriptions_shop ON public.subscriptions(shop_id, updated_at);

CREATE TABLE IF NOT EXISTS public.parties (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    phone TEXT NOT NULL DEFAULT '',
    address TEXT NOT NULL DEFAULT '',
    party_type TEXT NOT NULL DEFAULT 'WALK_IN' CHECK (party_type IN ('WALK_IN', 'ONLINE', 'DECORATION_VIP', 'WHOLESALE')),
    cached_due_amount BIGINT NOT NULL DEFAULT 0,
    fraud_score_json TEXT NULL,
    notes TEXT NOT NULL DEFAULT '',
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_parties_shop_updated ON public.parties(shop_id, updated_at);
CREATE INDEX IF NOT EXISTS idx_parties_phone ON public.parties(shop_id, phone);

CREATE TABLE IF NOT EXISTS public.products (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    sku TEXT NOT NULL DEFAULT '',
    category TEXT NOT NULL DEFAULT '',
    unit TEXT NOT NULL DEFAULT 'pcs',
    buy_price BIGINT NOT NULL DEFAULT 0,
    sell_price BIGINT NOT NULL DEFAULT 0,
    low_stock_threshold DOUBLE PRECISION NOT NULL DEFAULT 0,
    cached_stock_qty DOUBLE PRECISION NOT NULL DEFAULT 0,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_products_shop_updated ON public.products(shop_id, updated_at);

CREATE TABLE IF NOT EXISTS public.memos (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    memo_number TEXT NOT NULL UNIQUE,
    memo_type TEXT NOT NULL DEFAULT 'SHORT_LOCAL' CHECK (memo_type IN ('SHORT_LOCAL', 'COURIER')),
    party_id TEXT NULL,
    customer_name_snapshot TEXT NOT NULL DEFAULT '',
    customer_phone_snapshot TEXT NOT NULL DEFAULT '',
    subtotal BIGINT NOT NULL,
    discount BIGINT NOT NULL DEFAULT 0,
    total_amount BIGINT NOT NULL,
    paid_amount BIGINT NOT NULL,
    due_amount BIGINT NOT NULL,
    payment_mode TEXT NOT NULL CHECK (payment_mode IN ('FULL_CASH', 'FULL_DUE', 'PARTIAL')),
    payment_channel TEXT NOT NULL DEFAULT 'CASH' CHECK (payment_channel IN ('CASH', 'BKASH', 'NAGAD', 'BANK')),
    status TEXT NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'CANCELLED_REVERSED')),
    created_by_user_id TEXT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_memos_shop_updated ON public.memos(shop_id, updated_at);
CREATE INDEX IF NOT EXISTS idx_memos_created ON public.memos(shop_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.memo_items (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    memo_id TEXT NOT NULL REFERENCES public.memos(id) ON DELETE RESTRICT,
    product_id TEXT NULL,
    item_name_snapshot TEXT NOT NULL,
    qty DOUBLE PRECISION NOT NULL,
    unit_buy_price_snapshot BIGINT NOT NULL DEFAULT 0,
    unit_sell_price BIGINT NOT NULL,
    line_total BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_memo_items_shop_updated ON public.memo_items(shop_id, updated_at);
CREATE INDEX IF NOT EXISTS idx_memo_items_memo ON public.memo_items(memo_id);

CREATE TABLE IF NOT EXISTS public.courier_orders (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    memo_id TEXT NULL,
    provider TEXT NOT NULL DEFAULT 'STEADFAST',
    invoice_code TEXT NOT NULL UNIQUE,
    recipient_name TEXT NOT NULL,
    recipient_phone TEXT NOT NULL,
    recipient_address TEXT NOT NULL,
    cod_amount BIGINT NOT NULL,
    advance_amount BIGINT NOT NULL DEFAULT 0,
    advance_status TEXT NOT NULL DEFAULT 'PENDING' CHECK (advance_status IN ('PENDING', 'PAID', 'WAIVED_VIP')),
    booking_status TEXT NOT NULL DEFAULT 'DRAFT' CHECK (booking_status IN ('DRAFT', 'READY', 'BOOKING_IN_FLIGHT', 'VERIFY_REQUIRED', 'BOOKED', 'CANCELLED')),
    delivery_status TEXT NULL,
    consignment_id TEXT NULL,
    tracking_code TEXT NULL,
    fraud_score_snapshot TEXT NULL,
    last_status_sync_at BIGINT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_courier_orders_shop_updated ON public.courier_orders(shop_id, updated_at);

-- Append-Only Money Ledger (zero hard deletes, immutable deltas)
CREATE TABLE IF NOT EXISTS public.ledger_entries (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    party_id TEXT NULL,
    memo_id TEXT NULL,
    entry_type TEXT NOT NULL CHECK (entry_type IN ('MEMO_SALE', 'DUE_COLLECTION', 'ADVANCE_PAYMENT', 'EXPENSE', 'REVERSAL')),
    amount_delta BIGINT NOT NULL,
    due_delta BIGINT NOT NULL DEFAULT 0,
    payment_channel TEXT NOT NULL DEFAULT 'CASH' CHECK (payment_channel IN ('CASH', 'BKASH', 'NAGAD', 'BANK')),
    note TEXT NOT NULL DEFAULT '',
    created_by_user_id TEXT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_ledger_shop_updated ON public.ledger_entries(shop_id, updated_at);

-- Append-Only Stock Ledger (zero hard deletes, immutable delta_qty)
CREATE TABLE IF NOT EXISTS public.stock_movements (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    product_id TEXT NOT NULL,
    memo_id TEXT NULL,
    delta_qty DOUBLE PRECISION NOT NULL,
    reason TEXT NOT NULL CHECK (reason IN ('SALE', 'RESTOCK', 'ADJUSTMENT', 'REVERSAL', 'COURIER_RETURN')),
    created_by_user_id TEXT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    deleted_at BIGINT NULL,
    version INTEGER NOT NULL DEFAULT 1
);
CREATE INDEX IF NOT EXISTS idx_stock_shop_updated ON public.stock_movements(shop_id, updated_at);

-- Security / Tamper & AI Audit Logs (synced immediately to Owner dashboard)
CREATE TABLE IF NOT EXISTS public.ai_audit_logs (
    id TEXT PRIMARY KEY,
    shop_id TEXT NOT NULL REFERENCES public.shops(id) ON DELETE CASCADE,
    action_id TEXT NULL,
    source TEXT NOT NULL,
    key_label TEXT NULL,
    action_type TEXT NOT NULL,
    before_snapshot_json TEXT NULL,
    after_snapshot_json TEXT NULL,
    outcome TEXT NOT NULL,
    executed_at BIGINT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_audit_shop_exec ON public.ai_audit_logs(shop_id, executed_at DESC);

-- Prevent hard DELETE on financial/inventory ledgers & memos (Safe Reversal Only, Spec §1.4 & §5.1)
CREATE OR REPLACE FUNCTION public.prevent_financial_delete()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Hard delete is forbidden on Hisab Book financial/stock tables. Post a REVERSAL entry instead.';
END;
$$;

DROP TRIGGER IF EXISTS trg_no_delete_memos ON public.memos;
CREATE TRIGGER trg_no_delete_memos BEFORE DELETE ON public.memos
FOR EACH ROW EXECUTE FUNCTION public.prevent_financial_delete();

DROP TRIGGER IF EXISTS trg_no_delete_ledger ON public.ledger_entries;
CREATE TRIGGER trg_no_delete_ledger BEFORE DELETE ON public.ledger_entries
FOR EACH ROW EXECUTE FUNCTION public.prevent_financial_delete();

DROP TRIGGER IF EXISTS trg_no_delete_stock ON public.stock_movements;
CREATE TRIGGER trg_no_delete_stock BEFORE DELETE ON public.stock_movements
FOR EACH ROW EXECUTE FUNCTION public.prevent_financial_delete();
