ALTER TABLE sales_orders
    ADD COLUMN reject_reason_code VARCHAR(30),
    ADD COLUMN reject_memo VARCHAR(200);