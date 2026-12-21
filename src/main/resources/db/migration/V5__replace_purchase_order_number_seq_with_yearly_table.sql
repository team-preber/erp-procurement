CREATE TABLE purchase_order_number_sequences (
    year     INT NOT NULL,
    last_seq INT NOT NULL DEFAULT 0,
    CONSTRAINT PK_PURCHASE_ORDER_NUMBER_SEQUENCES PRIMARY KEY (year)
);

COMMENT ON TABLE  purchase_order_number_sequences          IS '구매 주문 번호 연도별 채번';
COMMENT ON COLUMN purchase_order_number_sequences.year     IS '연도 (PK)';
COMMENT ON COLUMN purchase_order_number_sequences.last_seq IS '마지막으로 부여한 순번 (PO-{연도}-{4자리}, 행 잠금 후 증가)';

-- 기존 번호는 전체 시퀀스로 발급돼 연도가 바뀌어도 이어졌다. 연도별 최대 순번부터 이어 받아 번호가 겹치지 않게 한다.
INSERT INTO purchase_order_number_sequences (year, last_seq)
SELECT CAST(split_part(order_number, '-', 2) AS INT),
       MAX(CAST(split_part(order_number, '-', 3) AS INT))
FROM purchase_orders
WHERE order_number ~ '^PO-[0-9]{4}-[0-9]+$'
GROUP BY split_part(order_number, '-', 2);

DROP SEQUENCE purchase_order_number_seq;
