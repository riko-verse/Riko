-- ============================================================================
-- HISAB BOOK — ROW LEVEL SECURITY & STAFF ANTI-THEFT POLICIES (Spec §7.3)
-- Enforces strict shop_id tenant isolation, blocks STAFF from reading raw
-- products/memo_items (which contain buy_price), and enforces 15-min edit lock.
-- ============================================================================

CREATE OR REPLACE FUNCTION public.user_shop_role(target_shop_id TEXT)
RETURNS TEXT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT sm.role
    FROM public.shop_members sm
    WHERE sm.shop_id = target_shop_id
      AND sm.user_id = auth.uid()::TEXT
      AND sm.is_active = TRUE
      AND sm.deleted_at IS NULL
    LIMIT 1;
$$;

CREATE OR REPLACE FUNCTION public.user_edit_lock_ms(target_shop_id TEXT)
RETURNS BIGINT
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT COALESCE(sm.edit_lock_minutes, 15)::BIGINT * 60000
    FROM public.shop_members sm
    WHERE sm.shop_id = target_shop_id
      AND sm.user_id = auth.uid()::TEXT
      AND sm.is_active = TRUE
      AND sm.deleted_at IS NULL
    LIMIT 1;
$$;

ALTER TABLE public.shops ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.shop_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.parties ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.products ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.memos ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.memo_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.courier_orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.ledger_entries ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.stock_movements ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.ai_audit_logs ENABLE ROW LEVEL SECURITY;

-- SHOPS: Any active member can read; only owner can insert/update
CREATE POLICY shops_select ON public.shops FOR SELECT
    USING (public.user_shop_role(id) IS NOT NULL OR owner_user_id = auth.uid()::TEXT);
CREATE POLICY shops_insert ON public.shops FOR INSERT
    WITH CHECK (owner_user_id = auth.uid()::TEXT);
CREATE POLICY shops_update ON public.shops FOR UPDATE
    USING (public.user_shop_role(id) IN ('OWNER', 'ADMIN'));

-- SHOP MEMBERS: Active members can read roster; OWNER/ADMIN manage members
CREATE POLICY members_select ON public.shop_members FOR SELECT
    USING (public.user_shop_role(shop_id) IS NOT NULL OR user_id = auth.uid()::TEXT);
CREATE POLICY members_write ON public.shop_members FOR ALL
    USING (
        public.user_shop_role(shop_id) IN ('OWNER', 'ADMIN')
        OR EXISTS (SELECT 1 FROM public.shops s WHERE s.id = shop_id AND s.owner_user_id = auth.uid()::TEXT)
    );

-- SUBSCRIPTIONS: Members can read; OWNER can upsert activation
CREATE POLICY subscriptions_select ON public.subscriptions FOR SELECT
    USING (public.user_shop_role(shop_id) IS NOT NULL);
CREATE POLICY subscriptions_write ON public.subscriptions FOR ALL
    USING (public.user_shop_role(shop_id) = 'OWNER');

-- PARTIES: All active shop members can read/insert/update within their shop
CREATE POLICY parties_member_all ON public.parties FOR ALL
    USING (public.user_shop_role(shop_id) IS NOT NULL)
    WITH CHECK (public.user_shop_role(shop_id) IS NOT NULL);

-- PRODUCTS (CRITICAL ANTI-THEFT GUARD):
-- Raw table contains `buy_price`. Direct SELECT/UPDATE is restricted to OWNER & ADMIN ONLY!
-- STAFF devices MUST read via `public.staff_safe_products` view (003_staff_safe_views.sql).
CREATE POLICY products_owner_admin_only ON public.products FOR ALL
    USING (public.user_shop_role(shop_id) IN ('OWNER', 'ADMIN'))
    WITH CHECK (public.user_shop_role(shop_id) IN ('OWNER', 'ADMIN'));

-- MEMOS: All active members can read & insert; STAFF update/reversal locked after edit_lock_minutes!
CREATE POLICY memos_select ON public.memos FOR SELECT
    USING (public.user_shop_role(shop_id) IS NOT NULL);
CREATE POLICY memos_insert ON public.memos FOR INSERT
    WITH CHECK (public.user_shop_role(shop_id) IS NOT NULL);
CREATE POLICY memos_update_guarded ON public.memos FOR UPDATE
    USING (
        public.user_shop_role(shop_id) IN ('OWNER', 'ADMIN')
        OR (
            public.user_shop_role(shop_id) = 'STAFF'
            AND ((EXTRACT(EPOCH FROM NOW()) * 1000)::BIGINT - created_at) <= public.user_edit_lock_ms(shop_id)
        )
    );

-- MEMO ITEMS (CRITICAL ANTI-THEFT GUARD):
-- Raw table contains `unit_buy_price_snapshot`. Direct SELECT restricted to OWNER & ADMIN!
-- STAFF can INSERT new sale items (buy_price snapshot populated or zeroed), and reads via `staff_safe_memo_items`.
CREATE POLICY memo_items_owner_admin_select ON public.memo_items FOR SELECT
    USING (public.user_shop_role(shop_id) IN ('OWNER', 'ADMIN'));
CREATE POLICY memo_items_member_insert ON public.memo_items FOR INSERT
    WITH CHECK (public.user_shop_role(shop_id) IS NOT NULL);

-- COURIER ORDERS: Active members of shop
CREATE POLICY courier_member_all ON public.courier_orders FOR ALL
    USING (public.user_shop_role(shop_id) IS NOT NULL)
    WITH CHECK (public.user_shop_role(shop_id) IS NOT NULL);

-- APPEND-ONLY LEDGERS: Active members can SELECT and INSERT only (no UPDATE/DELETE)
CREATE POLICY ledger_select ON public.ledger_entries FOR SELECT
    USING (public.user_shop_role(shop_id) IS NOT NULL);
CREATE POLICY ledger_insert ON public.ledger_entries FOR INSERT
    WITH CHECK (public.user_shop_role(shop_id) IS NOT NULL);

CREATE POLICY stock_select ON public.stock_movements FOR SELECT
    USING (public.user_shop_role(shop_id) IS NOT NULL);
CREATE POLICY stock_insert ON public.stock_movements FOR INSERT
    WITH CHECK (public.user_shop_role(shop_id) IS NOT NULL);

-- SECURITY / AI AUDIT LOGS: Any member can append tamper alerts; only OWNER/ADMIN can read
CREATE POLICY audit_insert ON public.ai_audit_logs FOR INSERT
    WITH CHECK (public.user_shop_role(shop_id) IS NOT NULL);
CREATE POLICY audit_owner_select ON public.ai_audit_logs FOR SELECT
    USING (public.user_shop_role(shop_id) IN ('OWNER', 'ADMIN'));
