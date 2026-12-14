-- 공급사별 구매 주문 조회용 인덱스.
-- 공급사 목록과 상세의 최근 확정 시각, 거래 집계와 공급사 거래 이력 조회가 vendor_id로 주문을 찾는다.
CREATE INDEX IDX_PURCHASE_ORDERS_VENDOR_ID ON purchase_orders (vendor_id);
