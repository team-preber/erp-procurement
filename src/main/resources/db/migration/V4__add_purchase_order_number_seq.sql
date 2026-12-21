CREATE SEQUENCE purchase_order_number_seq START WITH 1 INCREMENT BY 1 NO CYCLE;

COMMENT ON SEQUENCE purchase_order_number_seq IS '구매 주문 번호 일련번호 (PO-연도-순번, 연도마다 초기화하지 않음)';
