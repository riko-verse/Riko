-- ============================================================================
-- HISAB BOOK — STAFF-SAFE VIEWS (Spec §7.3, Anti-Goal: Zero Staff Profit Leak)
-- Strips `buy_price` and `unit_buy_price_snapshot` (returning NULL) whenever
-- queried by a STAFF account, while enforcing shop_id tenant membership.
-- ============================================================================

CREATE OR REPLACE VIEW public.staff_safe_products AS
SELECT
    p.id,
    p.shop_id,
    p.name,
    p.sku,
    p.category,
    p.unit,
    CASE
        WHEN public.user_shop_role(p.shop_id) IN ('OWNER', 'ADMIN') THEN p.buy_price
        ELSE NULL::BIGINT
    END AS buy_price,
    p.sell_price,
    p.low_stock_threshold,
    p.cached_stock_qty,
    p.created_at,
    p.updated_at,
    p.deleted_at,
    p.version
FROM public.products p
WHERE public.user_shop_role(p.shop_id) IS NOT NULL;

CREATE OR REPLACE VIEW public.staff_safe_memo_items AS
SELECT
    mi.id,
    mi.shop_id,
    mi.memo_id,
    mi.product_id,
    mi.item_name_snapshot,
    mi.qty,
    CASE
        WHEN public.user_shop_role(mi.shop_id) IN ('OWNER', 'ADMIN') THEN mi.unit_buy_price_snapshot
        ELSE NULL::BIGINT
    END AS unit_buy_price_snapshot,
    mi.unit_sell_price,
    mi.line_total,
    mi.created_at,
    mi.updated_at,
    mi.deleted_at,
    mi.version
FROM public.memo_items mi
WHERE public.user_shop_role(mi.shop_id) IS NOT NULL;

GRANT SELECT ON public.staff_safe_products TO authenticated;
GRANT SELECT ON public.staff_safe_memo_items TO authenticated;
