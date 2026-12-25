-- 입고를 접수한 뒤 Inventory가 재고 반영을 거절하면 주문을 CONFIRMED로 되돌리고 사유를 남긴다.
ALTER TABLE purchase_orders ADD COLUMN receipt_failure_reason TEXT;

COMMENT ON COLUMN purchase_orders.receipt_failure_reason IS '마지막 입고가 거절된 사유. 거절된 적이 없거나 다시 접수하면 NULL';
COMMENT ON COLUMN purchase_orders.status IS '구매 주문 상태 (DRAFT, CONFIRMED, RECEIVING, RECEIVED, CANCELED). DRAFT는 확정 대기이며 내용 수정 불가, RECEIVING은 재고 반영 결과 대기';
