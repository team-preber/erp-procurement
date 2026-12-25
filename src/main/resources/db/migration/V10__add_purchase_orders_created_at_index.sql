-- 구매 주문 목록의 기본 조회(최근 90일, 등록 일시와 id 내림차순)용 인덱스.
-- 최신 주문부터 읽다가 한 페이지가 차면 멈추고, 전체 건수도 기간 안의 주문만 센다.
CREATE INDEX IDX_PURCHASE_ORDERS_CREATED_AT ON purchase_orders (created_at, id);
