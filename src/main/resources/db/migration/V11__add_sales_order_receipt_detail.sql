-- 도착 입고 수량 차이 기록. 이전 발주는 값이 없어 모두 null 허용
ALTER TABLE sales_orders
    ADD COLUMN received_by VARCHAR(30),
    ADD COLUMN receiving_warehouse_code VARCHAR(30),
    ADD COLUMN discrepancy_reason_code VARCHAR(20),
    ADD COLUMN receive_memo VARCHAR(200);

ALTER TABLE sales_order_lines
    ADD COLUMN unit_snapshot VARCHAR(20),
    ADD COLUMN received_quantity INTEGER;
