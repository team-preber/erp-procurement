-- 납품 창고별 구매 주문 조회용 인덱스.
-- INT-08(창고의 진행 중 구매 주문 여부 조회)이 warehouse_id로 주문을 찾는다.
CREATE INDEX IDX_PURCHASE_ORDERS_WAREHOUSE_ID ON purchase_orders (warehouse_id);
