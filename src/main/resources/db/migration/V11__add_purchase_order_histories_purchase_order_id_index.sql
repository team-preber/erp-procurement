-- 주문별 이력 조회용 인덱스.
-- 공급사 거래 이력의 작성자 이름과 구매 주문 상세의 이력이 purchase_order_id로 이력을 찾는다.
CREATE INDEX IDX_PURCHASE_ORDER_HISTORIES_PURCHASE_ORDER_ID ON purchase_order_histories (purchase_order_id);
