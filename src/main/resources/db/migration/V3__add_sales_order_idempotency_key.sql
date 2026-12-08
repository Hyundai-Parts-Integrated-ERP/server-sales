ALTER TABLE sales_orders
    ADD COLUMN idempotency_key VARCHAR(100) NOT NULL;

ALTER TABLE sales_orders
    ADD CONSTRAINT uk_sales_orders_idempotency_key UNIQUE (idempotency_key);