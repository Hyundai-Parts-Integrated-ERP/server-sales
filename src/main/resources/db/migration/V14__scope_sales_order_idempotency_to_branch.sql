ALTER TABLE sales_orders
    DROP CONSTRAINT uk_sales_orders_idempotency_key,
    ADD CONSTRAINT uk_sales_orders_branch_idempotency UNIQUE (to_warehouse_code, idempotency_key),
    ALTER COLUMN request_hash TYPE VARCHAR(67);
